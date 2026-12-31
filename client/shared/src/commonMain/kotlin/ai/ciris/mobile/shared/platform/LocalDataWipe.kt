package ai.ciris.mobile.shared.platform

/**
 * Erase this device's local CIRIS state, so the next boot is a genuine first run.
 *
 * Exists because the login screen's "Reset device" promised exactly this and did
 * not do it. The dialog said "This will erase all local data and return to the
 * setup wizard. This cannot be undone."; the handler behind it called
 * `logout()`. The node kept its `.env` and database, so `getSetupStatus` still
 * reported `configExists=true, firstRun=false`, the app returned to Login rather
 * than the wizard, and the next Google sign-in failed 403
 * `auth.oauth.no_local_identity` — signed in fine, but the node had no identity
 * linked to that account. A user reading "data wiped" had no way to tell.
 *
 * Why client-side rather than the real endpoint: the actual reset is
 * `POST /v1/system/data/reset-account`, and it takes `AuthAdminDep`. On the
 * login screen there is no token — that is *why* you are on the login screen —
 * so the authenticated path is unreachable exactly where it is needed. This
 * deletes the app's own files instead, which needs no credential.
 *
 * The security trade is deliberate and narrow: someone holding an unlocked
 * device can wipe local state without signing in. They can already uninstall the
 * app, which destroys the same data, so this grants no capability physical
 * access did not already carry. It does NOT reach anything off-device: no
 * federation row, no peer's copy, no canonical record.
 *
 * Returns true when the state directory is gone afterwards. Callers should
 * restart the process regardless — a half-wiped home that keeps running is worse
 * than either outcome.
 */
/**
 * @param declaredNodeHome the home the RUNNING node reports, when the caller
 *   could ask it. The desktop resolver otherwise reconstructs the backend's
 *   `get_ciris_home()` from this process's environment — which is a guess, and
 *   wrong exactly when it matters: a client connected over `CIRIS_API_URL`, or a
 *   launcher that started the node with a different home, would have the app
 *   erase an unrelated local installation and leave the live node untouched.
 *   `PythonRuntime.desktop` already treats the node's declared path as
 *   authoritative for the claim PIN, for the same reason (Codex, PR #9).
 *   Null when there is nobody to ask; the resolver then falls back to the guess.
 */
expect fun wipeLocalData(declaredNodeHome: String? = null): Boolean

/**
 * The halt's two records, at the root of the CIRIS home (CIRISServer v0.7.6 `src/accord_halt.rs`: `HALT_LATCH_FILE` and
 * `RELEASE_JOURNAL_FILE`; it writes no other). An erase from the sign-in screen keeps them, as the node's own does: it
 * must not be a way out of a halt for someone who has not signed in. The owner's ruling, 2026-12-22 (CSD-039 section 1.1).
 */
internal val HALT_RECORDS = setOf("HUMANITY_ACCORD_HALT", "HUMANITY_ACCORD_RELEASES.jsonl")

/** What [eraseHome] needs of a platform. No call follows a link. */
internal interface HomeEntries {
    /** The names in the home, links that lead nowhere included. Null when it cannot be listed. */
    fun names(): List<String>?
    fun homeExists(): Boolean
    /** Is [name] itself an ordinary file? False only for a link or a folder; null when the platform cannot say. */
    fun isPlainFile(name: String): Boolean?
    /** Delete [name] and what is in it, never what a link leads to. What stays is seen by [names]. */
    fun delete(name: String)
    fun deleteEmptyHome()
}

/**
 * Erase a phone's CIRIS home around the [HALT_RECORDS], which are never touched, so a crash halfway cannot lose them.
 * A folder or a link with one of their names is not a record and goes; one that cannot be read is kept as a record,
 * because losing a halt cannot be undone. A home with no record is removed whole.
 * True when nothing else is left.
 */
internal fun eraseHome(home: HomeEntries): Boolean {
    if (!home.homeExists()) return true
    fun others(): List<String>? = home.names()?.filterNot { it in HALT_RECORDS && home.isPlainFile(it) != false }
    others()?.forEach { runCatching { home.delete(it) } }
    if (home.names()?.isEmpty() == true) {
        home.deleteEmptyHome()
        return !home.homeExists()
    }
    return others()?.isEmpty() == true
}

/**
 * Ends the app after an erase, where the node runs in the app's own process and can't start a second time in it: an
 * iPhone. Its confirm said so before the press (`mobile.data_closes_iphone`). Elsewhere nothing: a computer's app starts
 * its node again, and Android's relaunches itself (`AppRestarter`).
 */
expect fun closeAfterErase()
