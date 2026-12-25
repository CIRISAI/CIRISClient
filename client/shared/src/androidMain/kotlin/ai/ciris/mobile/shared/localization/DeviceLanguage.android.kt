package ai.ciris.mobile.shared.localization

import android.os.LocaleList

/** The phone's own list, in its order; with a language set for this app alone (Android 13), that one is first. */
actual fun deviceLanguages(): List<String> = LocaleList.getDefault().let { list -> List(list.size()) { list[it].toLanguageTag() } }
