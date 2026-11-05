package app.digestdesk.core.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** What GitHub shows the person while they approve the app: a short code to confirm on github.com/login/device. */
public data class DeviceCode(val userCode: String, val verificationUri: String, internal val deviceCode: String, internal val intervalSeconds: Int, internal val expiresInSeconds: Int)

/**
 * Signing in with GitHub without typing a password or making a token: the device flow. The app shows a code,
 * the person confirms it on GitHub, and the app receives a token. [clientId] is the app's public OAuth client ID.
 */
public class GitHubSignIn(private val clientId: String) {
    public suspend fun start(): DeviceCode {
        val o = post("https://github.com/login/device/code", "client_id=${enc(clientId)}&scope=repo")
        return DeviceCode(
            userCode = o.str("user_code") ?: throw SyncException("GitHub didn't answer as expected", SyncException.Kind.Server),
            verificationUri = o.str("verification_uri") ?: "https://github.com/login/device",
            deviceCode = o.str("device_code") ?: throw SyncException("GitHub didn't answer as expected", SyncException.Kind.Server),
            intervalSeconds = o.str("interval")?.toIntOrNull() ?: 5,
            expiresInSeconds = o.str("expires_in")?.toIntOrNull() ?: 900,
        )
    }

    /**
     * Waits until the person approves on GitHub. Returns the token, or throws if they declined or the code expired.
     *
     * The person is in the browser meanwhile, so the app is in the background: Android may freeze it and cut a
     * check off half way. A failed check is therefore not an error; the next one simply tries again. Sending to
     * [wake] (when the app comes back to the front) checks at once instead of waiting for the next interval.
     */
    public suspend fun awaitToken(code: DeviceCode, wake: ReceiveChannel<Unit>? = null): String {
        var interval = code.intervalSeconds.coerceAtLeast(5)
        val deadline = System.currentTimeMillis() + code.expiresInSeconds * 1_000L
        var lastPoll = System.currentTimeMillis()
        while (System.currentTimeMillis() < deadline) {
            if (wake == null) delay(interval * 1_000L)
            else withTimeoutOrNull(interval * 1_000L) { wake.receive() }
            // GitHub asks for a gap of at least [interval] between checks; an early wake waits out the rest.
            val gap = interval * 1_000L - (System.currentTimeMillis() - lastPoll)
            if (gap > 0) delay(gap)
            lastPoll = System.currentTimeMillis()
            val o = try {
                post(
                    "https://github.com/login/oauth/access_token",
                    "client_id=${enc(clientId)}&device_code=${enc(code.deviceCode)}&grant_type=urn:ietf:params:oauth:grant-type:device_code",
                )
            } catch (e: SyncException) {
                if (e.kind == SyncException.Kind.Network) continue else throw e
            }
            o.str("access_token")?.let { return it }
            when (o.str("error")) {
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                "access_denied" -> throw SyncException("Sign-in was cancelled on GitHub.", SyncException.Kind.Auth)
                "expired_token" -> break
                else -> throw SyncException("GitHub sign-in failed (${o.str("error") ?: "unknown"}).", SyncException.Kind.Auth)
            }
        }
        throw SyncException("The code expired. Start again.", SyncException.Kind.Auth)
    }

    private suspend fun post(url: String, form: String): JsonObject = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            Json.parseToJsonElement(text).jsonObject
        } catch (e: IOException) {
            throw SyncException("No connection", SyncException.Kind.Network)
        } catch (e: SyncException) {
            throw e
        } catch (e: Exception) {
            throw SyncException("GitHub didn't answer as expected", SyncException.Kind.Server)
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

/** The signed-in person's account: who they are, and making their private digest repo. */
public class GitHubAccount(private val token: String, private val base: String = "https://api.github.com") {
    private val api = GitHubApi(RepoRef("_", "_"), token, base)

    public suspend fun login(): String = api.callJson("GET", "/user").str("login") ?: throw SyncException("GitHub didn't say who you are", SyncException.Kind.Server)

    /**
     * Makes the private repo [name], or reuses it if this account already has one by that name (a second install,
     * or a setup that stopped half way). Returns where it is and whether it already held a digest.
     */
    public suspend fun ensureRepo(name: String): Pair<RepoRef, Boolean> {
        val owner = login()
        val ref = RepoRef(owner, name)
        try {
            api.callJson("POST", "/user/repos", buildJsonObject {
                put("name", name); put("private", true); put("auto_init", true)
                put("description", "My ML Paper Digest: editions written by my Claude scheduled task, read in the Digest Desk app. Private.")
                put("has_wiki", false); put("has_projects", false)
            })
            return ref to false
        } catch (e: SyncException) {
            if (e.kind != SyncException.Kind.Conflict) throw e
        }
        // Already there: make sure it's private before using it.
        val repo = api.callJson("GET", "/repos/${enc(owner)}/${enc(name)}")
        if (repo["private"]?.jsonPrimitive?.content != "true") {
            throw SyncException("You have a public repo called $name. Rename or delete it on GitHub, then try again, so your digest stays private.", SyncException.Kind.Auth)
        }
        val hasDigest = try { api.callJson("GET", "/repos/${enc(owner)}/${enc(name)}/contents/DIGEST.md"); true } catch (_: SyncException) { false }
        return ref to hasDigest
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

private fun JsonObject.str(k: String): String? = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
