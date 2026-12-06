package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test

class SlotBuildInfoReaderTest {
    @Test fun startsPrivateProbeWithToyboxCompatibleMountSyntaxAndPreservesSlotState() {
        var invoked = emptyList<String>()
        val runner = object : CommandRunner() {
            override fun root(vararg args: String): Result {
                invoked = args.toList()
                return Result(0, "BUILD_TIME:测试:1704164645\n")
            }
        }
        val slots = arrayListOf(SystemSlot("测试", "测试", "DSU", "READY", "system", 4096,
            false, true, true, true))
        assertEquals("", SlotBuildInfoReader(runner, "/data/app/example/base.apk").populate(slots))
        assertEquals(listOf("unshare", "-m", "sh", "-c"), invoked.take(4))
        assertTrue(invoked.last().startsWith("mount -o rprivate none / || exit 1; "))
        assertFalse(invoked.last().contains("--make-rprivate"))
        assertEquals(1704164645000L, slots.single().buildTimeMillis)
        assertTrue(slots.single().bootable)
        assertTrue(slots.single().selected)
    }

    @Test fun failedOptionalProbeKeepsEverySlotVisible() {
        val runner = object : CommandRunner() {
            override fun root(vararg args: String): Result = Result(1, "mount failed")
        }
        val original = SystemSlot("测试", "测试", "DSU", "READY", "system", 4096,
            false, false, true, true)
        val slots = arrayListOf(original)
        val diagnostic = SlotBuildInfoReader(runner, "/data/app/example/base.apk").populate(slots)
        assertTrue(diagnostic.contains("mount failed"))
        assertTrue(diagnostic.contains("退出码 1"))
        assertSame(original, slots.single())
        assertEquals("未知", slots.single().buildTimeLabel())
    }

    @Test fun recordsPerSlotProbeErrorsWithoutDiscardingDatesReadFromOtherSlots() {
        val runner = object : CommandRunner() {
            override fun root(vararg args: String): Result = Result(0,
                "BUILD_TIME:成功:1704164645\nBUILD_TIME_UNAVAILABLE:失败:java.io.IOException: mount failed\nBUILD_TIME:失败:0")
        }
        val slots = arrayListOf("成功", "失败").map { name ->
            SystemSlot(name, name, "DSU", "READY", "system", 4096, false, false, true, true)
        }.toMutableList()
        val diagnostic = SlotBuildInfoReader(runner, "/data/app/example/base.apk").populate(slots)
        assertEquals(1704164645000L, slots.first().buildTimeMillis)
        assertEquals(0L, slots.last().buildTimeMillis)
        assertTrue(diagnostic.contains("BUILD_TIME_UNAVAILABLE:失败"))
    }

    @Test fun incompleteSlotsAreNotProbedOrReportedAsMetadataErrors() {
        val runner = object : CommandRunner() {
            override fun root(vararg args: String): Result = throw AssertionError("Unexpected probe during installation")
        }
        val slots = arrayListOf(SystemSlot("未完成", "未完成", "DSU", "INSTALL_INCOMPLETE", "system", 4096,
            false, false, false, true))
        assertEquals("", SlotBuildInfoReader(runner, "/data/app/example/base.apk").populate(slots))
    }
}
