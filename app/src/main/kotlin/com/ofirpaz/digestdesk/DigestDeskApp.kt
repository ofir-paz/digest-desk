package com.ofirpaz.digestdesk

import android.app.Application
import com.ofirpaz.digestdesk.core.data.DeskData
import com.ofirpaz.digestdesk.core.security.AndroidVault
import com.ofirpaz.digestdesk.feature.reader.DeskDataReaderStore
import com.ofirpaz.digestdesk.feature.reader.ReaderStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

class DigestDeskApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The encrypted vault. Created lazily because generating the Keystore key can take a moment (up to
     * a second with a secure chip). Always touch it off the main thread.
     */
    val androidVault: AndroidVault by lazy { AndroidVault.create(this) }

    /**
     * The encrypted local storage. It starts opening as soon as the app starts, so it is usually ready
     * by the time the library is on screen. A failure is held until someone awaits it, and the library
     * then shows an error instead of crashing.
     */
    val data: Deferred<DeskData> by lazy {
        scope.async { DeskData.open(this@DigestDeskApp, androidVault.vault) }
    }

    /** What the reader needs from storage, waiting for the storage to finish opening if it hasn't. */
    suspend fun readerStore(): ReaderStore = DeskDataReaderStore(data.await())

    override fun onCreate() {
        super.onCreate()
        data // start opening now
    }
}
