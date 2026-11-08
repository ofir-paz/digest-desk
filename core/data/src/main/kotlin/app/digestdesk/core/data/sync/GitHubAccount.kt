package app.digestdesk.core.data.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * What one GitHub key can reach. The app asks for a fine-grained key limited to the person's digest repository,
 * so this lists the private repositories the key was given (normally exactly one).
 */
public class GitHubAccount(private val token: String, private val base: String = "https://api.github.com") {
    private val api = GitHubApi(RepoRef("_", "_"), token, base)

    /** The private repositories this key can see, the one named [preferred] first. Public ones are left out. */
    public suspend fun privateRepos(preferred: String): List<RepoRef> =
        api.callJsonArray("GET", "/user/repos?per_page=100&sort=updated")
            .mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                if (o["private"]?.jsonPrimitive?.content != "true") return@mapNotNull null
                RepoRef.parse(o.str("full_name") ?: return@mapNotNull null)
            }
            .sortedByDescending { it.name.equals(preferred, ignoreCase = true) }
}

private fun JsonObject.str(k: String): String? = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
