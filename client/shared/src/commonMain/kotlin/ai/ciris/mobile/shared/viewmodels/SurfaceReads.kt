package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.localization.LocalizationHelper

/** What a person is told when a surface could not be asked: that this device doesn't have it, or what went wrong. */
internal fun surfaceFailure(e: Exception, otherwise: String): String =
    if (e is RouteNotOnThisHost) LocalizationHelper.getString("mobile.chat_moderation_not_on_this_node") else e.message ?: otherwise
