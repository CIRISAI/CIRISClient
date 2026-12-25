package ai.ciris.mobile.shared.platform

import io.ktor.http.decodeURLQueryComponent

/** The device a page in a browser belongs to, and whether its address named another that was not taken. */
data class PageDevice(val address: String, val leftAlone: Boolean = false)

/**
 * WHOSE PAGE THIS IS (CSD-084 section 2.0). In a browser the first device is the one that served the page. `?api=<address>`
 * names another, for whoever builds and tests the app, and counts only on a page that this computer itself served. On any
 * other it is left alone: whoever opens a page signs in to the device in front of them, and a link doesn't decide which.
 * What it names has to be an address the app may connect to at all ([mayConnect]).
 *
 * [host] as the browser has it (`location.host`: `device.example:4243`, `[::1]:8080`), [search] with its question mark.
 */
fun pageDevice(protocol: String, host: String, search: String): PageDevice {
    val own = "$protocol//$host"
    val named = search.removePrefix("?").split('&').firstOrNull { it.substringBefore('=') == "api" }
        ?.substringAfter('=', "")?.let { runCatching { it.decodeURLQueryComponent(plusIsSpace = true) }.getOrDefault(it) }?.trim().orEmpty()
    if (named.isEmpty()) return PageDevice(own)
    val written = named.startsWith("http://") || named.startsWith("https://")
    return if (servedHere(host) && written && mayConnect(named)) PageDevice(named.trimEnd('/')) else PageDevice(own, leftAlone = true)
}

/**
 * Whether Home Assistant opened the page and signs the person in, so that the app asks nobody to. The way it was opened says
 * it: Home Assistant serves an add-on under its ingress path and nowhere else, and passes on who it is. A page it only shows
 * in a frame, or links to, is not signed in by it, so where somebody came from says nothing. `?ha=1`, `?addon=1` and
 * `?ingress=1` say it for whoever builds and tests the app, on a page this computer itself served.
 */
fun openedByHomeAssistant(host: String, path: String, search: String): Boolean =
    path.startsWith("/api/hassio_ingress/") || path.startsWith("/hassio/ingress/") ||
        servedHere(host) && search.removePrefix("?").split('&').any { it in setOf("ha=1", "addon=1", "ingress=1") }

/** This computer, by the three names a browser has for it; `localhost.example` and `127.0.0.1.example` are somebody else. */
private fun servedHere(host: String): Boolean {
    val name = if (host.startsWith("[")) host.substringBefore(']') + "]" else host.substringBefore(':')
    return name.lowercase() in setOf("localhost", "127.0.0.1", "[::1]")
}
