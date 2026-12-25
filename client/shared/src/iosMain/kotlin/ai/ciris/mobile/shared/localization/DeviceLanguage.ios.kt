package ai.ciris.mobile.shared.localization

import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

/** The iPhone's own list, in its order; a language set for this app alone is first. */
actual fun deviceLanguages(): List<String> = NSLocale.preferredLanguages.mapNotNull { it as? String }
