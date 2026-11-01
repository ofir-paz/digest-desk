package com.ofirpaz.digestdesk

import android.app.Application
import com.ofirpaz.digestdesk.core.security.AndroidVault

class DigestDeskApp : Application() {

    /**
     * The encrypted vault. Created lazily on first use because generating the Keystore key can take a
     * moment (up to a second with a secure chip). Always touch it off the main thread.
     */
    val androidVault: AndroidVault by lazy { AndroidVault.create(this) }
}
