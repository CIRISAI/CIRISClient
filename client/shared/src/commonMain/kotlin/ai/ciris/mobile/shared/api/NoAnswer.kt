package ai.ciris.mobile.shared.api

/**
 * A call that did NOT produce an answer about whether the act happened: no
 * response at all (timeout, dropped connection: [status] null), or a 5xx that
 * names no reason. Anything with a reason id is the node REFUSING, and stays a
 * refusal; a 4xx without one is still an answer (it was not done).
 *
 * Used by the three acts whose failure the Data screen used to draw as failed
 * while they may have happened: wipe the signing key, reset the account, delete
 * lens traces (CSD-039 item 8).
 */
fun noAnswerFor(status: Int?, reasonId: String?): Boolean =
    status == null || (status in 500..599 && reasonId == null)
