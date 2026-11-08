package app.digestdesk.core.data.sync

import androidx.room.withTransaction
import app.digestdesk.core.data.EditionRepository
import app.digestdesk.core.data.ImportOutcome
import app.digestdesk.core.data.db.DeskDatabase
import app.digestdesk.core.data.db.RepoFileEntity
import app.digestdesk.core.model.ReadingRecord
import app.digestdesk.core.security.PreferenceStore
import app.digestdesk.core.security.Secret
import app.digestdesk.core.security.SecretStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** A new edition that arrived in a sync, for the notification. */
public data class NewEdition(val id: String, val label: String, val title: String)

public data class SyncResult(val newEditions: List<NewEdition>, val pulled: Int, val pushed: Int)

/** What the status line shows. */
public data class SyncStatus(
    val connected: Boolean,
    val repo: String?,
    val running: Boolean,
    /** Epoch millis of the last successful sync, or null. */
    val lastSuccess: Long?,
    val lastError: String?,
    val errorKind: SyncException.Kind?,
    val pending: Int,
)

/**
 * Keeps the phone and the private data repo in step. Pull: read the repo's file list, download only what
 * changed, import editions, keep task-written status. Push: send the app's own changes (everything under
 * `user/`) as one commit. Each file has one writer, so a push that loses a race just rebuilds on the new head.
 */
public class SyncEngine internal constructor(
    private val db: DeskDatabase,
    private val editions: EditionRepository,
    private val secrets: SecretStore,
    private val prefs: PreferenceStore,
    private val apiFactory: (RepoRef, String) -> GitHubApi = { r, t -> GitHubApi(r, t) },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val repo = db.repo()
    private val mutex = Mutex()
    private val running = MutableStateFlow(false)
    private val _lastError = MutableStateFlow<Pair<String, SyncException.Kind>?>(null)

    public val isRunning: StateFlow<Boolean> = running.asStateFlow()

    public val status: Flow<SyncStatus> = combine(
        prefs.observeString(REPO), prefs.observeString(LAST_OK), running, _lastError, repo.observeOutboxCount(),
    ) { r, ok, run, err, pending ->
        SyncStatus(r != null, r, run, ok?.toLongOrNull(), err?.first, err?.second, pending)
    }

    public suspend fun repoRef(): RepoRef? = prefs.observeString(REPO).first()?.let(RepoRef::parse)

    /** Checks the repo and token live, then stores them (the token encrypted). Throws [SyncException] with a clear message. */
    public suspend fun connect(repoText: String, token: String) {
        val ref = RepoRef.parse(repoText) ?: throw SyncException("Write it as owner/name, for example your-name/digest-data", SyncException.Kind.NotFound)
        val t = token.trim()
        if (t.length < 20 || t.any { it.isWhitespace() }) throw SyncException("That doesn't look like a GitHub token", SyncException.Kind.Auth)
        val api = apiFactory(ref, t)
        if (!api.check()) throw SyncException("The token can read the repo but not write to it. Give it Contents: read and write.", SyncException.Kind.Auth)
        val sameRepo = repoRef() == ref
        secrets.put(TOKEN, Secret(t))
        prefs.putString(REPO, ref.toString())
        if (!sameRepo) {
            // A different repo: forget what we knew about the old one (local editions and reading are kept).
            prefs.remove(HEAD); prefs.remove(ETAG)
            db.withTransaction { repo.all().filter { it.content == null || !it.path.startsWith("user/") }.forEach { repo.delete(it.path) } }
        }
        _lastError.value = null
    }

    /**
     * Prepares a freshly made repo for a digest: writes [files] (for example DIGEST.md and README.md) in one
     * commit and adds the label that asks the digest for an edition now. Call after [connect].
     */
    public suspend fun seed(files: Map<String, String>) {
        val api = api() ?: throw SyncException("Not connected", SyncException.Kind.Auth)
        // A key without issue access can't add the label; the files still go in.
        try { api.ensureLabel(NOW_LABEL, "1e5a96", "Opened by the Digest Desk app: write an edition now") } catch (e: SyncException) { if (e.kind != SyncException.Kind.Auth) throw e }
        // Never overwrite what is already there: instructions someone adapted, or their own README.
        val fresh = files.filterKeys { !api.exists(it) }
        if (fresh.isNotEmpty()) api.writeFiles(fresh, "app: set up the digest")
    }

    /**
     * Asks the digest to run now by opening an issue with the [NOW_LABEL] label; a digest set up from the app
     * starts on that. Returns false if the issue couldn't be opened (offline, or a token without issue access).
     */
    public suspend fun requestRun(requestId: String, summary: String): Boolean = try {
        api()?.openIssue("Digest request: $summary", "Opened by the Digest Desk app for request `$requestId`. The digest closes it when the edition is out.", listOf(NOW_LABEL)) != null
    } catch (_: SyncException) {
        false
    }

    private suspend fun api(): GitHubApi? {
        val ref = repoRef() ?: return null
        val token = secrets.get(TOKEN)?.reveal() ?: return null
        return apiFactory(ref, token)
    }

    /** Forgets the repo and token. Everything on the phone stays. */
    public suspend fun disconnect() {
        secrets.remove(TOKEN)
        prefs.remove(REPO); prefs.remove(HEAD); prefs.remove(ETAG)
    }

    /** Pulls, then pushes. Safe to call from anywhere; overlapping calls wait for each other. */
    public suspend fun sync(): SyncResult = mutex.withLock {
        val ref = repoRef() ?: return SyncResult(emptyList(), 0, 0)
        val token = secrets.get(TOKEN)?.reveal() ?: return SyncResult(emptyList(), 0, 0)
        val api = apiFactory(ref, token)
        running.value = true
        try {
            val firstSync = prefs.observeString(HEAD).first() == null
            val pull = try {
                pull(api)
            } catch (_: EmptyRepoException) {
                api.start()   // a repo made on GitHub without a README: give it a first commit, then carry on
                pull(api)
            }
            val pushed = push(api)
            prefs.putString(LAST_OK, clock().toString())
            _lastError.value = null
            SyncResult(if (firstSync) emptyList() else pull.first, pull.second, pushed)
        } catch (e: SyncException) {
            _lastError.value = e.message.orEmpty() to e.kind
            throw e
        } finally {
            running.value = false
        }
    }

    // ---- Pull ----

    private suspend fun pull(api: GitHubApi): Pair<List<NewEdition>, Int> {
        val known = prefs.observeString(HEAD).first()
        val etag = prefs.observeString(ETAG).first()
        val head = api.head(etag?.takeIf { known != null }) ?: return emptyList<NewEdition>() to 0
        if (head.first == known) {
            head.second?.let { prefs.putString(ETAG, it) }
            return emptyList<NewEdition>() to 0
        }
        val remote = api.tree(api.commitTree(head.first)).associate { it.path to it.sha }
        val local = repo.all().associateBy { it.path }
        val pending = repo.outboxPaths().toSet()
        val newEditions = mutableListOf<NewEdition>()
        var count = 0

        // Editions: re-import when either of the two files changed.
        val editionIds = remote.keys.mapNotNull { EDITION_FILE.matchEntire(it)?.groupValues?.get(1) }.toSet()
        val gate = Semaphore(4)
        coroutineScope {
            editionIds.filter { id ->
                listOf("json", "html").any { ext -> val p = "editions/$id/edition.$ext"; remote[p] != local[p]?.sha }
            }.map { id ->
                async {
                    gate.withPermit {
                        val jsonPath = "editions/$id/edition.json"
                        val htmlPath = "editions/$id/edition.html"
                        val json = api.blob(remote.getValue(jsonPath))
                        val html = remote[htmlPath]?.let { api.blob(it) } ?: return@withPermit
                        when (val outcome = editions.import(json, html)) {
                            is ImportOutcome.Added -> newEditions += NewEdition(outcome.id, labelOf(json), titleOf(json))
                            is ImportOutcome.Failed -> return@withPermit   // keep any previous copy; try again next change
                            else -> Unit
                        }
                        repo.upsert(RepoFileEntity(jsonPath, remote[jsonPath], null))
                        repo.upsert(RepoFileEntity(htmlPath, remote[htmlPath], null))
                        count++
                    }
                }
            }.awaitAll()
        }

        // Everything else that is JSON: status, feedback and the app's own files.
        coroutineScope {
            remote.filter { (p, sha) ->
                p.endsWith(".json") && (p.startsWith("user/") || p.startsWith("status/") || p.startsWith("feedback/")) &&
                    local[p]?.sha != sha && p !in pending
            }.map { (p, sha) ->
                async {
                    gate.withPermit {
                        val text = api.blob(sha)
                        repo.upsert(RepoFileEntity(p, sha, text))
                        if (p.startsWith("user/reading/")) applyReading(p, text)
                        count++
                    }
                }
            }.awaitAll()
        }

        // Files removed on GitHub.
        for ((p, row) in local) {
            if (p in remote || p in pending || row.sha == null) continue
            val removedEdition = EDITION_FILE.matchEntire(p)?.groupValues?.get(1)
            if (removedEdition != null && p.endsWith(".json")) editions.delete(removedEdition)
            repo.delete(p)
        }

        prefs.putString(HEAD, head.first)
        head.second?.let { prefs.putString(ETAG, it) }
        return newEditions to count
    }

    private suspend fun applyReading(path: String, text: String) {
        val o = try { Json.parseToJsonElement(text) as? JsonObject } catch (_: Exception) { null } ?: return
        val id = path.removePrefix("user/reading/").removeSuffix(".json")
        val anchor = o["anchor"] as? JsonObject
        val record = ReadingRecord(
            editionId = id,
            read = (o["read"] as? JsonPrimitive)?.booleanOrNull ?: false,
            readAt = (o["readAt"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
            progress = ((o["progress"] as? JsonPrimitive)?.doubleOrNull ?: 0.0).toFloat(),
            anchorBlock = (anchor?.get("block") as? JsonPrimitive)?.intOrNull,
            anchorOffset = (anchor?.get("offset") as? JsonPrimitive)?.doubleOrNull?.toFloat(),
            updatedAt = (o["updatedAt"] as? JsonPrimitive)?.content ?: return,
        )
        editions.applyRemoteReading(record)
    }

    // ---- Push ----

    private suspend fun push(api: GitHubApi): Int {
        val changes = repo.outbox()
        if (changes.isEmpty()) return 0
        var attempt = 0
        while (true) {
            try {
                val head = api.head(null)!!.first
                val baseTree = api.commitTree(head)
                val present = api.tree(baseTree).map { it.path }.toSet()
                // Deleting a file GitHub doesn't have is an error; such a delete is already done.
                val batch = changes.filter { it.content != null || it.path in present }
                if (batch.isNotEmpty()) {
                    val summary = batch.map { it.path.substringAfter("user/").substringBefore('/') }.distinct().joinToString(", ")
                    val sha = api.commit(head, baseTree, batch.associate { it.path to it.content }, "app: $summary")
                    prefs.putString(HEAD, sha)
                }
                db.withTransaction {
                    for (c in changes) {
                        repo.dequeue(c.path, c.updatedAt)
                        if (c.content != null) repo.get(c.path)?.takeIf { it.content == c.content }?.let {
                            repo.upsert(it.copy(sha = GitHubApi.blobSha(c.content)))
                        }
                    }
                }
                return batch.size
            } catch (e: SyncException) {
                if (e.kind != SyncException.Kind.Conflict || ++attempt >= 3) throw e
                delay(1_000L * attempt)
            }
        }
    }

    private fun labelOf(json: String): String {
        val o = try { Json.parseToJsonElement(json) as? JsonObject } catch (_: Exception) { null }
        val kind = (o?.get("kind") as? JsonPrimitive)?.content
        val n = (o?.get("n") as? JsonPrimitive)?.content
        return "${if (kind == "spotlight") "Spotlight" else "Issue"} #$n"
    }

    private fun titleOf(json: String): String {
        val o = try { Json.parseToJsonElement(json) as? JsonObject } catch (_: Exception) { null }
        return (o?.get("title") as? JsonPrimitive)?.content.orEmpty()
    }

    public fun observeConnected(): Flow<Boolean> = prefs.observeString(REPO).map { it != null }

    internal companion object {
        const val TOKEN = "github.token"
        const val NOW_LABEL = "digest-now"
        const val REPO = "sync.repo"
        const val HEAD = "sync.head"
        const val ETAG = "sync.etag"
        const val LAST_OK = "sync.lastOk"
        val EDITION_FILE = Regex("editions/([A-Za-z0-9][A-Za-z0-9._-]{0,63})/edition\\.(json|html)")
    }
}
