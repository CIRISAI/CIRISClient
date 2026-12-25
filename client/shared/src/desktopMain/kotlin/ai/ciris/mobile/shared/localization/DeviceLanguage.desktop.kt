package ai.ciris.mobile.shared.localization

import java.util.Locale

/** What the system's menus are in, which can differ from its formats. */
actual fun deviceLanguages(): List<String> = listOf(Locale.getDefault(Locale.Category.DISPLAY).toLanguageTag())
