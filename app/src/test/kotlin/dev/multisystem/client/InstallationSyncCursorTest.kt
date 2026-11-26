package dev.multisystem.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallationSyncCursorTest {
    @Test fun newInstallationAfterProcessRestartDoesNotReusePreviousCursor() {
        val cursor = InstallationSyncCursor("previous-process-task", 14, "previous-process-task")
        val secondInstall = listOf("开始安装第二个槽位", "分区安装完成", "所有分区写入完成")

        assertEquals(secondInstall, cursor.takeEvents("new-process-task", secondInstall))
        assertTrue(cursor.takeTerminal("new-process-task"))
        assertEquals(3, cursor.eventIndex)
        assertTrue(cursor.takeEvents("new-process-task", secondInstall).isEmpty())
        assertFalse(cursor.takeTerminal("new-process-task"))
    }

    @Test fun upgradingFromLegacyCounterDiscardsItsStaleEventOffset() {
        val cursor = InstallationSyncCursor(eventIndex = 14)
        val events = listOf("开始安装", "安装完成")

        assertEquals(events, cursor.takeEvents("unique-task", events))
        assertTrue(cursor.takeTerminal("unique-task"))
    }

    @Test fun activityRecreationResumesSameTaskWithoutDuplicatingEventsOrCompletion() {
        val cursor = InstallationSyncCursor("same-task", 2, "same-task")
        val events = listOf("开始安装", "分区完成", "新增日志")

        assertEquals(listOf("新增日志"), cursor.takeEvents("same-task", events))
        assertFalse(cursor.takeTerminal("same-task"))
    }

    @Test fun secondTaskInSameProcessGetsItsOwnEventsAndCompletion() {
        val cursor = InstallationSyncCursor()
        assertEquals(listOf("first"), cursor.takeEvents("task-1", listOf("first")))
        assertTrue(cursor.takeTerminal("task-1"))
        assertEquals(listOf("second"), cursor.takeEvents("task-2", listOf("second")))
        assertTrue(cursor.takeTerminal("task-2"))
    }

    @Test fun idleServiceAfterRestartDoesNotAdvancePersistedCursor() {
        val cursor = InstallationSyncCursor("previous-task", 14, "previous-task")

        assertTrue(cursor.takeEvents("", emptyList()).isEmpty())
        assertFalse(cursor.takeTerminal(""))
        assertEquals("previous-task", cursor.operationId)
        assertEquals(14, cursor.eventIndex)
        assertEquals("previous-task", cursor.terminalOperationId)
    }
}
