package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.RadhaDefaults
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app strings and greeting from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Radha AI", context.getString(R.string.app_name))
        assertEquals("RADHA AI", context.getString(R.string.brand_header_title))
        assertEquals("Ashish's Personal AI Assistant", context.getString(R.string.brand_subtitle))
        assertEquals(RadhaDefaults.GREETING_HI, context.getString(R.string.radha_greeting))
        assertEquals(RadhaDefaults.DEFAULT_CALL_GREETING, context.getString(R.string.default_call_greeting))
    }
}
