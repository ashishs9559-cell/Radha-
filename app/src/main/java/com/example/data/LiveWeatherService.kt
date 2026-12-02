package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class LiveWeatherInfo(
    val temperatureCelsius: Double,
    val conditionLabel: String,
    val weatherCode: Int,
    val locationLabel: String,
    val humidityPercent: Int? = null,
    val windKmh: Double? = null,
    val isDay: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Ready(val info: LiveWeatherInfo) : WeatherUiState
    data class Error(val message: String) : WeatherUiState
}

interface LiveWeatherService {
    suspend fun fetchCurrentWeather(): Result<LiveWeatherInfo>
}

class OpenMeteoWeatherService : LiveWeatherService {

    override suspend fun fetchCurrentWeather(): Result<LiveWeatherInfo> = withContext(Dispatchers.IO) {
        try {
            val geo = resolveApproximateLocation()
                ?: return@withContext Result.failure(IllegalStateException("Location unavailable"))

            val weatherUrl =
                "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=${geo.latitude}" +
                    "&longitude=${geo.longitude}" +
                    "&current=temperature_2m,relative_humidity_2m,is_day,weather_code,wind_speed_10m" +
                    "&timezone=auto"

            val weatherJson = httpGetJson(weatherUrl)
                ?: return@withContext Result.failure(IllegalStateException("Weather server unreachable"))

            val parsed = parseOpenMeteoResponse(
                jsonText = weatherJson,
                locationLabel = geo.locationLabel
            ) ?: return@withContext Result.failure(IllegalStateException("Invalid weather data"))

            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun resolveApproximateLocation(): GeoPoint? {
        httpGetJson("https://get.geojs.io/v1/ip/geo.json")?.let { body ->
            parseGeoJsResponse(body)?.let { return it }
        }
        httpGetJson("https://ipwho.is/")?.let { body ->
            parseIpWhoIsResponse(body)?.let { return it }
        }
        return null
    }

    private fun httpGetJson(urlString: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 6_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "RadhaAI-Android/1.0")
            }
            if (connection.responseCode !in 200..299) {
                null
            } else {
                connection.inputStream.bufferedReader().use { it.readText() }
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    internal data class GeoPoint(
        val latitude: Double,
        val longitude: Double,
        val locationLabel: String
    )

    companion object {
        private fun extractNestedObject(jsonText: String, key: String): String? {
            val keyMatch = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\\{").find(jsonText) ?: return null
            val openBraceIdx = keyMatch.range.last
            var depth = 0
            var inString = false
            var escaped = false
            for (i in openBraceIdx until jsonText.length) {
                val ch = jsonText[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (ch == '\\' && inString) {
                    escaped = true
                    continue
                }
                if (ch == '"') {
                    inString = !inString
                    continue
                }
                if (!inString) {
                    if (ch == '{') depth++
                    else if (ch == '}') {
                        depth--
                        if (depth == 0) {
                            return jsonText.substring(openBraceIdx, i + 1)
                        }
                    }
                }
            }
            return null
        }

        private fun extractJsonString(json: String, key: String): String? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            return regex.find(json)?.groupValues?.getOrNull(1)
                ?.replace("\\\"", "\"")
                ?.replace("\\\\", "\\")
                ?.trim()
        }

        private fun extractJsonDouble(json: String, key: String): Double? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"?(-?\\d+(?:\\.\\d+)?)\"?")
            return regex.find(json)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        }

        private fun extractJsonBoolean(json: String, key: String): Boolean? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(true|false)")
            return regex.find(json)?.groupValues?.getOrNull(1)?.toBooleanStrictOrNull()
        }

        internal fun parseGeoJsResponse(jsonText: String): GeoPoint? {
            val lat = extractJsonDouble(jsonText, "latitude") ?: return null
            val lon = extractJsonDouble(jsonText, "longitude") ?: return null
            val city = extractJsonString(jsonText, "city").orEmpty()
            val region = extractJsonString(jsonText, "region").orEmpty()
            val country = extractJsonString(jsonText, "country").orEmpty()
            val label = when {
                city.isNotEmpty() && region.isNotEmpty() && city != region -> "$city, $region"
                city.isNotEmpty() && country.isNotEmpty() -> "$city, $country"
                city.isNotEmpty() -> city
                country.isNotEmpty() -> country
                else -> "Local Area"
            }
            return GeoPoint(lat, lon, label)
        }

        internal fun parseIpWhoIsResponse(jsonText: String): GeoPoint? {
            if (extractJsonBoolean(jsonText, "success") == false) return null
            val lat = extractJsonDouble(jsonText, "latitude") ?: return null
            val lon = extractJsonDouble(jsonText, "longitude") ?: return null
            val city = extractJsonString(jsonText, "city").orEmpty()
            val country = extractJsonString(jsonText, "country").orEmpty()
            val label = when {
                city.isNotEmpty() && country.isNotEmpty() -> "$city, $country"
                city.isNotEmpty() -> city
                country.isNotEmpty() -> country
                else -> "Local Area"
            }
            return GeoPoint(lat, lon, label)
        }

        fun parseOpenMeteoResponse(
            jsonText: String,
            locationLabel: String
        ): LiveWeatherInfo? {
            val currentBlock = extractNestedObject(jsonText, "current") ?: return null
            val temp = extractJsonDouble(currentBlock, "temperature_2m") ?: return null
            val code = extractJsonDouble(currentBlock, "weather_code")?.toInt() ?: 0
            val isDay = (extractJsonDouble(currentBlock, "is_day")?.toInt() ?: 1) == 1
            val humidity = extractJsonDouble(currentBlock, "relative_humidity_2m")?.toInt()
            val wind = extractJsonDouble(currentBlock, "wind_speed_10m")

            return LiveWeatherInfo(
                temperatureCelsius = temp,
                conditionLabel = wmoCodeToCondition(code),
                weatherCode = code,
                locationLabel = locationLabel,
                humidityPercent = humidity,
                windKmh = wind,
                isDay = isDay
            )
        }

        fun wmoCodeToCondition(code: Int): String = when (code) {
            0 -> "Clear Sky"
            1, 2 -> "Partly Cloudy"
            3 -> "Cloudy"
            45, 48 -> "Foggy"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67, 80, 81, 82 -> "Rainy"
            71, 73, 75, 77, 85, 86 -> "Snow"
            95, 96, 99 -> "Thunderstorm"
            else -> "Clear"
        }
    }
}
