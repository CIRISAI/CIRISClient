package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.auth.OwnerLinkRefusal
import ai.ciris.mobile.shared.auth.SignInWay
import ai.ciris.mobile.shared.auth.SignInWays
import ai.ciris.mobile.shared.auth.WaysOffer
import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.Field
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.setup.providerName
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.ui.theme.LocalGround
import ai.ciris.mobile.shared.viewmodels.WaysAsk
import ai.ciris.mobile.shared.viewmodels.WaysList
import ai.ciris.mobile.shared.viewmodels.WaysToSignInViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Tags of the ways to sign in (CSD-154). */
object WaysTags {
    const val CARD = "card_signin_ways"
    /** Its text is the state's name. */
    const val STATE = "state_signin_ways_list"
    const val SAID = "txt_signin_ways_said"
    const val SAID_CLOSE = "btn_signin_ways_said_close"
    /** The other sign-ins stayed: the way to end them, beside the line that says so. */
    const val SAID_OUT_ELSE = "btn_signin_ways_said_out_else"
    const val WAITING = "txt_signin_ways_waiting"
    const val STOP = "btn_signin_ways_stop"
    const val PASSWORD_ROW = "row_signin_ways_password"
    const val PASSWORD_OPEN = "btn_signin_ways_password"
    const val LAST = "txt_signin_ways_last"
    const val OUT_ELSE = "btn_signin_ways_out_else"
    const val OUT_ELSE_SAYS = "txt_signin_ways_out_else_says"
    const val OUT_ALL = "btn_signin_ways_out_all"
    const val OUT_ALL_SAYS = "txt_signin_ways_out_all_says"
    const val REFRESH = "btn_signin_ways_refresh"
    const val NEW = "sheet_signin_ways_new"
    const val NEW_SAYS = "txt_signin_ways_new"
    const val NEW_MINE = "btn_signin_ways_new_mine"
    const val NEW_NOT_MINE = "btn_signin_ways_new_not_mine"
    const val ASK = "sheet_signin_ways_ask"
    const val ASK_SAYS = "txt_signin_ways_ask"
    const val ASK_YES = "btn_signin_ways_ask_yes"
    const val ASK_NO = "btn_signin_ways_ask_no"
    const val USERNAME = "input_signin_ways_username"
    const val PASSWORD = "input_signin_ways_password"
    fun row(id: String) = "row_signin_way.$id"
    fun remove(id: String) = "btn_signin_way_remove.$id"
    fun add(provider: String) = "btn_signin_ways_add_$provider"
}

/** The way in words a person knows: the provider, and the account where the device names one. */
@Composable
private fun SignInWay.inWords(): String = listOfNotNull(providerName(provider), account?.takeIf { it.isNotBlank() }).joinToString(" · ")

private fun SignInWay.since() = linkedAt?.let { runCatching { kotlinx.datetime.Instant.parse(it.trim()) }.getOrNull() }?.let { formatDate(it) }

/**
 * The ways to sign in on this device, on Me, Privacy (CSD-154). Nothing at all where the device has no such list, the person isn't
 * its owner, or the app isn't on the device itself. [phoneAdd]: a phone's own sign-in, for its own provider.
 */
@Composable
fun WaysToSignInCard(vm: WaysToSignInViewModel, openBrowser: (String) -> Boolean, phoneAdd: Pair<String, () -> Unit>? = null) {
    LaunchedEffect(vm) { vm.open() }
    val list by vm.list.collectAsState()
    if (list == WaysList.NotOffered) return
    val offer by vm.offer.collectAsState()
    val working by vm.working.collectAsState()
    val said by vm.said.collectAsState()
    val adding by vm.adding.collectAsState()
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    CardShell(tag = WaysTags.CARD) {
        Column(Modifier.fillMaxWidth().testable(WaysTags.STATE, waysWord(list)), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(localizedString("mobile.signin_ways_title"), style = type.title, color = t.ink)
            when (val l = list) {
                WaysList.NotOffered, WaysList.NoList -> Unit
                WaysList.Loading -> StateBlock(ListState.Loading, tag = "state_signin_ways_list__loading", inline = true)
                WaysList.Unread -> StateBlock(ListState.Error(localizedString("mobile.signin_ways_unread")), tag = "state_signin_ways_list__error", inline = true)
                is WaysList.Loaded -> {
                    Text(localizedString("mobile.signin_ways_lead"), style = type.body, color = t.dim)
                    Ways(l.ways, offer, working, vm)
                    adding?.let { a ->
                        val waits = if (a.url == null) localizedString("auth.browser_signin.waiting", "provider", providerName(a.provider)) else localizedString("auth.browser_signin.no_browser", "url", a.url)
                        Text(waits, style = type.body, color = t.ink, modifier = Modifier.testable(WaysTags.WAITING, waits))
                        CirisTextButton(localizedString("mobile.confirm_cancel"), tag = WaysTags.STOP, onClick = vm::cancelAdd)
                    }
                    // A phone has one of its own; elsewhere one for each the browser can do here.
                    val add = if (phoneAdd != null) listOf(phoneAdd.first) else offer.add
                    if (add.isNotEmpty() && adding == null) {
                        Text(localizedString("mobile.signin_ways_add"), style = type.title, color = t.ink)
                        for (p in add) AddWay(p, !working) { if (phoneAdd != null) phoneAdd.second() else vm.add(p, openBrowser) }
                    }
                }
            }
            if (list != WaysList.NoList) CirisTextButton(localizedString("mobile.common_refresh"), tag = WaysTags.REFRESH, enabled = list != WaysList.Loading && !working, onClick = vm::open)
            said?.let { s ->
                val words = if (s.wrong && s.keys.isEmpty()) waysReason(s.reasonId) else s.keys.map { localizedString(it) }.joinToString(" ")
                Text(words, style = type.body, color = if (s.wrong) t.danger else t.ink, modifier = Modifier.testable(WaysTags.SAID, words))
                if (s.othersKept && offer.endOthers) CirisTextButton(localizedString("mobile.signin_ways_out_else"), tag = WaysTags.SAID_OUT_ELSE, enabled = !working, onClick = vm::endOthers)
                CirisTextButton(localizedString("mobile.common_close"), tag = WaysTags.SAID_CLOSE, onClick = vm::closeSaid)
            }
            // Each by its own word of the device's.
            if (list is WaysList.Loaded && offer.endOthers) {
                EndOthers("mobile.signin_ways_out_else", "mobile.signin_ways_out_else_says", WaysTags.OUT_ELSE, WaysTags.OUT_ELSE_SAYS, !working, danger = false, vm::endOthers)
            }
            if ((list is WaysList.Loaded || list == WaysList.NoList) && offer.endEverybody) {
                EndOthers("mobile.signin_ways_out_all", "mobile.signin_ways_out_all_says", WaysTags.OUT_ALL, WaysTags.OUT_ALL_SAYS, !working, danger = true, vm::askEverybody)
            }
        }
    }
}

@Composable
private fun Ways(ways: SignInWays, offer: WaysOffer, working: Boolean, vm: WaysToSignInViewModel) {
    val t = CirisTheme.tokens
    // With no password, the last sign-in is the only way back in.
    val only = ways.links.size == 1 && !ways.password
    for (w in ways.links) ItemRow(
        glyph = GlyphName.KEY,
        title = providerName(w.provider),
        meta = w.account?.takeIf { it.isNotBlank() }, metaMono = false,
        secondary = w.since()?.let { localizedString("mobile.signin_ways_added", "date", it) },
        tag = WaysTags.row(w.id),
        controls = { CirisTextButton(localizedString("mobile.signin_ways_remove"), tag = WaysTags.remove(w.id), enabled = !only && !working, onClick = { vm.askRemove(w) }) },
        onClick = null,
    )
    if (only) {
        val why = localizedString("mobile.signin_ways_last")
        Text(why, style = CirisTheme.type.body, color = t.dim, modifier = Modifier.testable(WaysTags.LAST, why))
    }
    ItemRow(
        glyph = GlyphName.LOCK,
        title = localizedString("mobile.signin_ways_password"),
        secondary = localizedString(if (ways.password) "mobile.signin_ways_password_set" else "mobile.signin_ways_password_none"),
        tag = WaysTags.PASSWORD_ROW,
        controls = if (!offer.password) null else ({
            CirisTextButton(localizedString(if (ways.password) "mobile.signin_ways_password_change" else "mobile.signin_ways_password_choose"), tag = WaysTags.PASSWORD_OPEN, enabled = !working, onClick = vm::askPassword)
        }),
        onClick = null,
    )
}

@Composable
private fun AddWay(provider: String, enabled: Boolean, onAdd: () -> Unit) {
    if (provider == "apple" && ai.ciris.mobile.shared.platform.isMacDesktop()) AppleButton(
        WaysTags.add(provider), white = LocalGround.current == Ground.INSTRUMENT, corner = CirisShape.inputRadius, modifier = Modifier.fillMaxWidth(), onClick = { if (enabled) onAdd() },
    )
    else CirisButton(
        label = localizedString(if (provider == "apple") "mobile.login_signin_apple" else "mobile.login_signin_google"),
        tag = WaysTags.add(provider), enabled = enabled, onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    )
}

@Composable
private fun EndOthers(label: String, says: String, tag: String, saysTag: String, enabled: Boolean, danger: Boolean, act: () -> Unit) {
    val words = localizedString(says)
    CirisTextButton(localizedString(label), tag = tag, enabled = enabled, danger = danger, onClick = act)
    Text(words, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable(saysTag, words))
}

/**
 * What is asked before something ends, and the way to sign in that wasn't there before: over whichever page the person is on, because
 * it is told when the app opens (CSD-154).
 */
@Composable
fun WaysToSignInHost(vm: WaysToSignInViewModel) {
    val ask by vm.ask.collectAsState()
    val news by vm.news.collectAsState()
    val a = ask
    val n = news
    if (a != null) Asked(a, vm)
    else if (n != null) {
        val date = n.since()
        val says = if (date != null) localizedString("mobile.signin_ways_new", mapOf("date" to date, "way" to n.inWords())) else localizedString("mobile.signin_ways_new_undated", "way", n.inWords())
        AlertDialog(
            // Without an answer it is told again: a press beside it is none.
            onDismissRequest = {},
            modifier = Modifier.testable(WaysTags.NEW),
            title = { Text(localizedString("mobile.signin_ways_title")) },
            text = { Text(says, modifier = Modifier.testable(WaysTags.NEW_SAYS, says)) },
            confirmButton = { CirisTextButton(localizedString("mobile.signin_ways_new_mine"), tag = WaysTags.NEW_MINE, onClick = vm::thatWasMe) },
            dismissButton = { CirisTextButton(localizedString("mobile.signin_ways_new_not_mine"), tag = WaysTags.NEW_NOT_MINE, danger = true, onClick = vm::thatWasntMe) },
        )
    }
}

@Composable
private fun Asked(ask: WaysAsk, vm: WaysToSignInViewModel) {
    var username by remember(ask) { mutableStateOf("") }
    var password by remember(ask) { mutableStateOf("") }
    val title: String
    val says: String
    val yes: String
    when (ask) {
        is WaysAsk.Remove -> {
            val way = ask.way.inWords()
            title = localizedString("mobile.signin_ways_remove_title", "way", way)
            says = if (ask.unknown) localizedString("mobile.signin_ways_new_not_mine_what", "way", way)
            else localizedString("mobile.signin_ways_remove_what", "way", way) + " " + localizedString("mobile.signin_ways_remove_ends")
            yes = localizedString("mobile.signin_ways_remove")
        }
        WaysAsk.Everybody -> {
            title = localizedString("mobile.signin_ways_out_all_title")
            says = localizedString("mobile.signin_ways_out_all_says")
            yes = localizedString("mobile.signin_ways_out_all")
        }
        is WaysAsk.Password -> {
            title = localizedString(if (ask.change) "mobile.signin_ways_password_change" else "mobile.signin_ways_password_choose")
            says = localizedString("mobile.signin_ways_remove_ends")
            yes = title
        }
    }
    val asksPassword = ask is WaysAsk.Password
    // The first password needs a name to sign in with; a new one keeps the name there is.
    val asksName = ask is WaysAsk.Password && !ask.change
    AlertDialog(
        onDismissRequest = vm::dismissAsk,
        modifier = Modifier.testable(WaysTags.ASK),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(says, modifier = Modifier.testable(WaysTags.ASK_SAYS, says))
                if (asksName) Field(WaysTags.USERNAME, localizedString("mobile.setup_you_username"), username, { username = it }, hint = localizedString("mobile.setup_you_username_hint"))
                if (asksPassword) Field(WaysTags.PASSWORD, localizedString("mobile.setup_you_password"), password, { password = it }, hint = localizedString("mobile.setup_you_password_hint"), password = true)
            }
        },
        confirmButton = {
            val may = !asksPassword || password.length >= 8 && (!asksName || username.isNotBlank())
            CirisTextButton(yes, tag = WaysTags.ASK_YES, enabled = may, danger = !asksPassword, onClick = { if (asksPassword) vm.setPassword(password, username.takeIf { asksName }) else vm.confirm() })
        },
        dismissButton = { CirisTextButton(localizedString("mobile.confirm_cancel"), tag = WaysTags.ASK_NO, onClick = vm::dismissAsk) },
    )
}

/** The device's reason in words: the link's own sentence, else the shared one, else that it was refused. */
@Composable
private fun waysReason(id: String?): String = when (id) {
    "auth.oauth.link_last_way_in" -> localizedString("mobile.signin_ways_last")
    // The link's sentences speak of a sign-in that wasn't linked: not what a password is about.
    else -> if (id?.startsWith("auth.owner_password.") == true) refusalSentence(id, null) else OwnerLinkRefusal.key(id)?.let { k -> localizedString(k).takeIf { it != k } } ?: refusalSentence(id, null)
}

private fun waysWord(list: WaysList): String = when (list) {
    WaysList.NotOffered -> "not_offered"
    WaysList.Loading -> "loading"
    WaysList.Unread -> "error"
    WaysList.NoList -> "no_list"
    is WaysList.Loaded -> "populated"
}
