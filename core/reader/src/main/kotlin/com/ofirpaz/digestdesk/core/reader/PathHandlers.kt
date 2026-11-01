package com.ofirpaz.digestdesk.core.reader

import android.content.res.Resources
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import com.ofirpaz.digestdesk.core.designsystem.R as DesignR
import java.io.ByteArrayInputStream

private val NO_STORE = mapOf("Cache-Control" to "no-store")

internal fun notFound(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", 404, "Not Found", NO_STORE, ByteArrayInputStream(ByteArray(0)))

/** Anything that isn't ours to answer: no body, no details. */
internal fun forbidden(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", NO_STORE, ByteArrayInputStream(ByteArray(0)))

/**
 * Serves `/edition/<id>.html`. [html] decrypts the stored page into memory, so no readable copy of an
 * edition ever exists on disk. The id must pass the same strict check as everywhere else, and a missing
 * or unreadable edition is simply "not found": nothing about why is revealed to the page.
 */
internal class EditionPathHandler(private val html: (String) -> String?) : WebViewAssetLoader.PathHandler {
    override fun handle(path: String): WebResourceResponse? {
        val id = ReaderOrigin.editionIdFromPath(path) ?: return notFound()
        val text = try {
            html(id)
        } catch (_: Exception) {
            null
        } ?: return notFound()
        return WebResourceResponse("text/html", "utf-8", 200, "OK", NO_STORE, ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
    }
}

/** Serves `/fonts/<name>.ttf` from the app's bundled fonts. Only the names listed here exist. */
internal class FontPathHandler(private val resources: Resources) : WebViewAssetLoader.PathHandler {
    override fun handle(path: String): WebResourceResponse? {
        val id = FONTS[path] ?: return notFound()
        return WebResourceResponse("font/ttf", null, 200, "OK", NO_STORE, resources.openRawResource(id))
    }

    companion object {
        val FONTS: Map<String, Int> = mapOf(
            "source_serif_4.ttf" to DesignR.font.source_serif_4,
            "source_serif_4_italic.ttf" to DesignR.font.source_serif_4_italic,
            "ibm_plex_sans.ttf" to DesignR.font.ibm_plex_sans,
            "ibm_plex_sans_condensed_medium.ttf" to DesignR.font.ibm_plex_sans_condensed_medium,
            "ibm_plex_sans_condensed_semibold.ttf" to DesignR.font.ibm_plex_sans_condensed_semibold,
            "ibm_plex_mono_regular.ttf" to DesignR.font.ibm_plex_mono_regular,
        )
    }
}
