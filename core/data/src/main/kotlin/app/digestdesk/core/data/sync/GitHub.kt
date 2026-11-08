package app.digestdesk.core.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Something went wrong talking to GitHub. [message] is safe to show: it never contains the token or file contents. */
public open class SyncException(message: String, public val kind: Kind) : Exception(message) {
    public enum class Kind { Auth, NotFound, RateLimited, Conflict, Network, Server }
}

/** Where the data lives: `owner/name` on GitHub, branch `main`. */
public data class RepoRef(val owner: String, val name: String) {
    override fun toString(): String = "$owner/$name"

    public companion object {
        private val PART = Regex("[A-Za-z0-9_.-]{1,100}")

        /** Accepts `owner/name`, or a pasted github.com address. Null if it doesn't look like a repo. */
        public fun parse(text: String): RepoRef? {
            val t = text.trim().removeSuffix("/").removeSuffix(".git")
                .replace(Regex("^(https?://)?(www\\.)?github\\.com/"), "")
            val parts = t.split("/")
            if (parts.size != 2 || !parts.all { PART.matches(it) }) return null
            return RepoRef(parts[0], parts[1])
        }
    }
}

/** The repo exists but has no commits yet (made on GitHub without a README). [GitHubApi.start] fixes that. */
internal class EmptyRepoException : SyncException("The data repo is empty.", Kind.NotFound)

internal data class TreeEntry(val path: String, val sha: String)

/** The few GitHub REST calls sync needs. Blocking calls run on the IO dispatcher. */
internal class GitHubApi(
    private val repo: RepoRef,
    private val token: String,
    private val base: String = "https://api.github.com",
) {
    private val path = "/repos/${enc(repo.owner)}/${enc(repo.name)}"

    /** Checks that the token can see the repo and write to it. */
    suspend fun check(): Boolean {
        val o = json(call("GET", path)).jsonObject
        val perms = o["permissions"] as? JsonObject
        return perms?.get("push")?.jsonPrimitive?.content == "true"
    }

    /** The head commit of main, or null if unchanged since [etag]. Returns the sha and the new ETag. */
    suspend fun head(etag: String?): Pair<String, String?>? {
        val r = call("GET", "$path/commits/main", accept = "application/vnd.github.sha", etag = etag, allowNotModified = true)
        if (r.status == 304) return null
        return r.body.trim() to r.etag
    }

    suspend fun commitTree(commitSha: String): String =
        json(call("GET", "$path/git/commits/$commitSha")).jsonObject["tree"]!!.jsonObject["sha"]!!.jsonPrimitive.content

    suspend fun tree(sha: String): List<TreeEntry> {
        val o = json(call("GET", "$path/git/trees/$sha?recursive=1")).jsonObject
        if (o["truncated"]?.jsonPrimitive?.content == "true") throw SyncException("The data repo is too large to read", SyncException.Kind.Server)
        return o["tree"]!!.jsonArray.mapNotNull {
            val e = it.jsonObject
            if (e["type"]?.jsonPrimitive?.content != "blob") null
            else TreeEntry(e["path"]!!.jsonPrimitive.content, e["sha"]!!.jsonPrimitive.content)
        }
    }

    suspend fun blob(sha: String): String = call("GET", "$path/git/blobs/$sha", accept = "application/vnd.github.raw+json").body

    /** Writes [changes] (path to content, null = delete) as one commit on top of [parent]. Returns the new commit sha. */
    suspend fun commit(parent: String, baseTree: String, changes: Map<String, String?>, message: String): String {
        val treeBody = buildJsonObject {
            put("base_tree", baseTree)
            put("tree", buildJsonArray {
                changes.forEach { (p, content) ->
                    add(buildJsonObject {
                        put("path", p); put("mode", "100644"); put("type", "blob")
                        if (content == null) put("sha", JsonNull) else put("content", content)
                    })
                }
            })
        }
        val tree = json(call("POST", "$path/git/trees", body = treeBody)).jsonObject["sha"]!!.jsonPrimitive.content
        val commitBody = buildJsonObject {
            put("message", message); put("tree", tree)
            put("parents", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(parent)) })
        }
        val sha = json(call("POST", "$path/git/commits", body = commitBody)).jsonObject["sha"]!!.jsonPrimitive.content
        call("PATCH", "$path/git/refs/heads/main", body = buildJsonObject { put("sha", sha); put("force", false) })
        return sha
    }

    internal suspend fun callJson(method: String, url: String, body: JsonElement? = null): JsonObject =
        json(call(method, url, body = body)).jsonObject

    internal suspend fun callJsonArray(method: String, url: String): kotlinx.serialization.json.JsonArray =
        json(call(method, url)) as? kotlinx.serialization.json.JsonArray ?: throw SyncException("GitHub didn't answer as expected", SyncException.Kind.Server)

    /** Writes files on top of main in one commit (used when setting up a new repo). */
    suspend fun writeFiles(files: Map<String, String>, message: String): String {
        val head = try {
            head(null)?.first
        } catch (_: EmptyRepoException) {
            start(); head(null)?.first
        } ?: throw EmptyRepoException()
        return commit(head, commitTree(head), files, message)
    }

    /**
     * Gives an empty repo its first commit, a short README on `main`. GitHub's git-data calls refuse to work on a
     * repo with no commits, but the contents API can make the first one.
     */
    suspend fun start() {
        val readme = "# Digest data\n\nEditions and reading state for the Digest Desk app. Keep this repo private.\n"
        call("PUT", "$path/contents/README.md", body = buildJsonObject {
            put("message", "app: start the digest repo")
            put("content", java.util.Base64.getEncoder().encodeToString(readme.toByteArray(Charsets.UTF_8)))
            put("branch", "main")
        })
    }

    /** Whether the repo has a file at [file] on main. */
    suspend fun exists(file: String): Boolean = try {
        call("GET", "$path/contents/" + file.split('/').joinToString("/") { enc(it) })
        true
    } catch (e: SyncException) {
        if (e.kind == SyncException.Kind.NotFound) false else throw e
    }

    /** Adds a label if it isn't there yet. */
    suspend fun ensureLabel(name: String, color: String, description: String) {
        try {
            call("POST", "$path/labels", body = buildJsonObject { put("name", name); put("color", color); put("description", description) })
        } catch (e: SyncException) {
            if (e.kind != SyncException.Kind.Conflict) throw e   // 422: it exists already
        }
    }

    /** Opens an issue. Returns its number. */
    suspend fun openIssue(title: String, body: String, labels: List<String>): Int {
        val o = json(call("POST", "$path/issues", body = buildJsonObject {
            put("title", title); put("body", body)
            put("labels", buildJsonArray { labels.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        })).jsonObject
        return o["number"]!!.jsonPrimitive.content.toInt()
    }

    private class Response(val status: Int, val body: String, val etag: String?)

    private fun json(r: Response): JsonElement = Json.parseToJsonElement(r.body)

    private suspend fun call(
        method: String,
        url: String,
        accept: String = "application/vnd.github+json",
        etag: String? = null,
        body: JsonElement? = null,
        allowNotModified: Boolean = false,
    ): Response = withContext(Dispatchers.IO) {
        val c = try {
            (URL(base + url).openConnection() as HttpURLConnection)
        } catch (e: IOException) {
            throw SyncException("No connection", SyncException.Kind.Network)
        }
        try {
            try {
                c.requestMethod = method   // Android's HttpURLConnection accepts PATCH
            } catch (_: java.net.ProtocolException) {
                // The desktop JVM (tests) doesn't; the test server honours this header instead.
                c.requestMethod = "POST"
                c.setRequestProperty("X-HTTP-Method-Override", method)
            }
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.useCaches = false
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            c.setRequestProperty("User-Agent", "DigestDesk-Android")
            if (etag != null) c.setRequestProperty("If-None-Match", etag)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = c.responseCode
            if (status == 304 && allowNotModified) return@withContext Response(304, "", etag)
            if (status in 200..299) {
                val text = c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                return@withContext Response(status, text, c.getHeaderField("ETag"))
            }
            val remaining = c.getHeaderField("x-ratelimit-remaining")
            throw when {
                status == 401 -> SyncException("GitHub rejected the token. Replace it in Settings.", SyncException.Kind.Auth)
                (status == 403 || status == 429) && (remaining == "0" || status == 429) ->
                    SyncException("GitHub asked us to slow down. Trying again later.", SyncException.Kind.RateLimited)
                status == 403 -> SyncException("The token can't write to this repo. Give it Contents: read and write.", SyncException.Kind.Auth)
                status == 404 -> SyncException("Repo not found, or the token can't see it.", SyncException.Kind.NotFound)
                status == 409 && url.contains("/commits/main") -> EmptyRepoException()
                status == 422 || status == 409 -> SyncException("Someone else wrote first", SyncException.Kind.Conflict)
                else -> SyncException("GitHub answered $status", SyncException.Kind.Server)
            }
        } catch (e: SyncException) {
            throw e
        } catch (e: IOException) {
            throw SyncException("No connection", SyncException.Kind.Network)
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        /** The sha git gives a file with this content, so a pushed file isn't downloaded again. */
        fun blobSha(content: String): String {
            val bytes = content.toByteArray(Charsets.UTF_8)
            val md = MessageDigest.getInstance("SHA-1")
            md.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
            md.update(bytes)
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
