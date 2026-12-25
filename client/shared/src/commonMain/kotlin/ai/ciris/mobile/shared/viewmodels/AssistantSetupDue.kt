package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.SecureStorage

/**
 * "Set up the AI assistant again" was pressed on this device (CSD-022, CIRISClient#743). CIRIS starts again after it, and on
 * a device with an owner no first run opens then: this one mark is what opens the assistant's steps. It holds a yes and
 * nothing else, and goes when the steps are done or left.
 */
class AssistantSetupDue(
    private val read: suspend () -> String?,
    private val write: suspend (String?) -> Unit,
) {
    suspend fun ask() = write(YES)
    suspend fun isDue(): Boolean = read() == YES
    suspend fun done() = write(null)

    companion object {
        const val STORAGE_KEY = "assistant_setup_due"
        private const val YES = "yes"

        fun stored(storage: SecureStorage) = AssistantSetupDue(
            read = { storage.get(STORAGE_KEY).getOrNull() },
            write = { v -> if (v == null) storage.delete(STORAGE_KEY).getOrThrow() else storage.save(STORAGE_KEY, v).getOrThrow() },
        )
    }
}
