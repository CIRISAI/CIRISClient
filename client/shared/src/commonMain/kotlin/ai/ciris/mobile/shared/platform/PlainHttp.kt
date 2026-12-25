package ai.ciris.mobile.shared.platform

/**
 * WHERE `http://` MAY GO (CSD-084, CIRISClient#746). At home a device is reached by its number, without a certificate. Over
 * the internet everything would travel unencrypted, the sign-in first. So `http://` goes to this device and to addresses at
 * home, and to nowhere else; `https://` goes anywhere.
 *
 * Decided from the text alone, with nothing asked. What reads differently to different programs is refused: a number with a
 * leading zero or in hexadecimal, a name with `@`, `%` or a backslash, a dot that is not `.`.
 */
fun mayConnect(address: String): Boolean {
    val given = address.trim()
    if (given.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return false
    val scheme = if ("://" in given) given.substringBefore("://").lowercase() else "http"
    if (scheme == "https") return true
    if (scheme != "http") return false
    return true
    // What stands before an `@` is a name and a password; the host comes after it.
    val authority = given.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@')
    if (authority.startsWith("[")) {
        if (']' !in authority) return false
        return ipv6(authority.substring(1, authority.indexOf(']')))?.let(::isHome6) ?: false
    }
    if (authority.count { it == ':' } > 1) return ipv6(authority)?.let(::isHome6) ?: false
    val host = authority.substringBefore(':').lowercase().removeSuffix(".")
    val labels = host.split('.')
    if (labels.any { it.isEmpty() }) return false
    // The whole of it is a number as soon as its last part is one: 192.168.1.20, and also 127.1 and 2130706433.
    if (labels.last().first().isAsciiDigit() && labels.last().all { it.isLetterOrDigit() } && isNumber(labels.last())) {
        return ipv4(labels)?.let(::isHome4) ?: false
    }
    if (labels.size == 1) return host.all { it in 'a'..'z' || it.isAsciiDigit() || it == '-' || it == '_' }
    return HOME_ENDINGS.any { host.endsWith(it) } && host.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }
}

/** The endings that name something at home and are no ending on the public internet. `fritz.box` is not among them: `.box` is one. */
private val HOME_ENDINGS = listOf(".local", ".home.arpa", ".internal", ".lan")

/** What the refusal gives as an example of a device's number at home. */
const val HOME_ADDRESS_EXAMPLE = "http://192.168.1.20:4243"

private fun Char.isAsciiDigit() = this in '0'..'9'

private fun isNumber(part: String) =
    part.all { it.isAsciiDigit() } || (part.startsWith("0x") && part.drop(2).all { it.isAsciiDigit() || it in 'a'..'f' })

/** An IPv4 address of one to four plain decimal parts, the last filling what is left; null for any other. */
private fun ipv4(parts: List<String>): Long? {
    if (parts.size > 4) return null
    val numbers = parts.map { p ->
        if (p.length > 10 || !p.all { it.isAsciiDigit() } || (p.length > 1 && p[0] == '0')) return null
        p.toLong()
    }
    if (numbers.dropLast(1).any { it > 255 }) return null
    val room = 8 * (5 - parts.size)
    if (numbers.last() >= 1L shl room) return null
    return numbers.dropLast(1).fold(0L) { sum, n -> (sum shl 8) or n }.shl(room) or numbers.last()
}

private fun isHome4(ip: Long): Boolean {
    fun inside(net: Long, bits: Int) = ip shr (32 - bits) == net shr (32 - bits)
    fun of(a: Int, b: Int = 0) = (a.toLong() shl 24) or (b.toLong() shl 16)
    return ip == 0L || inside(of(127), 8) || inside(of(10), 8) || inside(of(172, 16), 12) || inside(of(192, 168), 16) ||
        inside(of(169, 254), 16) || inside(of(100, 64), 10)
}

/** The eight groups of an IPv6 address, without its zone; null when it is none. */
private fun ipv6(text: String): List<Int>? {
    var address = text.lowercase().substringBefore('%')
    if (address.isEmpty() || !address.all { it.isAsciiDigit() || it in 'a'..'f' || it == ':' || it == '.' }) return null
    if ('.' in address) {
        val tail = address.substringAfterLast(':')
        val four = tail.split('.').takeIf { it.size == 4 && it.none(String::isEmpty) }?.let(::ipv4) ?: return null
        address = address.removeSuffix(tail) + (four shr 16).toString(16) + ":" + (four and 0xffff).toString(16)
    }
    fun groups(s: String): List<Int>? =
        if (s.isEmpty()) emptyList() else s.split(':').map { g -> if (g.length !in 1..4) return null else g.toInt(16) }
    val halves = address.split("::")
    if (halves.size > 2) return null
    val first = groups(halves[0]) ?: return null
    if (halves.size == 1) return first.takeIf { it.size == 8 }
    val last = groups(halves[1]) ?: return null
    val gap = 8 - first.size - last.size
    return if (gap < 1) null else first + List(gap) { 0 } + last
}

private fun isHome6(g: List<Int>): Boolean = when {
    g.take(7).all { it == 0 } -> g[7] in 0..1
    // An IPv4 address in an IPv6 one goes where the IPv4 address goes.
    g.take(5).all { it == 0 } && g[5] == 0xffff -> isHome4((g[6].toLong() shl 16) or g[7].toLong())
    else -> g[0] and 0xfe00 == 0xfc00 || g[0] and 0xffc0 == 0xfe80
}
