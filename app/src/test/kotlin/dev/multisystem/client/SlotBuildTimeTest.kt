package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

class SlotBuildTimeTest {
    @Test fun usesSystemBuildDateBeforeGenericBuildDate() {
        val properties = "ro.build.date.utc=1700000000\nro.system.build.date.utc=1710000000\n"
        assertEquals(1710000000000L, SlotBuildTime.parse(properties))
    }

    @Test fun fallsBackToGenericUtcProperty() {
        assertEquals(1700000000000L, SlotBuildTime.parse("ro.build.date.utc=1700000000\n"))
    }

    @Test fun acceptsTextualDateWhenUtcPropertyIsMissing() {
        assertEquals(Instant.parse("2024-01-02T03:04:05Z").toEpochMilli(),
            SlotBuildTime.parse("ro.build.date=Tue Jan  2 03:04:05 UTC 2024\n"))
    }

    @Test fun neverUsesVendorDateInstallTimeOrCurrentHostTime() {
        assertEquals(0L, SlotBuildTime.parse("ro.vendor.build.date.utc=1700000000\ninstallation_time=1710000000\n"))
        listOf("", "0", "-1", "not_a_date", "1700000000000", "9223372036854775807").forEach {
            assertEquals(0L, SlotBuildTime.parse("ro.build.date.utc=$it\n"))
        }
        assertEquals("未知", SlotBuildTime.label(0))
    }

    @Test fun displaysLocalTimeAndPreservesSlotSafetyState() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
            val slot = SystemSlot("测试", "测试", "DSU", "INSTALL_INCOMPLETE", "system", 1024,
                false, true, false, true).withBuildTime(Instant.parse("2024-01-02T03:04:05Z").toEpochMilli())
            assertEquals("2024-01-02 11:04:05", slot.buildTimeLabel())
            assertEquals("INSTALL_INCOMPLETE", slot.state)
            assertFalse(slot.bootable)
            assertTrue(slot.selected)
            assertTrue(slot.dataIsolated)
        } finally { TimeZone.setDefault(original) }
    }
}
