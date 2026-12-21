package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

data class LiveWeatherInfo(
    val temperatureCelsius: Double,
    val conditionLabel: String,
    val weatherCode: Int,
    val locationLabel: String,
    val humidityPercent: Int? = null,
    val windKmh: Double? = null,
    val isDay: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val isFromDeviceLocation: Boolean = false
)

sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Ready(val info: LiveWeatherInfo) : WeatherUiState
    data class Error(val message: String) : WeatherUiState
}

interface LiveWeatherService {
    suspend fun fetchCurrentWeather(): Result<LiveWeatherInfo>
}

class OpenMeteoWeatherService(
    private val context: Context? = null
) : LiveWeatherService {

    private val appContext: Context? = context?.applicationContext

    override suspend fun fetchCurrentWeather(): Result<LiveWeatherInfo> = withContext(Dispatchers.IO) {
        try {
            val deviceGeo = resolveDeviceCurrentLocation()
            val geo = deviceGeo
                ?: resolveApproximateLocation()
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
                locationLabel = geo.locationLabel,
                isFromDeviceLocation = deviceGeo != null
            ) ?: return@withContext Result.failure(IllegalStateException("Invalid weather data"))

            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun resolveDeviceCurrentLocation(): GeoPoint? {
        val ctx = appContext ?: return null
        if (!hasLocationPermission(ctx)) return null

        val locationManager = ctx.getSystemService(LocationManager::class.java) ?: return null
        val freshLocation = getFreshDeviceLocation(locationManager) ?: return null
        val label = reverseGeocodeLabel(ctx, freshLocation.latitude, freshLocation.longitude)
            ?: "Current Location"
        return GeoPoint(
            latitude = freshLocation.latitude,
            longitude = freshLocation.longitude,
            locationLabel = label
        )
    }

    private fun hasLocationPermission(ctx: Context): Boolean {
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private suspend fun getFreshDeviceLocation(locationManager: LocationManager): Location? {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.PASSIVE_PROVIDER)
        }

        val candidates = providers.mapNotNull { provider ->
            try {
                locationManager.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }
        val bestLastKnown = candidates.maxByOrNull { it.time }
        val maxFreshAgeMs = 15 * 60 * 1000L
        if (bestLastKnown != null && (System.currentTimeMillis() - bestLastKnown.time) <= maxFreshAgeMs) {
            return bestLastKnown
        }

        val activeProvider = providers.firstOrNull { it != LocationManager.PASSIVE_PROVIDER }
            ?: return bestLastKnown

        val freshFix = withTimeoutOrNull(4_500L) {
            requestSingleLocationFix(locationManager, activeProvider)
        }
        return freshFix ?: bestLastKnown
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleLocationFix(
        locationManager: LocationManager,
        provider: String
    ): Location? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                locationManager.getCurrentLocation(
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(appContext!!)
                ) { location ->
                    if (cont.isActive) cont.resume(location)
                }
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    try {
                        locationManager.removeUpdates(this)
                    } catch (_: Exception) {
                    }
                    if (cont.isActive) cont.resume(location)
                }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            cont.invokeOnCancellation {
                try {
                    locationManager.removeUpdates(listener)
                } catch (_: Exception) {
                }
            }
            try {
                @Suppress("DEPRECATION")
                locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private suspend fun reverseGeocodeLabel(
        ctx: Context,
        latitude: Double,
        longitude: Double
    ): String? {
        try {
            if (Geocoder.isPresent()) {
                val geocoder = Geocoder(ctx, Locale.getDefault())
                val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    withTimeoutOrNull(2_500L) {
                        suspendCancellableCoroutine { cont ->
                            geocoder.getFromLocation(latitude, longitude, 1) { list ->
                                if (cont.isActive) cont.resume(list.firstOrNull())
                            }
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                }
                if (address != null) {
                    val city = address.locality?.trim().orEmpty()
                        .ifEmpty { address.subAdminArea?.trim().orEmpty() }
                    val region = address.adminArea?.trim().orEmpty()
                    val country = address.countryName?.trim().orEmpty()
                    val label = formatPlaceLabel(city, region, country)
                    if (label != null) return label
                }
            }
        } catch (_: Exception) {
        }

        // Fallback HTTPS reverse geocoding when Android Geocoder backend is unavailable
        val reverseUrl =
            "https://api.bigdatacloud.net/data/reverse-geocode-client" +
                "?latitude=$latitude&longitude=$longitude&localityLanguage=en"
        httpGetJson(reverseUrl)?.let { body ->
            parseBigDataCloudReverseResponse(body)?.let { return it }
        }
        return null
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

        internal fun formatPlaceLabel(city: String, region: String, country: String): String? {
            return when {
                city.isNotEmpty() && region.isNotEmpty() && !city.equals(region, ignoreCase = true) -> "$city, $region"
                city.isNotEmpty() && country.isNotEmpty() -> "$city, $country"
                city.isNotEmpty() -> city
                region.isNotEmpty() -> region
                country.isNotEmpty() -> country
                else -> null
            }
        }

        internal fun parseBigDataCloudReverseResponse(jsonText: String): String? {
            val city = extractJsonString(jsonText, "city").orEmpty()
                .ifEmpty { extractJsonString(jsonText, "locality").orEmpty() }
            val region = extractJsonString(jsonText, "principalSubdivision").orEmpty()
            val country = extractJsonString(jsonText, "countryName").orEmpty()
            return formatPlaceLabel(city, region, country)
        }

        fun parseOpenMeteoResponse(
            jsonText: String,
            locationLabel: String,
            isFromDeviceLocation: Boolean = false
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
                isDay = isDay,
                isFromDeviceLocation = isFromDeviceLocation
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
