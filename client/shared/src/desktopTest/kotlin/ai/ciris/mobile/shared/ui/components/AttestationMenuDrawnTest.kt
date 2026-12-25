package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.foundation.layout.Box
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The `⋮` menu every attestation card shares (CSD-067, CSD-091): the acts its row has, and why one of them is off. */
class AttestationMenuDrawnTest {
    @BeforeTest fun setUp() = FirstRunKit.arm()

    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private fun menuOf(row: Attestation): Set<String> =
        FirstRunKit.Scene(600, 800, 1f) {
            FirstRunKit.Themed { Box { AttestationHamburger(row, ViewerAuthority(), expanded = true, onDismiss = {}, onOp = {}) } }
        }.use { scene ->
            scene.frames(5)
            FirstRunKit.registered.keys.filter { it.startsWith("mi_op_") }.toSet()
        }

    /** Reading it, its history, and the three acts the device judges row by row. Nothing stands there that no message has. */
    @Test
    fun aMessagesMenuIsItsFiveActsAndTheOnesThatAreOffSayWhy() {
        val message = Attestation("m", AttKind.Message, AttStatus.Active, badge = "MSG", allowedOps = setOf(AttOp.Supersede))
        assertEquals(
            setOf(
                "mi_op_view_m", "mi_op_history_m", "mi_op_supersede_m",
                "mi_op_withdraw_m", "mi_op_withdraw_why_m", "mi_op_recant_m", "mi_op_recant_why_m",
            ),
            menuOf(message),
        )
    }

    @Test
    fun whatARowHidesIsNotDrawnNotEvenOff() {
        val row = Attestation("r", AttKind.Holder, AttStatus.Active, badge = "HOLDER", hiddenOps = setOf(AttOp.Supersede, AttOp.Withdraw, AttOp.Recant))
        assertEquals(setOf("mi_op_view_r", "mi_op_history_r"), menuOf(row))
    }
}
