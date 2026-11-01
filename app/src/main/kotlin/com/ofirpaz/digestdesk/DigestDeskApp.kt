package com.ofirpaz.digestdesk

import android.app.Application
import android.content.Context
import com.ofirpaz.digestdesk.core.data.DeskData
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import com.ofirpaz.digestdesk.core.security.AndroidVault
import com.ofirpaz.digestdesk.feature.reader.DeskDataReaderStore
import com.ofirpaz.digestdesk.feature.reader.ReaderStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow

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
        scope.async {
            DeskData.open(this@DigestDeskApp, androidVault.vault).also { d ->
                // Every local change (a save, an answer, a skip) goes out soon; reading positions within minutes.
                d.user.onLocalChange = { urgent -> SyncScheduler.afterLocalChange(this@DigestDeskApp, urgent) }
            }
        }
    }

    /**
     * The colour theme. Not personal, so it lives in plain app preferences and is known before the first
     * frame: no flash of the wrong theme while the encrypted storage opens.
     */
    val theme: MutableStateFlow<ThemeMode> by lazy {
        val saved = getSharedPreferences(DeskViewModel.UI_PREFS, Context.MODE_PRIVATE).getString("theme", null)
        MutableStateFlow(ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.System)
    }

    /** What the reader needs from storage, waiting for the storage to finish opening if it hasn't. */
    suspend fun readerStore(): ReaderStore = DeskDataReaderStore(data.await())

    override fun onCreate() {
        super.onCreate()
        data // start opening now
        Notifications.createChannel(this)
        SyncScheduler.schedulePeriodic(this)
    }
}
