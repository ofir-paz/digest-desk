package app.digestdesk

import androidx.compose.material3.NavigationBarItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import app.digestdesk.core.data.DigestRequest
import app.digestdesk.core.data.EditionRef
import app.digestdesk.core.data.PaperInEdition
import app.digestdesk.core.data.QuizEdition
import app.digestdesk.core.data.QuizFeedback
import app.digestdesk.core.data.QuizState
import app.digestdesk.core.data.RunStatus
import app.digestdesk.core.data.SavedPaper
import app.digestdesk.core.data.ScheduleControl
import app.digestdesk.core.data.TaskInfo
import app.digestdesk.core.data.sync.SyncStatus
import app.digestdesk.core.designsystem.DeskTheme
import app.digestdesk.core.designsystem.ThemeMode
import app.digestdesk.core.model.PaperJson
import app.digestdesk.core.model.PaperMatch
import app.digestdesk.core.model.ParsedPaper
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZonedDateTime
import app.digestdesk.core.data.Profile
import app.digestdesk.core.designsystem.ThemeSwatches

/** Renders each screen with made-up data, to look at (build/outputs/roborazzi). Not a substitute for the Fold. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun shot(name: String, mode: ThemeMode = ThemeMode.Light, content: @Composable () -> Unit) {
        compose.setContent {
            DeskTheme(mode = mode) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() } }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/app-$name.png")
    }

    private val issue = EditionRef("issue-9", "issue", 9, "2026-10-29")
    private val spot = EditionRef("spotlight-3", "spotlight", 3, "2026-11-02")
    private val p1 = PaperJson("A synthetic paper about how wide networks learn simple functions first", "Alpha, Beta, Gamma", "Example University", "https://arxiv.org/abs/2601.00001", "2601.00001", "FRESH", "Learning theory & generalization", "Preprint", "deep")
    private val p2 = PaperJson("Placeholder results on state-space models and long context", "Delta, Epsilon", "Sample Lab", "https://arxiv.org/abs/2601.00002", "2601.00002", "ACCEPTED", "Sequence models", "ICML 2026", "quick")
    private val p3 = PaperJson("An old foundational paper used as a stand-in", "Zeta", "", "https://example.org/paper", "", "FOUNDATIONAL", "Optimization", "", "quick")

    private val saved = listOf(
        SavedPaper("arxiv:2601.00001", p1, issue, "2026-10-30T10:00:00Z", zotero = true, zoteroKey = "ABC"),
        SavedPaper("arxiv:2601.00002", p2, spot, "2026-11-02T10:00:00Z", zotero = false, zoteroKey = null),
    )
    private val all = listOf(p1 to issue, p2 to spot, p3 to issue).mapIndexed { i, (p, e) ->
        PaperInEdition(ParsedPaper(if (p.arxiv.isNotBlank()) "arxiv:${p.arxiv}" else "web:example", p, PaperMatch.Arxiv, i, 10 + i), e, "Synthetic edition title")
    }

    @Test fun papersSaved() = shot("papers-saved") { PapersContent(saved, all, emptySet(), true, {}, { _, _ -> }, {}, { _, _ -> }) }

    @Test fun papersDark() = shot("papers-dark", ThemeMode.Dark) { PapersContent(saved, all, setOf("arxiv:2601.00002"), true, {}, { _, _ -> }, {}, { _, _ -> }) }

    @Test fun papersEmpty() = shot("papers-empty") { PapersContent(emptyList(), all, emptySet(), false, {}, { _, _ -> }, {}, { _, _ -> }) }

    private val quizzes = listOf(
        QuizRow(QuizEdition(spot, "A synthetic spotlight about attention sinks", "s3", "mcq", 3), QuizState("s3", "mcq", answered = 1, score = 1, total = 3), null),
        QuizRow(QuizEdition(issue, "What a made-up issue says about scaling", "q9", "open", 3), null, null),
        QuizRow(
            QuizEdition(EditionRef("spotlight-2", "spotlight", 2, "2026-10-26"), "Another placeholder spotlight", "s2", "mcq", 3),
            QuizState("s2", "mcq", answered = 3, score = 2, total = 3, done = true, wrongConcepts = listOf("Gate timing in selective SSMs")),
            QuizFeedback("s2", null, 2, 3, "", "Solid on the main idea; review gate timing.", listOf("Gate timing in selective SSMs")),
        ),
    )

    @Test fun quizzes() = shot("quizzes") { QuizzesContent(quizzes, {}) }

    private fun doneQuiz(n: Int, date: String) = QuizRow(
        QuizEdition(EditionRef("spotlight-$n", "spotlight", n, date), "Placeholder spotlight number $n", "s$n", "mcq", 3),
        QuizState("s$n", "mcq", answered = 3, score = n % 4, total = 3, done = true), null,
    )

    @Test fun quizzesByMonth() = shot("quizzes-months") {
        QuizzesContent(quizzes.take(1) + listOf(doneQuiz(8, "2026-11-05"), doneQuiz(7, "2026-10-29"), doneQuiz(6, "2026-10-19"), doneQuiz(5, "2026-09-28"), doneQuiz(4, "2026-09-14")), {})
    }

    @Test fun monthsOfQuizzesNewestFirst() {
        val months = quizMonths(listOf(doneQuiz(4, "2026-09-14"), doneQuiz(8, "2026-11-05"), doneQuiz(6, "2026-10-19")))
        org.junit.Assert.assertEquals(listOf("2026-11", "2026-10", "2026-09"), months.map { it.first })
    }

    @Test fun savedForAGeneralDigest() = shot("saved-general") {
        androidx.compose.runtime.CompositionLocalProvider(LocalNouns provides Nouns.Articles) { ProfileSummary(generalProfile) }
    }

    private val generalProfile = app.digestdesk.core.data.Profile(
        title = "Morning Brief", focus = "general", quiz = false,
        about = "A teacher who loves birds and follows local and world politics.",
        interests = listOf(
            app.digestdesk.core.data.Interest("Birds & nature", 5.0, "migration, conservation"),
            app.digestdesk.core.data.Interest("World news", 3.5),
            app.digestdesk.core.data.Interest("Local politics", 3.0),
        ),
    )

    private val actions = ScheduleActions({ _, _ -> }, { _, _ -> }, {}, { _, _, _ -> }, {}, {})
    private val now = ZonedDateTime.of(2026, 11, 1, 12, 0, 0, 0, java.time.ZoneId.of("Asia/Jerusalem"))

    @Test fun schedule() = shot("schedule") {
        ScheduleContent(
            ScheduleState(
                TaskInfo.DEFAULT,
                ScheduleControl(skips = setOf("2026-11-05"), delays = mapOf("2026-11-09" to "2026-11-09T19:46")),
                RunStatus("done", "spotlight-3", "2026-11-02", null, "2026-11-02T05:50:00Z", null),
                listOf(
                    DigestRequest("rabc", "now", "spotlight", "me", "Something on optimizers", "2026-11-01T09:00:00Z", "pending", null, null),
                    DigestRequest("nabc", "next", null, null, "More on state-space model generalization", "2026-10-30T09:00:00Z", "done", "Covered in Issue 9", null),
                ),
            ),
            fireConfigured = false, now = now, vm = actions, onOpenEdition = {},
        )
    }

    @Test fun slotSheet() = shot("slot-sheet", ThemeMode.Dark) {
        val usual = java.time.LocalDateTime.of(2026, 11, 9, 7, 46)
        val slot = Slot("2026-11-09", "spotlight", usual.atZone(java.time.ZoneId.of("Asia/Jerusalem")), SlotState.Scheduled, null, usual)
        SlotSheetBody(slot, usual, listOf("3 hours later" to usual.plusHours(3), "That evening" to usual.withHour(19), "The next morning" to usual.plusDays(1), "Two days later" to usual.plusDays(2)), {}, {}, {})
    }

    @Test fun schedulePaused() = shot("schedule-paused", ThemeMode.Sepia) {
        ScheduleContent(ScheduleState(control = ScheduleControl(pausedUntil = "2026-11-20")), fireConfigured = true, now = now, vm = actions, onOpenEdition = {})
    }

    private val settingsActions = SettingsActions({}, {}, {}, {}, {}, {}, {}, {})

    @Test fun settingsConnected() = shot("settings") {
        SettingsContent(
            SettingsState(SyncStatus(true, "someone/digest-data", false, System.currentTimeMillis() - 300_000, null, null, 2), notifications = true, zoteroUser = "123456"),
            ThemeMode.System, settingsActions,
        )
    }

    @Test fun settingsNew() = shot("settings-new", ThemeMode.Dark) {
        SettingsContent(SettingsState(SyncStatus(false, null, false, null, null, null, 0)), ThemeMode.Dark, settingsActions)
    }

    @Test @Config(qualifiers = "w624dp-h780dp-night-xxhdpi")
    fun topics() = shot("topics", ThemeMode.Dark) {
        androidx.compose.foundation.layout.Box(Modifier.padding(16.dp)) { TopicCloud(TopicMaker.make(all + all.map { it.copy(paper = it.paper.copy(key = it.paper.key + "x")) }, 5, 2), compact = true, onTopic = {}) }
    }

    @Test @Config(qualifiers = "w340dp-h700dp-xxhdpi")
    fun bottomBarNarrowLargeText() = shot("bottom-bar-narrow", ThemeMode.Dark) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(androidx.compose.ui.platform.LocalDensity.current.density, 1.3f),
        ) {
            androidx.compose.material3.NavigationBar {
                Dest.entries.forEach { d ->
                    NavigationBarItem(selected = d == Dest.Library, onClick = {}, icon = { androidx.compose.material3.Icon(d.icon, null) }, label = { NavLabel(d.label) })
                }
            }
        }
    }

    @Test fun themeSwatches() = shot("swatches") {
        androidx.compose.foundation.layout.Box(Modifier.padding(16.dp)) { ThemeSwatches(ThemeMode.Dark, {}) }
    }

    @Test fun profile() = shot("profile") {
        ProfileContent(
            Profile(about = "A made-up reader: studies ML, works as a data scientist.", interests = DEFAULT_INTERESTS.take(4).mapIndexed { i, it -> it.copy(level = 5.0 - i * 1.5) }),
            {}, {}, saved = true,
        )
    }
}
