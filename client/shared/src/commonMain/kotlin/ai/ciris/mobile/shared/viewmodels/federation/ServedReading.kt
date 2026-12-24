package ai.ciris.mobile.shared.viewmodels.federation

import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.viewmodels.Reading

/**
 * For a route every device serves itself, as the network pages' reads are: a 404 there is a read that failed, in the
 * block and in the word its state tag carries, and never "it belongs to an AI assistant".
 */
internal fun <T> Reading<T>.servedEverywhere(): Reading<T> =
    if (this is Reading.NotAnswered) Reading.NotAnswered(failure.servedEverywhere()) else this
