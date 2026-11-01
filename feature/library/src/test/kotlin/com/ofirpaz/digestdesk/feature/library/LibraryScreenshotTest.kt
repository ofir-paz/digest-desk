package com.ofirpaz.digestdesk.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import com.ofirpaz.digestdesk.core.model.EditionKind
import com.ofirpaz.digestdesk.core.model.LibraryEdition
import com.ofirpaz.digestdesk.core.model.LibraryFilter
import com.ofirpaz.digestdesk.core.model.LibraryGrouping
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun edition(
    kind: EditionKind, n: Int, date: String, title: String, dek: String,
    read: Boolean = false, progress: Float = 0f, min: Int = 8, full: Int? = 15,
) = LibraryEdition("${kind.wire}-$n", kind, n, date, title, dek, min, full, read, progress, null, "all")

// Invented content. Nothing here comes from a real edition.
private val sample = listOf(
    edition(EditionKind.Spotlight, 2, "2026-11-09", "A made-up spotlight about toy networks", "One imaginary paper, read closely, with a pretend quiz at the end.", min = 6, full = null),
    edition(EditionKind.Issue, 7, "2026-11-05", "How many bits does an imaginary network hold, and why does a very long headline wrap onto a second line", "Three invented results about compression, a made-up benchmark, and a short quiz for the curious.", progress = 0.42f),
    edition(EditionKind.Spotlight, 1, "2026-11-02", "Another invented spotlight", "A short summary used only in tests.", read = true, min = 7, full = null),
    edition(EditionKind.Issue, 6, "2026-10-29", "Simplicity, volume and imaginary dynamics", "Four fictional papers attack the question from both sides.", read = true),
    edition(EditionKind.Issue, 5, "2026-10-26", "A quiet edition", "", min = 5, full = 9),
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LibraryScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun shot(name: String, mode: ThemeMode = ThemeMode.Light, state: LibraryUiState) {
        compose.setContent { DeskTheme(mode = mode) { Screen(state) } }
        compose.onNode(isRoot()).captureRoboImage("build/outputs/roborazzi/library-$name.png")
    }

    private val populated = LibraryUiState(
        loading = false, months = LibraryGrouping.byMonth(sample), totalEditions = sample.size,
    )

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun coverLight() = shot("cover-light", state = populated)

    @Test @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun coverDark() = shot("cover-dark", ThemeMode.Dark, populated)

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun coverSepia() = shot("cover-sepia", ThemeMode.Sepia, populated)

    @Test @Config(qualifiers = "w840dp-h900dp-xxhdpi")
    fun innerLight() = shot("inner-light", state = populated)

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun searching() = shot(
        "cover-search", state = populated.copy(
            searchOpen = true, query = "imaginary",
            months = LibraryGrouping.byMonth(sample.filter { "imaginary" in (it.title + it.dek).lowercase() }),
        ),
    )

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun noMatches() = shot("cover-no-matches", state = populated.copy(searchOpen = true, query = "zzzz", months = emptyList()))

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun unreadFilter() = shot(
        "cover-unread", state = populated.copy(
            filter = LibraryFilter.Unread, months = LibraryGrouping.byMonth(sample.filter { !it.read }),
        ),
    )

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun firstRunEmpty() = shot("cover-empty", state = LibraryUiState(loading = false))

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun loading() = shot("cover-loading", state = LibraryUiState(loading = true))

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun storageError() = shot("cover-error", state = LibraryUiState(loading = false, storageError = true))
}

@Composable
private fun Screen(state: LibraryUiState) = LibraryScreen(
    state = state, onQuery = {}, onSearchOpen = {}, onFilter = {}, onOpen = {}, onToggleRead = {},
    onImport = {}, onMessageShown = {},
)
