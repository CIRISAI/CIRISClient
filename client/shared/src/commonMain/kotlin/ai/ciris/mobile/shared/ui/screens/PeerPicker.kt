package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.theme.tone
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable

/**
 * Picker mode of the People screen: the node's KNOWN peers (`GET /v1/federation/peers`,
 * read by the view model at the local node URL), each with a Choose chip, for
 * Delegations choosing a target. It is its own file so that the contacts card
 * (CSD-005) does not draw it; CSD-055 claims it. Rows are furniture, not claims,
 * so they carry no receipt.
 */
internal fun LazyListScope.peerPickerItems(peers: List<LocalPeerState>, onPick: (LocalPeerState) -> Unit) {
    items(peers, key = { it.keyId }) { peer ->
        PeerRow(peer = peer, onPick = { onPick(peer) })
    }
}

@Composable
internal fun PeerRow(peer: LocalPeerState, onPick: () -> Unit) {
    val t = CirisTheme.tokens
    val (glyph, tone) = peer.shownTrust.reading()
    ItemRow(
        glyph = glyph,
        glyphTint = t.tone(tone),
        title = peer.aliasOverride ?: shortKey(peer.keyId, head = 12, tail = 0),
        meta = shortKey(peer.keyId, head = 16, tail = 0),
        secondary = localizedString("mobile.contacts_pubkey", "short", peer.pubkeyEd25519Base64.take(10) + "…") +
            " · " + localizedString("mobile.contacts_first_seen", "when", formatDate(peer.firstSeen)),
        chips = trustChips(peer.canonical, peer.shownTrust.takeIf { peer.keepsAWord || peer.refused }),
        trailing = {
            Chip(ChipSpec(
                label = localizedString("mobile.contacts_choose"),
                tag = PeopleTags.pick(peer.keyId),
                kind = ChipKind.CHOICE,
                tone = Tone.BRAND,
                onClick = onPick,
            ))
        },
        tag = PeopleTags.row(peer.keyId),
        onClick = null,
    )
}
