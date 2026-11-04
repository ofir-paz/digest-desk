package com.ofirpaz.digestdesk

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ofirpaz.digestdesk.core.data.DeskData
import com.ofirpaz.digestdesk.core.data.DigestRequest
import com.ofirpaz.digestdesk.core.data.PaperInEdition
import com.ofirpaz.digestdesk.core.data.QuizEdition
import com.ofirpaz.digestdesk.core.data.QuizFeedback
import com.ofirpaz.digestdesk.core.data.QuizState
import com.ofirpaz.digestdesk.core.data.RunStatus
import com.ofirpaz.digestdesk.core.data.SavedPaper
import com.ofirpaz.digestdesk.core.data.ScheduleControl
import com.ofirpaz.digestdesk.core.data.TaskInfo
import com.ofirpaz.digestdesk.core.data.sync.SyncException
import com.ofirpaz.digestdesk.core.data.sync.SyncStatus
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import com.ofirpaz.digestdesk.feature.library.QuizLabel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A quiz with everything the Quizzes screen shows. */
data class QuizRow(val edition: QuizEdition, val state: QuizState?, val feedback: QuizFeedback?) {
    val total: Int get() = state?.total ?: edition.count
    val open: Boolean get() = if (edition.type == "mcq") (state?.answered ?: 0) < total else state?.done != true
    val label: QuizLabel get() = when {
        feedback?.score != null && feedback.total != null -> QuizLabel("Quiz ${feedback.score}/${feedback.total} · notes", true)
        edition.type == "mcq" && state != null && state.answered >= total -> QuizLabel("Quiz ${state.score ?: 0}/$total", true)
        edition.type == "mcq" && state != null && state.answered > 0 -> QuizLabel("Quiz ${state.answered} of $total", false)
        edition.type == "open" && state?.done == true -> QuizLabel("Quiz sent", true)
        edition.type == "open" && (state?.answered ?: 0) > 0 -> QuizLabel("Quiz draft", false)
        else -> QuizLabel("Quiz to do", false)
    }
}

data class ScheduleState(
    val task: TaskInfo = TaskInfo.DEFAULT,
    val control: ScheduleControl = ScheduleControl(),
    val run: RunStatus? = null,
    val requests: List<DigestRequest> = emptyList(),
)

data class SettingsState(
    val sync: SyncStatus? = null,
    val notifications: Boolean = false,
    val zoteroUser: String? = null,
    val fireConfigured: Boolean = false,
)

/**
 * Everything outside the library and the reader: papers, quizzes, the schedule, sync and settings.
 * It reads only local storage; sync runs in the background and the screens follow along.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DeskViewModel(private val app: DigestDeskApp) : ViewModel() {
    private fun <T> fromData(initial: T, block: (DeskData) -> Flow<T>): StateFlow<T> = flow {
        val data = try { app.data.await() } catch (_: Exception) { return@flow }
        emitAll(block(data))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val saved: StateFlow<List<SavedPaper>> = fromData(emptyList()) { it.user.observeSaved() }
    val allPapers: StateFlow<List<PaperInEdition>> = fromData(emptyList()) { it.editions.allPapers() }

    val topics: StateFlow<Topics> = fromData(Topics(emptyList(), 0, 0, 0)) { d ->
        combine(d.editions.allPapers(), d.editions.count(), d.user.observeSaved()) { papers, n, saved -> TopicMaker.make(papers, n, saved.size) }
    }

    /** Your profile; null until storage has opened. A profile written in the older "Your data" box is carried over. */
    val profile: StateFlow<com.ofirpaz.digestdesk.core.data.Profile?> = fromData(null) { d ->
        d.user.observeProfile().map { p ->
            p ?: d.preferences.observeString(com.ofirpaz.digestdesk.core.data.personal.PersonalData.PROFILE_KEY).first().orEmpty().let { old ->
                com.ofirpaz.digestdesk.core.data.parseProfile(old)?.copy(updatedAt = null) ?: com.ofirpaz.digestdesk.core.data.Profile(about = old)
            }
        }
    }

    fun saveProfile(p: com.ofirpaz.digestdesk.core.data.Profile) = viewModelScope.launch {
        val d = app.data.await()
        d.user.saveProfile(p)
        // A copy in the encrypted preferences too, so "Your data" export and import carry it.
        d.preferences.putString(com.ofirpaz.digestdesk.core.data.personal.PersonalData.PROFILE_KEY, profileJson(p))
    }

    private fun profileJson(p: com.ofirpaz.digestdesk.core.data.Profile): String = kotlinx.serialization.json.buildJsonObject {
        put("about", kotlinx.serialization.json.JsonPrimitive(p.about)); put("research", kotlinx.serialization.json.JsonPrimitive(p.research))
        put("knows", kotlinx.serialization.json.JsonPrimitive(p.knows)); put("wants", kotlinx.serialization.json.JsonPrimitive(p.wants))
        p.schedule?.let { put("schedule", com.ofirpaz.digestdesk.core.data.profileScheduleJson(it)) }
        put("interests", kotlinx.serialization.json.JsonArray(p.interests.map {
            kotlinx.serialization.json.buildJsonObject {
                put("topic", kotlinx.serialization.json.JsonPrimitive(it.topic)); put("level", kotlinx.serialization.json.JsonPrimitive(it.level)); put("detail", kotlinx.serialization.json.JsonPrimitive(it.detail))
            }
        }))
    }.toString()

    /** The subjects (paper fields) of each edition, in the order the edition covers them. */
    val subjects: StateFlow<Map<String, List<String>>> = fromData(emptyMap()) { d ->
        d.editions.allPapers().map { papers ->
            papers.groupBy { it.edition.id }.mapValues { (_, ps) -> ps.map { it.paper.paper.field.trim() }.filter { it.isNotEmpty() }.distinct() }
        }
    }

    val quizzes: StateFlow<List<QuizRow>> = fromData(emptyList()) { d ->
        combine(d.editions.quizEditions(), d.user.observeQuizzes(), d.user.observeFeedback()) { eds, states, fb ->
            eds.map { QuizRow(it, states[it.quizId], fb[it.quizId]) }
        }
    }
    val quizLabels: StateFlow<Map<String, QuizLabel>> = quizzes.map { rows -> rows.associate { it.edition.edition.id to it.label } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val schedule: StateFlow<ScheduleState> = fromData(ScheduleState()) { d ->
        combine(d.user.observeTask(), d.user.observeSchedule(), d.user.observeRun(), d.user.observeRequests(), ::ScheduleState)
    }

    val settings: StateFlow<SettingsState> = fromData(SettingsState()) { d ->
        combine(
            d.sync.status,
            d.preferences.observeString(Notifications.PREF),
            d.secrets.observe(Zotero.USER),
            d.secrets.observe(Fire.URL),
        ) { s, n, z, f -> SettingsState(s, n == "true", z?.reveal(), f != null) }
    }

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun onMessageShown() { _message.value = null }
    private fun say(text: String) { _message.value = text }

    // ---- Sync ----

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun syncNow() {
        if (_refreshing.value) return
        viewModelScope.launch {
            _refreshing.value = true
            try {
                val data = app.data.await()
                if (data.sync.repoRef() == null) return@launch
                val r = data.sync.sync()
                if (r.newEditions.isNotEmpty()) say(if (r.newEditions.size == 1) "${r.newEditions[0].label} arrived" else "${r.newEditions.size} new editions")
                SyncScheduler.planAroundSlots(app)
            } catch (e: SyncException) {
                say(if (e.kind == SyncException.Kind.Network) "Offline · showing saved copies" else e.message.orEmpty())
            } catch (_: Exception) {
                say("Sync failed")
            } finally {
                _refreshing.value = false
            }
        }
    }

    /** Validates live and saves. Returns an error message, or null on success. */
    suspend fun connect(repo: String, token: String, seed: Boolean = false): String? = try {
        val sync = app.data.await().sync
        sync.connect(repo, token)
        // From the guided setup: put the digest's instructions in the repo (an existing DIGEST.md is kept).
        if (seed) try {
            sync.seed(mapOf("DIGEST.md" to app.assets.open("setup/DIGEST.md").use { it.readBytes().toString(Charsets.UTF_8) }))
        } catch (_: Exception) {
            // A token without issue access can't add the label; the rest still works.
        }
        syncNow()
        null
    } catch (e: SyncException) {
        e.message
    } catch (_: Exception) {
        "Something went wrong. Check the connection and try again."
    }

    fun disconnect() = viewModelScope.launch { app.data.await().sync.disconnect(); say("Disconnected. Everything on the phone is kept.") }

    // ---- Papers ----

    fun setSaved(p: PaperInEdition, saved: Boolean) = viewModelScope.launch {
        app.data.await().user.setSaved(p.paper.key, p.paper.paper, p.edition, saved)
    }

    fun unsave(p: SavedPaper) = viewModelScope.launch {
        app.data.await().user.setSaved(p.pid, p.paper, p.edition, false)
        say("Removed from saved")
    }

    private val _zoteroBusy = MutableStateFlow<Set<String>>(emptySet())
    val zoteroBusy: StateFlow<Set<String>> = _zoteroBusy.asStateFlow()

    fun addToZotero(papers: List<SavedPaper>) = viewModelScope.launch {
        val data = app.data.await()
        val user = data.secrets.get(Zotero.USER)?.reveal()
        val key = data.secrets.get(Zotero.KEY)?.reveal()
        if (user == null || key == null) { say("Add your Zotero details in Settings first"); return@launch }
        val todo = papers.filter { !it.zotero }
        if (todo.isEmpty()) return@launch
        _zoteroBusy.value = _zoteroBusy.value + todo.map { it.pid }
        try {
            val keys = Zotero(user, key).add(todo)
            keys.forEach { (pid, itemKey) -> data.user.markZotero(pid, itemKey) }
            say(if (keys.size == 1) "Added to Zotero" else "Added ${keys.size} papers to Zotero")
        } catch (e: Zotero.Failure) {
            say(e.message.orEmpty())
        } finally {
            _zoteroBusy.value = _zoteroBusy.value - todo.map { it.pid }.toSet()
        }
    }

    suspend fun saveZotero(user: String, key: String): String? = try {
        Zotero(user.trim(), key.trim()).check()
        val data = app.data.await()
        data.secrets.put(Zotero.USER, com.ofirpaz.digestdesk.core.security.Secret(user.trim()))
        data.secrets.put(Zotero.KEY, com.ofirpaz.digestdesk.core.security.Secret(key.trim()))
        null
    } catch (e: Zotero.Failure) {
        e.message
    }

    fun forgetZotero() = viewModelScope.launch {
        val data = app.data.await()
        data.secrets.remove(Zotero.USER); data.secrets.remove(Zotero.KEY)
    }

    // ---- Schedule ----

    fun skip(date: String, skip: Boolean) = viewModelScope.launch {
        app.data.await().user.updateSchedule { c -> c.copy(skips = if (skip) c.skips + date else c.skips - date, delays = c.delays - date) }
        say(if (skip) "Skipped. The digest task will see it at the next sync." else "Back on schedule")
    }

    fun delay(date: String, until: String?) = viewModelScope.launch {
        app.data.await().user.updateSchedule { c -> c.copy(delays = if (until == null) c.delays - date else c.delays + (date to until), skips = c.skips - date) }
        say(if (until == null) "Back to the usual time" else "Delayed")
    }

    fun pause(until: String?) = viewModelScope.launch {
        app.data.await().user.updateSchedule { it.copy(pausedUntil = until) }
        say(if (until == null) "Resumed" else "Paused")
    }

    fun requestNow(format: String, audience: String, text: String) = viewModelScope.launch {
        val data = app.data.await()
        val id = data.user.createRequest("now", text, format, audience)
        // Push the request first so the run finds it, then start the run.
        val pushed = try { data.sync.sync(); true } catch (_: Exception) { false }
        val url = data.secrets.get(Fire.URL)?.reveal()
        val token = data.secrets.get(Fire.TOKEN)?.reveal()
        val started = when {
            !pushed -> false
            // A digest set up from the app starts when this issue opens. No extra token needed.
            data.sync.requestRun(id, if (format == "issue") "an Issue" else "a Spotlight") -> true
            url != null && token != null -> try { Fire(url, token).fire(); true } catch (_: Exception) { false }
            else -> false
        }
        say(
            when {
                started -> "Asked for. The new edition usually lands in 15 to 25 minutes."
                !pushed -> "Request saved. It goes out when you're back online."
                else -> "Request saved. It goes out with the next digest run."
            },
        )
        SyncScheduler.afterRequest(app)
    }

    fun wish(text: String) = viewModelScope.launch {
        app.data.await().user.createRequest("next", text)
        say("Noted for upcoming editions")
    }

    fun cancelRequest(id: String) = viewModelScope.launch { app.data.await().user.cancelRequest(id) }

    suspend fun saveFire(url: String, token: String): String? {
        val u = url.trim()
        if (!Fire.isValidUrl(u)) return "Paste the Fire URL from the scheduled task's API trigger"
        if (token.trim().length < 20) return "Paste the token shown with the Fire URL"
        val data = app.data.await()
        data.secrets.put(Fire.URL, com.ofirpaz.digestdesk.core.security.Secret(u))
        data.secrets.put(Fire.TOKEN, com.ofirpaz.digestdesk.core.security.Secret(token.trim()))
        return null
    }

    fun forgetFire() = viewModelScope.launch {
        val data = app.data.await()
        data.secrets.remove(Fire.URL); data.secrets.remove(Fire.TOKEN)
    }

    // ---- Settings ----

    fun setNotifications(on: Boolean) = viewModelScope.launch {
        app.data.await().preferences.putString(Notifications.PREF, on.toString())
    }

    fun setTheme(mode: ThemeMode) {
        app.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).edit().putString("theme", mode.name).apply()
        app.theme.value = mode
    }

    companion object {
        const val UI_PREFS = "ui"
    }
}
