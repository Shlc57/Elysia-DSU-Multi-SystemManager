package dev.multisystem.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatibilityFlashTest {
    private val directory = "/data/local/tmp/elysia-dsu-permissive/0123456789abcdef0123456789abcdef/backups"

    @Test fun tracksVerifiedBackupAndFlashMilestones() {
        val output = CompatibilityFlashOutput(directory)
        output.accept("开始完整备份：$directory/boot_a-20261122-120000-42-original.img")
        assertEquals(CompatibilityFlashPhase.Backup, output.progress.phase)
        output.accept("开始修补备份镜像")
        assertEquals(CompatibilityFlashPhase.Patch, output.progress.phase)
        assertEquals("$directory/boot_a-20261122-120000-42-original.img", output.progress.backupPath)
        output.accept("开始刷入：/dev/block/by-name/boot_a")
        assertEquals(CompatibilityFlashPhase.Flash, output.progress.phase)
        output.accept("刷入并回读校验成功")
        assertTrue(output.succeeded(0))
        assertFalse(output.succeeded(1))
    }

    @Test fun rejectsIncompleteOrUnverifiedFlash() {
        val output = CompatibilityFlashOutput(directory)
        output.accept("开始完整备份：$directory/boot_a-original.img")
        output.accept("开始修补备份镜像")
        output.accept("开始刷入：/dev/block/by-name/boot_a")
        assertFalse(output.succeeded(0))
        assertFalse(output.succeeded(1))
    }

    @Test fun doesNotExposeAnUnexpectedBackupPathAsVerified() {
        val output = CompatibilityFlashOutput(directory)
        output.accept("开始完整备份：/sdcard/boot-original.img")
        output.accept("开始修补备份镜像")
        output.accept("开始刷入：/dev/block/by-name/boot_a")
        output.accept("刷入并回读校验成功")
        assertNull(output.progress.backupPath)
        assertFalse(output.succeeded(0))
    }
}
