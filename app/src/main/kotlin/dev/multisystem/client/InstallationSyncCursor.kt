package dev.multisystem.client

/** Persisted UI cursor; operation IDs must be unique across service/process restarts. */
internal class InstallationSyncCursor(
    operationId: String? = null,
    eventIndex: Int = 0,
    terminalOperationId: String? = null,
) {
    var operationId = operationId
        private set
    var eventIndex = eventIndex.coerceAtLeast(0)
        private set
    var terminalOperationId = terminalOperationId
        private set

    fun takeEvents(currentOperationId: String, events: List<String>): List<String> {
        if (currentOperationId.isEmpty()) return emptyList()
        if (currentOperationId != operationId) {
            operationId = currentOperationId
            eventIndex = 0
        }
        val fresh = events.drop(eventIndex)
        eventIndex = events.size
        return fresh
    }

    fun takeTerminal(currentOperationId: String): Boolean {
        if (currentOperationId.isEmpty() || currentOperationId == terminalOperationId) return false
        terminalOperationId = currentOperationId
        return true
    }
}
