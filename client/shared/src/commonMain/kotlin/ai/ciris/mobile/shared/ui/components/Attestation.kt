package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.InvocationKind
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * **The CEG-native Trust Root primitives.**
 *
 * The HUMANITY_ACCORD protocol has ONE noun — a `scores` attestation — and a
 * handful of composer verbs. So the UI is ONE card ([AttestationCard]) + ONE menu
 * ([AttestationHamburger]). Every list in the Trust Root (the family, the holder
 * roster, canonical servers, pending invocations, the withdrawn/superseded history)
 * renders as `items.forEach { AttestationCard(it, …) }` — collapsing the eight
 * hand-rolled sections the old AccordScreen re-derived.
 *
 * This is a PURE client re-composition: no server change. Each op the hamburger
 * offers maps back to an existing `AccordViewModel` method (Cosign→`concur`,
 * Supersede→`selectCanonicalForReplace`+`addCanonicalServer`, Withdraw→
 * `withdrawCanonical`, the mint sheet→`admitNode`/`addCanonicalServer`).
 */

/** The kind of CEG object a card renders. Drives [attestationStyle] + the badge. */
enum class AttKind {
    AccordFamily,
    Holder,
    Node,
    Canonical,
    /** A canonical co-scrub still accumulating cosignatures (CIRISServer#174). */
    Coscrub,
    Invocation,
    Message,
    Withdrawal,
}

/** The standing of an attestation at a glance. */
enum class AttStatus {
    Active,
    Pending,
    Entrenched,
    Withdrawn,
    Superseded,
    Recanted,
}

/**
 * The uniform op vocabulary — the 1 (Cosign) + 4 composers + the 3 read affordances.
 * The SHAPE never changes; `(kind, status, viewer)` only decides which are enabled.
 */
enum class AttOp {
    ViewDetails,
    History,
    Evidence,
    Copy,
    Cosign,
    Delegate,
    Supersede,
    Withdraw,
    Recant,
}

/**
 * A surface-specific item appended AFTER the uniform [AttOp] vocabulary, so the
 * shared shape stays the same on every card and only a surface that has the act
 * adds it. First use: "Where is this file" on a chat row that is a file
 * (CSD-107). [tag] is the item's drivable tag.
 */
data class ExtraOp(
    val label: String,
    val tag: String,
    /** Why the act cannot be taken here yet; the item is drawn disabled with this line under it. */
    val unavailable: String? = null,
    val onClick: () -> Unit,
)

/** What the viewer is allowed to do, best-effort (the node re-checks + 401/403s). */
data class ViewerAuthority(
    /** The local node carries an accord-holder key (roster non-empty ≈ can attempt). */
    val isHolder: Boolean = false,
)

/**
 * A UI view of any CEG object. The screen maps each server DTO (family, holder,
 * canonical, invocation, withdrawal) into this shape; nothing here is a server type.
 */
data class Attestation(
    /** The subject / object id: used in test tags, and shown mono in the header unless [headline] is set. */
    val id: String,
    val kind: AttKind,
    val status: AttStatus,
    /** Short kind badge label, already localized (e.g. "CANONICAL", "CONSTITUTIONAL"). */
    val badge: String,
    /**
     * The style discriminator — for an [AttKind.Invocation] this is the invocation
     * kind (CONSTITUTIONAL / DRILL / NOTIFY) that drives the CC 4.2.1 coloring;
     * null for other kinds (styled by [kind] alone).
     */
    val styleKey: String? = null,
    /** The one metadata line that varies (e.g. "identity_type:node,canonical"). */
    val dimension: String? = null,
    /**
     * "attested by …" — WHAT SIGNED the row (the signer / scrubber key_id), or
     * null.
     *
     * This is the SIGNATURE axis, and on some kinds it is NOT the authorship
     * axis. A chat message is signed by the node's engine key and written by a
     * human; rendering this as "who wrote this" names the box instead of the
     * person. Where the two differ, supply [authorKeyId] as well and the card
     * states both.
     */
    val attesterKeyId: String? = null,
    /**
     * "written by …" — WHO SPOKE, when that is a different party from
     * [attesterKeyId].
     *
     * Null for every kind where the signer IS the author (the accord family,
     * holders, canonicals), and null on rows from a node that predates the
     * split — in both cases the card says only "attested by", because inventing
     * a second name for one party would be a distinction the row does not carry.
     */
    val authorKeyId: String? = null,
    /** RFC-3339 instant or null. */
    val timestamp: String? = null,
    /**
     * What the header says in place of [id] (CIRISClient#406): a chat message's header is who said it,
     * never its 64-hex row hash, which stays in the details the card opens. Null keeps the id.
     */
    val headline: String? = null,
    /**
     * The signer is one of this person's own devices (a message they sent: the node that carried it is
     * theirs), so "attested by" names it as "your device", never by its key (CIRISClient#406).
     */
    val attesterIsOwnDevice: Boolean = false,
    /** m — signers so far (for a threshold object), or null. */
    val signed: Int? = null,
    /** n — the threshold (for a threshold object), or null → 1-of-1. */
    val threshold: Int? = null,
    /** For [AttStatus.Superseded] the successor id, for context. */
    val supersededBy: String? = null,
    /** Count of attached evidence refs (enables the Evidence menu item). */
    val evidenceCount: Int = 0,
    /** True → replicated here from another holder's device (mesh gossip). */
    val arrivedViaGossip: Boolean = false,
    /**
     * The ops the NODE says this viewer may perform on this row, where the node
     * judges it per row (a chat message's `viewer_ops`: author-only, live-only).
     * Null when the node gives no judgement — for a message, a node older than
     * the routes. Only consulted for kinds whose ops the node gates per row.
     */
    val allowedOps: Set<AttOp>? = null,
    /**
     * Ops this client withholds on this row whatever the kind would allow: a
     * door the node's edition does not have (a canonical's withdraw and
     * supersede on v62, `AccordEditionGate`). Checked before anything else.
     */
    val withheldOps: Set<AttOp> = emptySet(),
    /** Ops the menu does not draw at all: the route behind them is retired on this node's edition (chat history on 0.6). */
    val hiddenOps: Set<AttOp> = emptySet(),
    /** A record of something that no longer holds (a halt that isn't in force): its kind stays on the badge, its alarm colours don't. */
    val over: Boolean = false,
    /** How a halt stands, in the words its card carries. The details say it in place of [status], which only tells that it was signed. */
    val standing: String? = null,
)

/** Resolved per-kind colors (the generalization of the old `invocationStyle`). */
data class AttStyle(
    val container: Color,
    val onContainer: Color,
    val border: Color,
    /** CONSTITUTIONAL emergency treatment → heavier border. */
    val emergency: Boolean,
)

/**
 * The MANDATED per-kind visual treatment (CC 4.2.1), generalized from the old
 * `invocationStyle`. CONSTITUTIONAL keeps its emergency red; canonical a primary
 * chip; dead records (withdrawn / superseded / recanted, or [over]) a muted tone.
 */
@Composable
fun attestationStyle(kind: AttKind, styleKey: String?, status: AttStatus, over: Boolean = false): AttStyle {
    val cs = MaterialTheme.colorScheme
    if (over || status == AttStatus.Withdrawn || status == AttStatus.Superseded ||
        status == AttStatus.Recanted
    ) {
        return AttStyle(cs.surfaceVariant, cs.onSurfaceVariant, cs.outlineVariant, false)
    }
    return when (kind) {
        // Exhaustive over the five CC 4.2.1.2 kinds + UNKNOWN: no `else`, so a
        // resumption can never inherit notify's colour by falling through.
        AttKind.Invocation -> when (InvocationKind.fromWire(styleKey)) {
            InvocationKind.CONSTITUTIONAL -> AttStyle(cs.errorContainer, cs.onErrorContainer, cs.error, true)
            InvocationKind.DRILL -> AttStyle(cs.surfaceVariant, cs.onSurfaceVariant, cs.outlineVariant, false)
            InvocationKind.NOTIFY -> AttStyle(cs.secondaryContainer, cs.onSecondaryContainer, cs.secondary, false)
            // Reactivated: the halt's opposite — its own tertiary tone, never red, never notify's.
            InvocationKind.LIFECYCLE_ACTIVE -> AttStyle(cs.tertiaryContainer, cs.onTertiaryContainer, cs.tertiary, false)
            // Confirmed: about the halt in force, so the halt's colour on its line and
            // border, but never the halt's filled, banner-strength container.
            InvocationKind.LIFECYCLE_CONFIRMED -> AttStyle(cs.surface, cs.error, cs.error, false)
            // Unknown kind: plain surface with the strong outline, so it reads as "unrecognised", not as a notice.
            InvocationKind.UNKNOWN -> AttStyle(cs.surface, cs.onSurface, cs.outline, false)
        }
        AttKind.AccordFamily -> AttStyle(cs.primaryContainer, cs.onPrimaryContainer, cs.primary, false)
        AttKind.Canonical -> AttStyle(cs.surfaceVariant, cs.onSurfaceVariant, cs.primary, false)
        AttKind.Coscrub -> AttStyle(cs.secondaryContainer, cs.onSecondaryContainer, cs.primary, false)
        AttKind.Message -> AttStyle(cs.secondaryContainer, cs.onSecondaryContainer, cs.secondary, false)
        else -> AttStyle(cs.surfaceVariant, cs.onSurfaceVariant, cs.outlineVariant, false)
    }
}

/** Which hamburger ops light up for a given `(kind, status, viewer)`. */
internal fun AttOp.enabledFor(att: Attestation, viewer: ViewerAuthority): Boolean =
    this !in att.withheldOps && enabledForKind(att, viewer)

private fun AttOp.enabledForKind(att: Attestation, viewer: ViewerAuthority): Boolean = when (this) {
    AttOp.ViewDetails, AttOp.History -> true
    AttOp.Evidence -> att.evidenceCount > 0
    // Copy the co-scrub partial JSON to the clipboard so a holder can hand it to the
    // next holder without touching the filesystem. Only co-scrubs carry a partial.
    AttOp.Copy -> att.kind == AttKind.Coscrub
    // Cosign advances a pending m-of-n — only while pending (server 403s a non-holder).
    // Both an invocation (halt/drill/notify) and a canonical co-scrub accumulate scrubs.
    AttOp.Cosign -> att.status == AttStatus.Pending &&
        (att.kind == AttKind.Invocation || att.kind == AttKind.Coscrub)
    // Supersede == "replace / update" a live canonical record (a 1-of-N re-mint),
    // or a chat message (below).
    AttOp.Supersede -> if (att.kind == AttKind.Message) att.nodeAllows(this)
        else att.kind == AttKind.Canonical && att.status == AttStatus.Active
    // Withdraw a live canonical record (2-of-3 destructive), or a chat message.
    AttOp.Withdraw -> if (att.kind == AttKind.Message) att.nodeAllows(this)
        else att.kind == AttKind.Canonical && att.status == AttStatus.Active
    // Recant: a chat message only. Delegate has no in-app endpoint — surfaced in
    // the uniform menu but never enabled.
    AttOp.Recant -> att.kind == AttKind.Message && att.nodeAllows(this)
    AttOp.Delegate -> false
}

/**
 * A chat message's replace / withdraw / recant: exactly what the node says this
 * viewer may do to this row (`viewer_ops`), never a client guess at authorship.
 * The node signs as the author, with the person key it holds.
 */
private fun Attestation.nodeAllows(op: AttOp): Boolean = allowedOps?.contains(op) == true

/**
 * Why a DISABLED op is disabled, when there is a specific answer worth saying.
 *
 * A greyed menu item with no explanation is the worst of both worlds: it admits
 * the op exists and refuses to say why the reader cannot reach it. This returns
 * a localization key for the cases where the reason is structural rather than
 * "not your object" — chiefly a chat message's revocation ops, which are absent
 * for a reason the reader cannot infer from the card.
 *
 * Returns null when the op is enabled, or when its absence is self-evident from
 * the row (an already-withdrawn record, a non-threshold object's Cosign).
 */
internal fun AttOp.disabledReasonKey(att: Attestation): String? = when {
    att.kind != AttKind.Message -> null
    this != AttOp.Supersede && this != AttOp.Withdraw && this != AttOp.Recant -> null
    // No `viewer_ops` at all: the node predates the routes. Said only then —
    // the reason comes from the node, not from a hard-coded assumption.
    att.allowedOps == null -> "mobile.chat_op_no_route"
    att.allowedOps.contains(this) -> null
    // The node answered and did not list this op for this viewer on this row.
    else -> "mobile.chat_op_not_permitted"
}

internal fun AttOp.labelKey(): String = when (this) {
    AttOp.ViewDetails -> "mobile.accord_op_view_details"
    AttOp.History -> "mobile.accord_op_history"
    AttOp.Evidence -> "mobile.accord_op_evidence"
    AttOp.Copy -> "mobile.accord_op_copy"
    AttOp.Cosign -> "mobile.accord_op_cosign"
    AttOp.Delegate -> "mobile.accord_op_delegate"
    AttOp.Supersede -> "mobile.accord_op_supersede"
    AttOp.Withdraw -> "mobile.accord_op_withdraw"
    AttOp.Recant -> "mobile.accord_op_recant"
}

internal fun AttOp.verb(): String = when (this) {
    AttOp.ViewDetails -> "view"
    AttOp.History -> "history"
    AttOp.Evidence -> "evidence"
    AttOp.Copy -> "copy"
    AttOp.Cosign -> "cosign"
    AttOp.Delegate -> "delegate"
    AttOp.Supersede -> "supersede"
    AttOp.Withdraw -> "withdraw"
    AttOp.Recant -> "recant"
}

internal fun AttOp.destructive(): Boolean = this == AttOp.Withdraw || this == AttOp.Recant

/**
 * The uniform op menu (the 1 + 4, gated). Same items in the same order for every
 * card; items are shown-but-disabled by `(kind, status, viewer)` so the shape is
 * learnable once. Destructive ops carry the error tone.
 */
@Composable
fun AttestationHamburger(
    att: Attestation,
    viewer: ViewerAuthority,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOp: (AttOp) -> Unit,
    extraOps: List<ExtraOp> = emptyList(),
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        AttOp.values().filter { it !in att.hiddenOps }.forEach { op ->
            val enabled = op.enabledFor(att, viewer)
            val tint = if (op.destructive()) MaterialTheme.colorScheme.error else Color.Unspecified
            val whyDisabled = if (enabled) null else op.disabledReasonKey(att)
            DropdownMenuItem(
                enabled = enabled,
                text = {
                    Column {
                        Text(
                            localizedString(op.labelKey()),
                            color = if (enabled && op.destructive()) tint else Color.Unspecified,
                        )
                        // The reason a structural refusal cannot be reached, in
                        // the reader's language — never a hidden item and never
                        // a silent grey one.
                        whyDisabled?.let { key ->
                            Text(
                                localizedString(key),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("mi_op_${op.verb()}_why_${att.id}"),
                            )
                        }
                    }
                },
                onClick = { onDismiss(); onOp(op) },
                modifier = Modifier.testableClickable("mi_op_${op.verb()}_${att.id}", enabled = enabled) {
                    onDismiss(); onOp(op)
                },
            )
        }
        extraOps.forEach { extra ->
            val why = extra.unavailable
            DropdownMenuItem(
                enabled = why == null,
                text = {
                    Column {
                        Text(extra.label)
                        why?.let {
                            Text(
                                it,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("${extra.tag}_why"),
                            )
                        }
                    }
                },
                onClick = { onDismiss(); extra.onClick() },
                modifier = Modifier.testableClickable(extra.tag, extra.label, enabled = why == null) {
                    onDismiss(); extra.onClick()
                },
            )
        }
    }
}

/**
 * The one card for any CEG object. Header = kind badge · mono subject · trust badge ·
 * `⋮`. Then the single varying metadata line, the uniform "attested by / when", and
 * one optional kind-specific [inlineSlot] (canonical IP, invocation binding note).
 * Tapping the body opens details ([AttOp.ViewDetails]); the `⋮` is the only action
 * affordance.
 */
@Composable
fun AttestationCard(
    att: Attestation,
    viewer: ViewerAuthority,
    onOp: (AttOp) -> Unit,
    modifier: Modifier = Modifier,
    extraOps: List<ExtraOp> = emptyList(),
    /** Drawn on the header line, straight after the headline: a role beside the author's name (CSD-091). */
    headlineTrailing: (@Composable RowScope.() -> Unit)? = null,
    inlineSlot: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val style = attestationStyle(att.kind, att.styleKey, att.status, att.over)
    var menu by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = style.container,
        border = BorderStroke(if (style.emergency) 2.dp else 1.dp, style.border),
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .testableClickable("card_${att.kind.name.lowercase()}_${att.id}") { onOp(AttOp.ViewDetails) },
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            // Header row: kind badge · subject · trust badge · ⋮
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The badge is a label, not words of the row: a selection copies who and what, not "Message"
                // on every card (CIRISClient#586). Outside a SelectionContainer this does nothing.
                androidx.compose.foundation.text.selection.DisableSelection { KindBadge(att.badge, style) }
                Spacer(Modifier.width(8.dp))
                Text(
                    att.headline ?: att.id,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = if (att.headline != null) FontFamily.Default else FontFamily.Monospace,
                    color = style.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // The name takes what it needs and what follows sits beside it, not at the far edge.
                    modifier = Modifier.weight(1f, fill = headlineTrailing == null),
                )
                if (headlineTrailing != null) {
                    Spacer(Modifier.width(4.dp))
                    headlineTrailing()
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(6.dp))
                androidx.compose.foundation.text.selection.DisableSelection { TrustBadge(att, style) }
                // The menu's items are controls, not text to select.
                androidx.compose.foundation.text.selection.DisableSelection { Box {
                    IconButton(
                        onClick = { menu = true },
                        modifier = Modifier.size(28.dp).testableWithHandler("card_menu_${att.id}") { menu = true },
                    ) {
                        Icon(
                            CIRISIcons.moreVert,
                            // The `⋮` is the ONLY action affordance on the card,
                            // so for a screen-reader user this string is the
                            // entire op menu. It was the one piece of the card
                            // that never translated.
                            contentDescription = localizedString("mobile.attestation_actions_desc"),
                            modifier = Modifier.size(18.dp),
                            tint = style.onContainer,
                        )
                    }
                    AttestationHamburger(
                        att = att,
                        viewer = viewer,
                        expanded = menu,
                        onDismiss = { menu = false },
                        onOp = onOp,
                        extraOps = extraOps,
                    )
                } }
            }
            // The one metadata line that varies.
            att.dimension?.takeIf { it.isNotBlank() }?.let { dim ->
                Spacer(Modifier.height(6.dp))
                Text(
                    dim,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = style.onContainer,
                )
            }
            // Uniform "attested by … · when · (gossip)".
            val provenance = buildProvenance(att)
            if (provenance.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                // Tagged so a still can mask it: it carries the message's time, which differs every run
                // (CIRISHarness#83, testing/gate/harness_runs/ux_before_chat.yaml).
                Text(
                    provenance, fontSize = 11.sp, color = style.onContainer,
                    modifier = Modifier.testable("txt_provenance_${att.kind.name.lowercase()}_${att.id}", provenance),
                )
            }
            // One optional kind-specific slot.
            inlineSlot?.let {
                Spacer(Modifier.height(6.dp))
                it()
            }
        }
    }
}

@Composable
private fun buildProvenance(att: Attestation): String {
    val parts = mutableListOf<String>()
    // AUTHOR FIRST, and only when it is a genuinely different party from the
    // signer. Who SPOKE is what a reader wants; what SIGNED is the audit fact
    // that backs it. Collapsing them onto one line is how a message ends up
    // attributed to the machine that carried it.
    val author = att.authorKeyId?.takeIf { it.isNotBlank() }
    if (author != null && author != att.attesterKeyId) {
        parts += localizedString("mobile.accord_written_by", "who", ai.ciris.mobile.shared.ceg.personName(author))
    }
    att.attesterKeyId?.takeIf { it.isNotBlank() }?.let {
        // A device is named as a device (CIRISClient#406): "your laptop" when this person named it, "your
        // device" when it is theirs and unnamed, "{person}'s device" when the author is someone else, never
        // its key (the key is in the details the card opens).
        val signer = ai.ciris.mobile.shared.ceg.DeviceNames.of(it)?.let { label -> localizedString("mobile.device_yours_named", "device", label) }
            ?: if (att.attesterIsOwnDevice) localizedString("mobile.device_yours")
            // The signer carried someone else's words: their device.
            else if (author != null) ai.ciris.mobile.shared.ceg.PersonNames.known(it)
                ?: localizedString("mobile.device_of", "who", ai.ciris.mobile.shared.ceg.personName(author))
            // The signer is the author (an accord row, a holder): a person.
            else ai.ciris.mobile.shared.ceg.personName(it)
        parts += localizedString("mobile.accord_attested_by", "who", signer)
    }
    att.timestamp?.takeIf { it.isNotBlank() && it != att.headline }?.let { parts += it }
    if (att.arrivedViaGossip) parts += localizedString("mobile.accord_gossip")
    return parts.joinToString("  ·  ")
}

@Composable
private fun KindBadge(label: String, style: AttStyle) {
    Surface(shape = RoundedCornerShape(6.dp), color = style.border) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = style.container,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * The object's standing at a glance: `entrenched` for the family, a strikethrough
 * `withdrawn` / `superseded` for dead records, a `m of n ▓░` progress pill for a
 * pending threshold, and `1-of-1 ✓` / `m of n ✓` for a settled attestation.
 */
@Composable
private fun TrustBadge(att: Attestation, style: AttStyle) {
    when (att.status) {
        AttStatus.Entrenched -> BadgeChip(
            localizedString("mobile.accord_badge_entrenched"),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        AttStatus.Withdrawn -> StrikeBadge(localizedString("mobile.accord_badge_withdrawn"))
        AttStatus.Superseded -> StrikeBadge(localizedString("mobile.accord_badge_superseded"))
        AttStatus.Recanted -> StrikeBadge(localizedString("mobile.accord_badge_recanted"))
        AttStatus.Pending -> QuorumPill(att.signed ?: 0, att.threshold ?: 0, met = false, style)
        AttStatus.Active -> {
            // 0 is a count the device did not give: "1 of ?", never a one it did not say.
            val n = att.threshold ?: 1
            if (n == 1) {
                MetBadge(localizedString("mobile.accord_trust_1of1"), style)
            } else {
                QuorumPill(att.signed ?: n, n, met = true, style)
            }
        }
    }
}

@Composable
private fun BadgeChip(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = bg, modifier = Modifier.padding(end = 2.dp)) {
        Text(
            text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun StrikeBadge(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textDecoration = TextDecoration.LineThrough,
        modifier = Modifier.padding(end = 4.dp),
    )
}

@Composable
private fun MetBadge(text: String, style: AttStyle) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 2.dp)) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = style.onContainer)
        Spacer(Modifier.width(3.dp))
        Icon(
            CIRISIcons.check,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = style.onContainer,
        )
    }
}

/** `m of n` count + a tiny filled/empty progress bar (the standard threshold pill). */
@Composable
private fun QuorumPill(signed: Int, threshold: Int, met: Boolean, style: AttStyle) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 2.dp)) {
        Text(
            localizedString("mobile.accord_quorum_short")
                .replace("{signed}", signed.toString())
                // 0 = the node could not resolve the family's M. Show "?" — an
                // invented threshold would misstate how many holders are needed.
                .replace("{threshold}", if (threshold > 0) threshold.toString() else "?"),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = style.onContainer,
        )
        Spacer(Modifier.width(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(threshold.coerceAtLeast(1)) { i ->
                val filled = i < signed
                Box(
                    modifier = Modifier
                        .size(width = 8.dp, height = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = if (filled) style.border else style.onContainer.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    ) {}
                }
            }
        }
        if (met) {
            Spacer(Modifier.width(3.dp))
            Icon(
                CIRISIcons.check,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = style.onContainer,
            )
        }
    }
}

/** One entry the `[+ New]` menu offers — a mint or governance op. */
data class NewAttestationAction(
    val id: String,
    val labelKey: String,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onSelect: () -> Unit,
)

/** The single `[+ New]` affordance (§3.3 / §3.5) that replaces the separate forms. */
@Composable
fun NewAttestationMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    actions: List<NewAttestationAction>,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        actions.forEach { action ->
            val tint = when {
                !action.enabled -> Color.Unspecified
                action.destructive -> MaterialTheme.colorScheme.error
                else -> Color.Unspecified
            }
            DropdownMenuItem(
                enabled = action.enabled,
                text = { Text(localizedString(action.labelKey), color = tint) },
                onClick = { onDismiss(); action.onSelect() },
                modifier = Modifier.testableClickable("mi_new_${action.id}", enabled = action.enabled) {
                    onDismiss(); action.onSelect()
                },
            )
        }
    }
}
