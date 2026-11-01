package com.ofirpaz.digestdesk

import android.util.Xml
import com.ofirpaz.digestdesk.core.data.SavedPaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

private class HttpResult(val status: Int, val body: String)

private suspend fun http(method: String, url: String, headers: Map<String, String>, body: String? = null): HttpResult = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.useCaches = false
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val status = c.responseCode
        val stream = if (status in 200..299) c.inputStream else c.errorStream
        HttpResult(status, stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty())
    } finally {
        c.disconnect()
    }
}

/**
 * Adds saved papers to Zotero (zotero.org Web API) in an "ML Paper Digest" collection. arXiv papers get
 * full metadata (all authors, abstract, date) from the arXiv API first, since the digest keeps last names only.
 */
class Zotero(private val userId: String, private val apiKey: String) {
    class Failure(message: String) : Exception(message)

    private val base = "https://api.zotero.org/users/${URLEncoder.encode(userId, "UTF-8")}"
    private val headers get() = mapOf("Zotero-API-Key" to apiKey, "Zotero-API-Version" to "3")

    suspend fun check() {
        if (!userId.all { it.isDigit() } || userId.isEmpty()) throw Failure("The user ID is the number shown on zotero.org/settings/keys")
        val r = try { http("GET", "https://api.zotero.org/keys/current", headers) } catch (_: IOException) { throw Failure("No connection") }
        if (r.status == 403 || r.status == 404) throw Failure("Zotero didn't accept that key")
        if (r.status !in 200..299) throw Failure("Zotero answered ${r.status}")
        val o = Json.parseToJsonElement(r.body).jsonObject
        if (o["userID"]?.jsonPrimitive?.content != userId) throw Failure("That key belongs to a different user ID")
        val write = ((o["access"] as? JsonObject)?.get("user") as? JsonObject)?.get("write")?.jsonPrimitive?.content
        if (write != "true") throw Failure("The key needs write access. Edit it on zotero.org and tick \"Allow write access\".")
    }

    /** Returns pid to Zotero item key for every paper added. */
    suspend fun add(papers: List<SavedPaper>): Map<String, String> {
        try {
            val collection = collectionKey()
            val arxiv = arxivMetadata(papers.mapNotNull { it.paper.arxiv.ifBlank { null } })
            val out = mutableMapOf<String, String>()
            papers.chunked(50).forEach { chunk ->
                val items = buildJsonArray { chunk.forEach { add(item(it, arxiv[it.paper.arxiv], collection)) } }
                val r = http("POST", "$base/items", headers + ("Zotero-Write-Token" to token()), items.toString())
                if (r.status !in 200..299) throw Failure("Zotero answered ${r.status}")
                val ok = Json.parseToJsonElement(r.body).jsonObject["successful"] as? JsonObject
                ok?.forEach { (i, v) -> chunk.getOrNull(i.toInt())?.let { p -> out[p.pid] = v.jsonObject["key"]!!.jsonPrimitive.content } }
            }
            if (out.isEmpty()) throw Failure("Zotero didn't add anything")
            return out
        } catch (_: IOException) {
            throw Failure("No connection. Try again when online.")
        }
    }

    private suspend fun collectionKey(): String {
        val r = http("GET", "$base/collections?limit=100", headers)
        if (r.status == 403) throw Failure("Zotero didn't accept the key. Check it in Settings.")
        (Json.parseToJsonElement(r.body) as? JsonArray)?.forEach { c ->
            val d = c.jsonObject["data"]?.jsonObject
            if (d?.get("name")?.jsonPrimitive?.content == COLLECTION) return d["key"]!!.jsonPrimitive.content
        }
        val made = http("POST", "$base/collections", headers + ("Zotero-Write-Token" to token()), "[{\"name\":\"$COLLECTION\"}]")
        return (Json.parseToJsonElement(made.body).jsonObject["successful"] as? JsonObject)?.get("0")?.jsonObject?.get("key")?.jsonPrimitive?.content
            ?: throw Failure("Couldn't create the \"$COLLECTION\" collection")
    }

    private fun item(p: SavedPaper, meta: ArxivMeta?, collection: String): JsonObject = buildJsonObject {
        val id = p.paper.arxiv
        val names = meta?.authors ?: p.paper.authors.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        put("itemType", if (id.isNotBlank()) "preprint" else "webpage")
        put("title", meta?.title ?: p.paper.title)
        put("creators", buildJsonArray {
            names.forEach { n ->
                val last = n.substringAfterLast(' ')
                val first = n.substringBeforeLast(' ', "")
                add(buildJsonObject { put("creatorType", "author"); put("firstName", first); put("lastName", last) })
            }
        })
        if (id.isNotBlank()) {
            put("abstractNote", meta?.summary.orEmpty())
            put("repository", "arXiv")
            put("archiveID", "arXiv:$id")
            put("DOI", "10.48550/arXiv.$id")
            put("date", meta?.published.orEmpty())
        }
        put("url", p.paper.url.ifBlank { if (id.isNotBlank()) "https://arxiv.org/abs/$id" else "" })
        put("extra", listOf(p.paper.venue, p.paper.field).filter { it.isNotBlank() }.joinToString("\n"))
        put("collections", JsonArray(listOf(JsonPrimitive(collection))))
        put("tags", JsonArray(listOf(buildJsonObject { put("tag", "ML Paper Digest") })))
    }

    private data class ArxivMeta(val title: String, val summary: String, val published: String, val authors: List<String>)

    private suspend fun arxivMetadata(ids: List<String>): Map<String, ArxivMeta> {
        if (ids.isEmpty()) return emptyMap()
        val r = try {
            http("GET", "https://export.arxiv.org/api/query?max_results=${ids.size}&id_list=" + URLEncoder.encode(ids.joinToString(","), "UTF-8"), emptyMap())
        } catch (_: IOException) {
            return emptyMap()
        }
        if (r.status !in 200..299) return emptyMap()
        return try { parseAtom(r.body, ids) } catch (_: Exception) { emptyMap() }
    }

    private fun parseAtom(xml: String, ids: List<String>): Map<String, ArxivMeta> {
        val out = mutableMapOf<String, ArxivMeta>()
        val p = Xml.newPullParser()
        p.setInput(xml.reader())
        var inEntry = false
        var tag = ""
        var id = ""; var title = ""; var summary = ""; var published = ""
        val authors = mutableListOf<String>()
        var inAuthor = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    tag = p.name
                    if (tag == "entry") { inEntry = true; id = ""; title = ""; summary = ""; published = ""; authors.clear() }
                    if (tag == "author") inAuthor = true
                }
                XmlPullParser.TEXT -> if (inEntry) {
                    val t = p.text
                    when {
                        tag == "id" -> id += t
                        tag == "title" -> title += t
                        tag == "summary" -> summary += t
                        tag == "published" -> published += t
                        tag == "name" && inAuthor -> authors += t.trim()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (p.name == "author") inAuthor = false
                    if (p.name == "entry") {
                        inEntry = false
                        val match = ids.firstOrNull { id.contains(it) }
                        if (match != null) out[match] = ArxivMeta(title.replace(Regex("\\s+"), " ").trim(), summary.replace(Regex("\\s+"), " ").trim(), published.take(10), authors.toList())
                    }
                    tag = ""
                }
            }
        }
        return out
    }

    private fun token(): String = (1..32).map { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")

    companion object {
        const val USER = "zotero.user"
        const val KEY = "zotero.key"
        const val COLLECTION = "ML Paper Digest"
    }
}

/** Starts the digest's scheduled task now, through its API trigger (Fire URL and token from claude.ai). */
class Fire(private val url: String, private val token: String) {
    class Failure(message: String) : Exception(message)

    suspend fun fire() {
        val body: JsonElement = buildJsonObject { put("text", "Get it now request from the Digest Desk app. Take the oldest pending \"now\" request in user/requests/.") }
        val r = try {
            http("POST", url, mapOf("Authorization" to "Bearer $token", "anthropic-version" to "2026-10-21"), body.toString())
        } catch (_: IOException) {
            throw Failure("offline")
        }
        when (r.status) {
            in 200..299 -> Unit
            401, 403 -> throw Failure("the trigger token was rejected")
            404 -> throw Failure("the trigger wasn't found")
            429 -> throw Failure("too many requests just now")
            else -> throw Failure("it answered ${r.status}")
        }
    }

    companion object {
        const val URL = "fire.url"
        const val TOKEN = "fire.token"
        fun isValidUrl(u: String): Boolean = u.startsWith("https://api.anthropic.com/") && u.endsWith("/fire") && u.none { it.isWhitespace() }
    }
}
