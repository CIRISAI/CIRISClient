package ai.ciris.mobile.shared.localization

/** The browser's own list, in its order. */
actual fun deviceLanguages(): List<String> = browserLanguages().split(',').filter { it.isNotBlank() }

private fun browserLanguages(): String = js("(navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || '']).join(',')")
