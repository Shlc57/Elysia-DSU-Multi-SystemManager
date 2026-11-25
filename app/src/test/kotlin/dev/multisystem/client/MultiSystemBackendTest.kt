package dev.multisystem.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiSystemBackendTest {
    @Test fun renameScriptMovesSlotStateAndCanRollBack() {
        val script = MultiSystemBackend.buildRenameScript("测试_1", "daily2")

        assertTrue(script.contains("mv \"\$D/\$OLD\" \"\$D/\$NEW\""))
        assertTrue(script.contains("mv \"\$M/\$OLD\" \"\$M/\$NEW\""))
        assertTrue(script.contains("\$K/\$OLD"))
        assertTrue(script.contains("install_dir"))
        assertTrue(script.contains("metadata_encryption_dir"))
        assertTrue(script.contains("\$M/active"))
        assertTrue(script.contains("rollback()"))
        assertTrue(script.contains("gsi_tool status"))
        assertFalse(script.contains("gsi_tool rename"))
        assertFalse(script.contains("rm -rf"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun renameRejectsShellSyntaxInSlotNames() {
        MultiSystemBackend.buildRenameScript("safe; reboot", "next")
    }

    @Test(expected = IllegalArgumentException::class)
    fun renameRejectsTheSameName() {
        MultiSystemBackend.buildRenameScript("same", "same")
    }
}
