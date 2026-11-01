package com.ofirpaz.digestdesk.feature.reader

import com.ofirpaz.digestdesk.core.model.EditionDetail
import com.ofirpaz.digestdesk.core.model.EditionJson
import com.ofirpaz.digestdesk.core.model.EditionKind
import com.ofirpaz.digestdesk.core.model.LibraryEdition
import com.ofirpaz.digestdesk.core.model.Neighbours
import com.ofirpaz.digestdesk.core.model.OutlineItem
import com.ofirpaz.digestdesk.core.model.OutlineKind
import com.ofirpaz.digestdesk.core.model.ReadingState
import com.ofirpaz.digestdesk.core.reader.ReaderEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class FakeStore : ReaderStore {
        val saves = mutableListOf<List<Any>>()
        val readCalls = mutableListOf<Pair<String, Boolean>>()
        val sizes = mutableListOf<Float>()
        val size = MutableStateFlow<Float?>(null)
        var reading: ReadingState? = null
        var markReadOnSave = false
        var older: LibraryEdition? = null
        var newer: LibraryEdition? = null
        val known = mutableSetOf("issue-5")

        override suspend fun detail(id: String): EditionDetail? =
            if (id !in known) null else EditionDetail(
                meta = EditionJson(id = id, kind = "issue", n = 5, date = "2026-10-29", title = "A title"),
                kind = EditionKind.Issue, papers = emptyList(),
                outline = listOf(OutlineItem("Overview", OutlineKind.Overview, 0), OutlineItem("Paper", OutlineKind.Deep, 6)),
                blockCount = 88, questions = emptyList(),
            )
        override suspend fun readingState(id: String) = reading
        override suspend fun neighbours(id: String) = Neighbours(older, newer)
        override suspend fun savePosition(id: String, block: Int, offset: Float, progress: Float): Boolean {
            saves += listOf(id, block, offset, progress); return markReadOnSave
        }
        override suspend fun setRead(id: String, read: Boolean) { readCalls += id to read }
        override suspend fun editionHtml(id: String): String? = null
        override fun observeTextSize(): Flow<Float?> = size
        override suspend fun putTextSize(sp: Float) { sizes += sp; size.value = sp }
    }

    private fun neighbour(id: String, n: Int) =
        LibraryEdition(id, EditionKind.Issue, n, "2026-10-2$n", "Title $n", "", 8, 15, false, 0f, null, "all")

    private fun position(id: String = "issue-5", block: Int, progress: Float, offset: Float = -4f) = ReaderEvent.Position(id, block, offset, progress)

    @Test
    fun `opening loads the edition, the saved place and the neighbours`() = runTest(dispatcher) {
        val store = FakeStore().apply {
            reading = ReadingState(read = false, progress = 0.4f, anchorBlock = 37, anchorOffset = -12f)
            older = neighbour("issue-4", 4); newer = neighbour("issue-6", 6)
        }
        val vm = ReaderViewModel { store }
        vm.open("issue-5"); advanceUntilIdle()
        val s = vm.state.value
        assertFalse(s.loading); assertFalse(s.missing)
        assertEquals("ISSUE 5 · THU 29 OCT", s.kicker)
        assertEquals("A title", s.title)
        assertEquals(88, s.blockCount)
        assertEquals(2, s.outline.size)
        assertEquals(0.4f, s.progress, 0f)
        val r = s.request!!
        assertEquals("issue-5", r.id)
        assertEquals(37, r.anchor!!.block)
        assertEquals(-12f, r.anchor.offset, 0f)
        assertEquals("issue-4", r.nav!!.older!!.id)
        assertEquals("Issue 4", r.nav.older!!.label)
        assertEquals("issue-6", r.nav.newer!!.id)
    }

    @Test
    fun `reopening the same edition asks the page to load it again`() = runTest(dispatcher) {
        val vm = ReaderViewModel { FakeStore() }
        vm.open("issue-5"); advanceUntilIdle()
        val first = vm.state.value.request!!.serial
        vm.open("issue-5"); advanceUntilIdle()
        assertTrue("a new request, so a fresh web view gets the edition", vm.state.value.request!!.serial > first)
    }

    @Test
    fun `an edition never opened starts at the top`() = runTest(dispatcher) {
        val vm = ReaderViewModel { FakeStore() }
        vm.open("issue-5"); advanceUntilIdle()
        assertNull(vm.state.value.request!!.anchor)
    }

    @Test
    fun `an edition that is not stored is reported as missing`() = runTest(dispatcher) {
        val vm = ReaderViewModel { FakeStore() }
        vm.open("issue-99"); advanceUntilIdle()
        assertTrue(vm.state.value.missing)
        assertFalse(vm.state.value.loading)
        assertNull(vm.state.value.request)
    }

    @Test
    fun `the progress line follows at once and storage is written once after a pause`() = runTest(dispatcher) {
        val store = FakeStore()
        val vm = ReaderViewModel { store }
        vm.open("issue-5"); advanceUntilIdle()

        vm.onPosition(position(block = 3, progress = 0.1f))
        vm.onPosition(position(block = 5, progress = 0.2f))
        vm.onPosition(position(block = 9, progress = 0.3f))
        assertEquals("the screen updates immediately", 0.3f, vm.state.value.progress, 0f)
        runCurrent()
        assertTrue("nothing is written yet", store.saves.isEmpty())

        advanceTimeBy(600); runCurrent()
        assertEquals("one write with the latest values", listOf(listOf<Any>("issue-5", 9, -4f, 0.3f)), store.saves)
        assertEquals(9, vm.lastAnchor!!.block)
    }

    @Test
    fun `flush writes right away, for leaving the screen`() = runTest(dispatcher) {
        val store = FakeStore()
        val vm = ReaderViewModel { store }
        vm.open("issue-5"); advanceUntilIdle()
        vm.onPosition(position(block = 12, progress = 0.5f))
        vm.flush(); advanceUntilIdle()
        assertEquals(1, store.saves.size)
        advanceTimeBy(2000); runCurrent()
        assertEquals("the pending timer did not write a second time", 1, store.saves.size)
    }

    @Test
    fun `positions for another edition are ignored`() = runTest(dispatcher) {
        val store = FakeStore()
        val vm = ReaderViewModel { store }
        vm.open("issue-5"); advanceUntilIdle()
        vm.onPosition(position(id = "issue-4", block = 3, progress = 0.9f))
        vm.flush(); advanceUntilIdle()
        assertTrue(store.saves.isEmpty())
        assertEquals(0f, vm.state.value.progress, 0f)
    }

    @Test
    fun `crossing the read line shows a note once`() = runTest(dispatcher) {
        val store = FakeStore().apply { markReadOnSave = true }
        val vm = ReaderViewModel { store }
        vm.open("issue-5"); advanceUntilIdle()
        vm.onPosition(position(block = 80, progress = 0.95f))
        advanceTimeBy(600); runCurrent()
        assertTrue(vm.state.value.read)
        assertEquals("Marked as read", vm.state.value.message)
        vm.onMessageShown()
        assertNull(vm.state.value.message)
    }

    @Test
    fun `marking read or unread by hand updates the screen and storage`() = runTest(dispatcher) {
        val store = FakeStore()
        val vm = ReaderViewModel { store }
        vm.open("issue-5"); advanceUntilIdle()
        vm.setRead(true); advanceUntilIdle()
        assertTrue(vm.state.value.read)
        vm.setRead(false); advanceUntilIdle()
        assertFalse(vm.state.value.read)
        assertEquals(listOf("issue-5" to true, "issue-5" to false), store.readCalls)
    }

    @Test
    fun `opening another edition saves the place in the first and starts clean`() = runTest(dispatcher) {
        val store = FakeStore().apply { known += "issue-4" }
        val vm = ReaderViewModel { store }
        vm.open("issue-5"); advanceUntilIdle()
        vm.onPosition(position(block = 30, progress = 0.6f))
        vm.open("issue-4"); advanceUntilIdle()
        assertEquals("the first edition's place was saved", listOf<Any>("issue-5", 30, -4f, 0.6f), store.saves.single())
        assertEquals("issue-4", vm.state.value.id)
        assertEquals(0f, vm.state.value.progress, 0f)
        assertNotNull(vm.state.value.request)
    }

    @Test
    fun `text size steps and is remembered`() = runTest(dispatcher) {
        val store = FakeStore()
        val vm = ReaderViewModel { store }
        advanceUntilIdle()
        assertNull(vm.textSize.value)
        vm.stepTextSize(1, default = 18f); advanceUntilIdle()
        assertEquals(19f, vm.textSize.value!!, 0f)
        vm.stepTextSize(1, default = 18f); advanceUntilIdle()
        assertEquals(20f, vm.textSize.value!!, 0f)
        vm.stepTextSize(-1, default = 18f); advanceUntilIdle()
        assertEquals(listOf(19f, 20f, 19f), store.sizes)
    }
}
