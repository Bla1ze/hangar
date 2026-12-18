package dev.bla1ze.hangar

import androidx.core.net.toUri
import java.security.MessageDigest

/** Website shortcuts: tiles that open a page in the Quest Browser. */
object WebLinks {
    /** Ids start with this. It can never clash with a package name, which can't contain ':'. */
    const val PREFIX = "web:"

    /** One-tap suggestions in the Add website dialog. */
    val SUGGESTIONS = listOf(
        "YouTube" to "https://www.youtube.com/",
        "Xbox Cloud Gaming" to "https://www.xbox.com/play",
        "GeForce NOW" to "https://play.geforcenow.com/",
    )

    /**
     * A clean http(s) address, or null. Adds https:// when there's no scheme, and turns away
     * anything else (javascript:, intent:, file:), which a tile has no business opening.
     */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val withScheme = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(text) &&
            !Regex("^[^/:]+:\\d").containsMatchIn(text)) text else "https://$text"
        val uri = withScheme.toUri()
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host ?: return null
        if (!host.contains('.') && host != "localhost") return null
        return withScheme
    }

    fun idFor(url: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return PREFIX + hash.take(6).joinToString("") { "%02x".format(it) }
    }

    fun hostOf(url: String): String = url.toUri().host?.removePrefix("www.") ?: url

    /** A name to offer when you don't type one: "youtube.com" becomes "Youtube". */
    fun defaultName(url: String): String =
        hostOf(url).substringBeforeLast('.').substringAfterLast('.').replaceFirstChar { it.uppercase() }

    fun isWeb(key: String) = key.startsWith(PREFIX)

    fun toApp(link: WebLink) = LaunchableApp(
        packageName = link.id,
        label = link.name,
        kind = AppKind.WEB,
        installer = null,
        isSystem = false,
        installedAt = link.addedAt,
        url = link.url,
    )
}
