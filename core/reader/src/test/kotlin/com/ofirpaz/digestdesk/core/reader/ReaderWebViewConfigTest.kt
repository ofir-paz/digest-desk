package com.ofirpaz.digestdesk.core.reader

import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderWebViewConfigTest {
    @Test
    fun `the web view is locked down`() {
        val settings = WebView(ApplicationProvider.getApplicationContext<Context>()).settings
        ReaderWebViewConfig.apply(settings)
        assertTrue("charts need javascript", settings.javaScriptEnabled)
        assertFalse(settings.allowFileAccess)
        assertFalse(settings.allowContentAccess)
        assertFalse(settings.domStorageEnabled)
        assertFalse(settings.builtInZoomControls)
        assertFalse(settings.javaScriptCanOpenWindowsAutomatically)
        assertEquals(100, settings.textZoom)
        assertEquals(WebSettings.LOAD_NO_CACHE, settings.cacheMode)
        assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, settings.mixedContentMode)
    }
}
