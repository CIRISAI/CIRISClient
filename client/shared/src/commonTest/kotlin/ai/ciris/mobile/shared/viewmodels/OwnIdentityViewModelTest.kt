package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CIRISClient#405: the person's own federation ID by name, with the forms they hand out,
 * and a rename through `PUT /v1/self/name` that asks first.
 */
class OwnIdentityViewModelTest {
    private val urn = "urn:ietf:params:oauth:ckt:sha-256:9UyQcGYmCA7xAbCdEfGhIjKlMnOpQrStUvWxYz0123"
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class Api(var name: String? = "mooreericnyc", var writeError: Exception? = null) : OwnIdentityApi {
        val reads = mutableListOf<String>()
        val writes = mutableListOf<Pair<String, String>>()
        val codes = mutableListOf<String?>()
        override suspend fun readName(nodeUrl: String): Pair<String?, String?> {
            reads += nodeUrl
            return "urn:ietf:params:oauth:ckt:sha-256:9UyQcGYmCA7xAbCdEfGhIjKlMnOpQrStUvWxYz0123" to name
        }
        override suspend fun writeName(nodeUrl: String, name: String) {
            writeError?.let { throw it }
            writes += nodeUrl to name
            this.name = name
        }
        override suspend fun code(nodeUrl: String, nodes: String?): String {
            codes += nodes
            return if (nodes == "none") "CIRIS-V4-SHORT" else "CIRIS-V4-LONG-WITH-DEVICES"
        }
    }

    private fun vm(api: Api) = OwnIdentityViewModel(api) { "http://node.invalid:4243" }.also { made += it }

    @Test
    fun theNameTheNodeServesIsDrawnWithEveryFormToCopy() {
        val api = Api()
        val vm = vm(api)
        vm.load()
        val own = vm.identity.value
        assertEquals("mooreericnyc", own.name)
        assertEquals(urn, own.keyId)
        assertEquals("CIRIS-V4-SHORT", own.shortCode, "the short form is the code naming no device")
        assertEquals("CIRIS-V4-LONG-WITH-DEVICES", own.longCode, "the long code names every reachable device")
        assertEquals(listOf("http://node.invalid:4243"), api.reads, "read from the node")
        assertEquals(setOf(null, "none"), api.codes.toSet())
    }

    @Test
    fun noNameIsSaidAsNoNameNotAsTheKey() {
        val vm = vm(Api(name = null))
        vm.load()
        assertNull(vm.identity.value.name)
        assertEquals(urn, vm.identity.value.keyId, "the key stays behind its copy button")
    }

    @Test
    fun renameAsksFirstAndSendsNothingUntilTheConfirm() {
        val api = Api()
        val vm = vm(api)
        vm.load()
        vm.startRename()
        vm.editDraft("  Eric  ")
        vm.askConfirm()
        val editing = assertIs<OwnRename.Editing>(vm.rename.value)
        assertTrue(editing.confirming, "the confirm that names who sees it is open")
        assertTrue(api.writes.isEmpty(), "nothing reaches the node before the confirm")
        vm.confirm()
        assertEquals(listOf("http://node.invalid:4243" to "Eric"), api.writes)
        assertEquals(OwnRename.Done("Eric"), vm.rename.value)
        assertEquals("Eric", vm.identity.value.name)
    }

    @Test
    fun aBlankOrUnchangedNameAsksNothing() {
        val api = Api()
        val vm = vm(api)
        vm.load()
        vm.startRename()
        vm.askConfirm() // unchanged
        assertEquals(false, (vm.rename.value as OwnRename.Editing).confirming)
        vm.editDraft("   ")
        vm.askConfirm()
        assertEquals(false, (vm.rename.value as OwnRename.Editing).confirming)
        vm.confirm()
        assertTrue(api.writes.isEmpty())
    }

    @Test
    fun aRefusedRenameIsSaidByItsIdAndKeepsTheOldName() {
        val api = Api(writeError = NodeRefusal("names.not_a_name", "A name is up to 64 characters of plain text.", 400))
        val vm = vm(api)
        vm.load()
        vm.startRename()
        vm.editDraft("x".repeat(80))
        vm.askConfirm()
        vm.confirm()
        assertEquals("names.not_a_name", (vm.rename.value as OwnRename.Refused).reasonId)
        assertEquals("mooreericnyc", vm.identity.value.name)
        // Cancel closes it.
        vm.cancel()
        assertEquals(OwnRename.Closed, vm.rename.value)
    }
}
