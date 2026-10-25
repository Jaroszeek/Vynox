package pl.vynox.app.data.account

import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

internal const val YOUTUBE_ORIGIN = "https://www.youtube.com"

/**
 * Sesja konta YouTube: ciasteczka youtube.com z logowania w WebView i to, co strona YouTube podaje
 * o zalogowanym kanale ([userSessionId], kanał marki w [delegatedSessionId]). Trzymana tylko
 * w zaszyfrowanym pliku ([SessionStore]) i w pamięci.
 */
@Serializable
data class AccountSession(
    val cookies: Map<String, String>,
    val visitorData: String? = null,
    val userSessionId: String? = null,
    val delegatedSessionId: String? = null,
    val sessionIndex: Int = 0,
    val name: String? = null,
    val handle: String? = null,
    val avatarUrl: String? = null,
) {
    // Bez nich YouTube traktuje zapytania jak anonimowe
    val isComplete: Boolean get() = sapisid(cookies) != null && "LOGIN_INFO" in cookies

    /** Rozpoznaje konto i kanał (także kanał marki) między logowaniami. */
    val accountId: String get() = listOfNotNull(userSessionId, delegatedSessionId, handle).joinToString("/")

    /** Nagłówki zapytań InnerTube jako zalogowany, jak w przeglądarce (i w yt-dlp). */
    fun headers(nowSeconds: Long): Map<String, String> = buildMap {
        put("Cookie", cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" })
        sidAuthorization(cookies, YOUTUBE_ORIGIN, userSessionId, nowSeconds)?.let { put("Authorization", it) }
        put("Origin", YOUTUBE_ORIGIN)
        put("X-Origin", YOUTUBE_ORIGIN)
        put("X-Goog-AuthUser", sessionIndex.toString())
        delegatedSessionId?.let { put("X-Goog-PageId", it) }
        visitorData?.let { put("X-Goog-Visitor-Id", it) }
        put("X-Youtube-Bootstrap-Logged-In", "true")
    }
}

/** Ciasteczko `Cookie` albo `CookieManager.getCookie` („a=b; c=d”) jako mapa. */
internal fun parseCookies(header: String?): Map<String, String> = header.orEmpty()
    .split(';')
    .mapNotNull { part -> part.trim().split('=', limit = 2).takeIf { it.size == 2 && it[0].isNotEmpty() } }
    .associate { (name, value) -> name to value }

private fun sapisid(cookies: Map<String, String>) = cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"]

/**
 * `Authorization` z ciasteczek SAPISID: po jednym schemacie na ciasteczko, każdy to SHA-1
 * z „[userSessionId] czas sid origin” i dopisek `_u`, gdy jest identyfikator sesji.
 */
internal fun sidAuthorization(cookies: Map<String, String>, origin: String, userSessionId: String?, nowSeconds: Long): String? {
    val schemes = listOfNotNull(
        sapisid(cookies)?.let { "SAPISIDHASH" to it },
        cookies["__Secure-1PAPISID"]?.let { "SAPISID1PHASH" to it },
        cookies["__Secure-3PAPISID"]?.let { "SAPISID3PHASH" to it },
    )
    if (schemes.isEmpty()) return null
    return schemes.joinToString(" ") { (scheme, sid) ->
        val hash = sha1(listOfNotNull(userSessionId, nowSeconds.toString(), sid, origin).joinToString(" "))
        "$scheme ${nowSeconds}_$hash" + if (userSessionId != null) "_u" else ""
    }
}

private fun sha1(text: String): String =
    MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/** To, co strona youtube.com podaje w `ytcfg` o zalogowanym kanale. */
internal data class PageConfig(
    val loggedIn: Boolean,
    val visitorData: String?,
    val userSessionId: String?,
    val delegatedSessionId: String?,
    val sessionIndex: Int,
)

/**
 * `ytcfg` ze strony youtube.com. `DATASYNC_ID` ma postać „kanał marki||użytkownik” albo
 * „użytkownik||”, a jawne `USER_SESSION_ID` i `DELEGATED_SESSION_ID` mają pierwszeństwo.
 */
internal fun parsePageConfig(html: String): PageConfig {
    fun string(key: String) = Regex(""""$key"\s*:\s*"([^"]*)"""").find(html)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }
    val dataSync = string("DATASYNC_ID")?.split("||")
    val (delegated, user) = when {
        dataSync == null -> null to null
        dataSync.size >= 2 && dataSync[1].isNotEmpty() -> dataSync[0] to dataSync[1]
        else -> null to dataSync[0]
    }
    return PageConfig(
        loggedIn = Regex(""""LOGGED_IN"\s*:\s*true""").containsMatchIn(html),
        visitorData = string("VISITOR_DATA"),
        userSessionId = string("USER_SESSION_ID") ?: user,
        delegatedSessionId = string("DELEGATED_SESSION_ID") ?: delegated?.takeIf { it.isNotEmpty() },
        sessionIndex = Regex(""""SESSION_INDEX"\s*:\s*"?(\d+)""").find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
    )
}

/**
 * Strona logowania Google, która po zalogowaniu przechodzi przez obsługę logowania YouTube
 * do wyboru kanału (także kanału marki), jak w Grayjay.
 */
internal fun loginUrl(language: String): String {
    val switcher = URLEncoder.encode("$YOUTUBE_ORIGIN/channel_switcher", Charsets.UTF_8)
    val signIn = "$YOUTUBE_ORIGIN/signin?action_handle_signin=true&app=desktop&hl=$language&next=$switcher"
    return "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&hl=$language&continue=" + URLEncoder.encode(signIn, Charsets.UTF_8)
}

/** Strona YouTube po wyborze kanału: logowanie się skończyło (o ile są już ciasteczka sesji). */
internal fun isAfterLogin(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host.orEmpty()
    val path = uri.path.orEmpty()
    return (host == "youtube.com" || host.endsWith(".youtube.com")) && !path.startsWith("/channel_switcher") && !path.startsWith("/signin")
}
