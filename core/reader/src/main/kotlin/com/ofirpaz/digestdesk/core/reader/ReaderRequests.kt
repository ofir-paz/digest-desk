package com.ofirpaz.digestdesk.core.reader

import com.ofirpaz.digestdesk.core.model.EditionIds

/** The one web address the reader lives at. It only exists inside the app: nothing is ever sent to it. */
public object ReaderOrigin {
    public const val HOST: String = "appassets.androidplatform.net"
    public const val ORIGIN: String = "https://$HOST"
    public const val SHELL_URL: String = "$ORIGIN/assets/reader/reader.html"

    /**
     * Whether a request may be answered at all. Everything else is refused before it can reach a network:
     * only `https` to [HOST]. (The app also has no internet permission.)
     */
    public fun isAllowed(scheme: String?, host: String?): Boolean = scheme == "https" && host == HOST

    /** The path (after `/edition/`) of an edition request, as the edition id it names, or null if it is anything else. */
    public fun editionIdFromPath(path: String): String? {
        if (!path.endsWith(".html")) return null
        return path.removeSuffix(".html").takeIf(EditionIds::isValid)
    }
}
