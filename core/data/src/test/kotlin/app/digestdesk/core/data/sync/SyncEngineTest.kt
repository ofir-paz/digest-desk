package app.digestdesk.core.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.digestdesk.core.data.EditionRef
import app.digestdesk.core.data.EditionRepository
import app.digestdesk.core.data.UserData
import app.digestdesk.core.data.db.DeskDatabase
import app.digestdesk.core.data.files.EditionFileStore
import app.digestdesk.core.model.PaperJson
import app.digestdesk.core.security.PreferenceStore
import app.digestdesk.core.security.SecretStore
import app.digestdesk.core.security.Vault
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest

/**
 * Sync end to end against a small fake of GitHub's git API: editions and task files come down, the app's
 * own files go up as one commit, a race with the digest task is retried, and nothing is downloaded twice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncEngineTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: DeskDatabase
    private lateinit var editions: EditionRepository
    private lateinit var user: UserData
    private lateinit var sync: SyncEngine
    private val gh = FakeGitHub()

    private fun resource(path: String) = javaClass.classLoader!!.getResource("synthetic/$path")!!.readText()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DeskDatabase::class.java).allowMainThreadQueries().build()
        val vault = Vault.forTesting()
        editions = EditionRepository(db, EditionFileStore(File(tmp.root, "editions"), vault))
        user = UserData(db)
        editions.userData = user
        val secrets = SecretStore.create(File(tmp.root, "secrets.preferences_pb"), vault)
        sync = SyncEngine(db, editions, secrets, PreferenceStore(secrets), { r, t -> GitHubApi(r, t, gh.base) })
        gh.files["editions/issue-9/edition.json"] = resource("issue-9/edition.json")
        gh.files["editions/issue-9/edition.html"] = resource("issue-9/edition.html")
        gh.files["status/task.json"] = """{"schema":1,"slots":[{"weekday":1,"time":"07:46","kind":"spotlight"}],"enabled":true}"""
        gh.files["feedback/q9.json"] = """{"schema":1,"quiz":"q9","score":3,"total":4,"feedback":"**Good**","summary":"Fine","wrongConcepts":["x"]}"""
        gh.commit()
    }

    @After
    fun tearDown() { db.close(); gh.stop() }

    @Test
    fun pullsPushesAndRetries() = runBlocking {
        sync.connect("someone/digest-data", "github_pat_" + "x".repeat(40))

        // First sync: everything arrives, but no "new edition" notice for what was already there.
        val first = sync.sync()
        assertTrue(first.newEditions.isEmpty())
        assertEquals(listOf("issue-9"), editions.library().first().map { it.id })
        assertEquals("Fine", user.observeFeedback().first()["q9"]?.summary)
        assertEquals(1, user.observeTask().first().slots.size)

        // A new edition from the task is announced.
        gh.files["editions/spotlight-9/edition.json"] = resource("spotlight-9/edition.json")
        gh.files["editions/spotlight-9/edition.html"] = resource("spotlight-9/edition.html")
        gh.commit()
        assertEquals(listOf("spotlight-9"), sync.sync().newEditions.map { it.id })

        // Local changes: a save and a skip. The task pushes in the same moment, so the first push loses the race.
        val paper = PaperJson("A paper", "Alpha", url = "https://arxiv.org/abs/2601.00001", arxiv = "2601.00001")
        user.setSaved("arxiv:2601.00001", paper, EditionRef("issue-9", "issue", 9, "2026-10-29"), true)
        user.updateSchedule { it.copy(skips = it.skips + "2099-01-05") }
        gh.raceOnNextRef = true
        val pushed = sync.sync()
        assertEquals(2, pushed.pushed)
        assertTrue(Json.parseToJsonElement(gh.files.getValue("user/saved/arxiv-2601.00001.json")).jsonObject["pid"]!!.jsonPrimitive.content == "arxiv:2601.00001")
        assertTrue(gh.files.getValue("user/control/schedule.json").contains("2099-01-05"))
        assertTrue("the task's file survived the retry", gh.files.containsKey("status/run.json"))
        assertEquals(0, sync.status.first().pending)

        // Our own files are not downloaded again.
        gh.blobReads = 0
        gh.files["status/run.json"] = """{"schema":1,"state":"done"}"""
        gh.commit()
        sync.sync()
        assertEquals(1, gh.blobReads)

        // Unsaving deletes the file on GitHub.
        user.setSaved("arxiv:2601.00001", paper, null, false)
        sync.sync()
        assertFalse(gh.files.containsKey("user/saved/arxiv-2601.00001.json"))
    }

    @Test
    fun setsUpANewRepoAndStartsARunWithAnIssue() = runBlocking {
        sync.connect("someone/digest-data", "github_pat_" + "x".repeat(40))
        gh.files["DIGEST.md"] = "adapted by hand"
        gh.commit()
        sync.seed(mapOf("DIGEST.md" to "fresh instructions", "README.md" to "hello"))
        assertEquals("an existing DIGEST.md is kept", "adapted by hand", gh.files["DIGEST.md"])
        assertEquals("hello", gh.files["README.md"])
        sync.seed(mapOf("README.md" to "again"))
        assertEquals("an existing README is kept", "hello", gh.files["README.md"])
        assertTrue(SyncEngine.NOW_LABEL in gh.labels)
        sync.seed(emptyMap())   // the label already exists: no error

        assertTrue(sync.requestRun("r123", "a Spotlight"))
        val issue = gh.issues.single()
        assertEquals(SyncEngine.NOW_LABEL, issue["labels"]!!.jsonArray[0].jsonPrimitive.content)
        assertTrue(issue["body"]!!.jsonPrimitive.content.contains("r123"))
    }

    @Test
    fun startsAnEmptyRepoAndSendsWhatWaited() = runBlocking {
        gh.empty = true
        sync.connect("someone/digest-data", "github_pat_" + "x".repeat(40))
        val paper = PaperJson("A paper", "Alpha", url = "https://arxiv.org/abs/2601.00001", arxiv = "2601.00001")
        user.setSaved("arxiv:2601.00001", paper, null, true)
        assertEquals(1, sync.sync().pushed)
        assertTrue(gh.files.containsKey("README.md"))
        assertTrue(gh.files.containsKey("user/saved/arxiv-2601.00001.json"))
        assertEquals(0, sync.status.first().pending)
    }

    @Test
    fun badTokenGivesAClearMessage() = runBlocking {
        gh.acceptToken = false
        val e = runCatching { sync.connect("someone/digest-data", "github_pat_" + "y".repeat(40)) }.exceptionOrNull()
        assertTrue(e is SyncException && e.kind == SyncException.Kind.Auth)
        assertTrue(e!!.message!!.contains("token"))
    }

    /** Enough of api.github.com for sync: one repo, one branch, blobs addressed by git's own sha. */
    private class FakeGitHub {
        val files = linkedMapOf<String, String>()
        private val blobs = mutableMapOf<String, String>()
        private val trees = mutableMapOf<String, Map<String, String>>()   // tree sha -> path -> blob sha
        private val commits = mutableMapOf<String, String>()               // commit sha -> tree sha
        var head = ""
        var raceOnNextRef = false
        var acceptToken = true
        var blobReads = 0
        var empty = false
        private var counter = 0

        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val method = ex.requestHeaders.getFirst("X-HTTP-Method-Override") ?: ex.requestMethod
                val path = ex.requestURI.path.removePrefix("/repos/someone/digest-data")
                val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
                val (status, out) = synchronized(this@FakeGitHub) {
                    if (!acceptToken) 401 to "{}" else handle(method, path, body)
                }
                val bytes = out.toByteArray()
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                ex.close()
            }
            start()
        }
        val base = "http://127.0.0.1:${server.address.port}"

        fun stop() = server.stop(0)

        private fun sha(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        /** Commits the current [files] as the new head, as the task would. */
        @Synchronized
        fun commit() {
            val entries = files.mapValues { (_, c) -> GitHubApi.blobSha(c).also { blobs[it] = c } }
            val tree = sha("tree" + entries + counter++)
            trees[tree] = entries
            head = sha("commit$tree$counter").also { commits[it] = tree }
        }

        private fun handle(method: String, path: String, body: String): Pair<Int, String> = when {
            method == "GET" && path == "" -> 200 to """{"permissions":{"push":true}}"""
            method == "POST" && path == "/labels" -> if (labels.add(Json.parseToJsonElement(body).jsonObject["name"]!!.jsonPrimitive.content)) 201 to "{}" else 422 to "{}"
            method == "POST" && path == "/issues" -> { issues += Json.parseToJsonElement(body).jsonObject; 201 to """{"number":${issues.size}}""" }
            method == "GET" && path.startsWith("/contents/") -> if (files.containsKey(path.removePrefix("/contents/"))) 200 to "{}" else 404 to "{}"
            method == "GET" && path == "/commits/main" -> if (empty) 409 to """{"message":"Git Repository is empty."}""" else 200 to head
            method == "PUT" && path.startsWith("/contents/") -> {
                // Only allowed as the first commit here, which is all the app uses it for.
                val o = Json.parseToJsonElement(body).jsonObject
                files[path.removePrefix("/contents/")] = String(java.util.Base64.getDecoder().decode(o["content"]!!.jsonPrimitive.content))
                empty = false
                commit()
                201 to "{}"
            }
            method == "GET" && path.startsWith("/git/commits/") -> 200 to """{"tree":{"sha":"${commits[path.substringAfterLast('/')]}"}}"""
            method == "GET" && path.startsWith("/git/trees/") -> {
                val t = trees.getValue(path.substringAfterLast('/'))
                200 to """{"truncated":false,"tree":[${t.entries.joinToString(",") { """{"path":"${it.key}","type":"blob","sha":"${it.value}"}""" }}]}"""
            }
            method == "GET" && path.startsWith("/git/blobs/") -> { blobReads++; 200 to blobs.getValue(path.substringAfterLast('/')) }
            method == "POST" && path == "/git/trees" -> {
                val o = Json.parseToJsonElement(body).jsonObject
                val t = trees.getValue(o["base_tree"]!!.jsonPrimitive.content).toMutableMap()
                (o["tree"] as JsonArray).forEach { e ->
                    val eo = e.jsonObject
                    val p = eo["path"]!!.jsonPrimitive.content
                    if (eo["sha"] is JsonNull) t.remove(p) else eo["content"]!!.jsonPrimitive.content.let { c -> t[p] = GitHubApi.blobSha(c).also { blobs[it] = c } }
                }
                val s = sha("tree$t${counter++}")
                trees[s] = t
                201 to """{"sha":"$s"}"""
            }
            method == "POST" && path == "/git/commits" -> {
                val o = Json.parseToJsonElement(body).jsonObject
                val parent = o["parents"]!!.jsonArray[0].jsonPrimitive.content
                val s = sha("commit$body${counter++}")
                commits[s] = o["tree"]!!.jsonPrimitive.content
                pendingParent[s] = parent
                201 to """{"sha":"$s"}"""
            }
            method == "PATCH" && path == "/git/refs/heads/main" -> {
                val s = Json.parseToJsonElement(body).jsonObject["sha"]!!.jsonPrimitive.content
                if (raceOnNextRef) {
                    // The task pushed first: head moved, this update is not a fast-forward.
                    raceOnNextRef = false
                    files["status/run.json"] = """{"schema":1,"state":"writing"}"""
                    commit()
                    422 to """{"message":"Update is not a fast forward"}"""
                } else if (pendingParent[s] != head) {
                    422 to "{}"
                } else {
                    head = s
                    files.clear()
                    trees.getValue(commits.getValue(s)).forEach { (p, b) -> files[p] = blobs.getValue(b) }
                    200 to "{}"
                }
            }
            else -> 404 to "{}"
        }

        private val pendingParent = mutableMapOf<String, String>()
        val labels = mutableSetOf<String>()
        val issues = mutableListOf<kotlinx.serialization.json.JsonObject>()
    }
}
