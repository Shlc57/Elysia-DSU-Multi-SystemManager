package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test

class InstallProgressMetricsTest {
    @Test fun unknownTotalsStayIndeterminateAndRealCompletionIsReserved() {
        assertEquals(-1, InstallProgressMetrics.percent(4096, -1))
        assertEquals(-1, InstallProgressMetrics.percent(0, 0))
        assertEquals(50, InstallProgressMetrics.percent(512, 1024))
        assertEquals(99, InstallProgressMetrics.percent(1024, 1024))
        assertEquals(99, InstallProgressMetrics.percent(Long.MAX_VALUE, 1024))
    }

    @Test fun measuresOutputSpeedElapsedTimeAndRemainingTime() {
        val metrics = InstallProgressMetrics(0)
        val details = metrics.describe(1024 * 1024, 4 * 1024 * 1024, 1_000_000_000, false)
        assertTrue(details[0].contains("1.0 MiB / 4.0 MiB"))
        assertTrue(details[0].contains("1.0 MiB/s"))
        assertTrue(details[1].contains("已用 00:01"))
        assertTrue(details[1].contains("预计剩余 00:03"))
    }

    @Test fun stalledAllocationHasNoMisleadingSpeedOrEta() {
        val metrics = InstallProgressMetrics(0)
        metrics.describe(1024, 4096, 1_000_000_000, false)
        val stalled = metrics.describe(1024, 4096, 5_000_000_000, false)
        assertFalse(stalled[0].contains("/s"))
        assertFalse(stalled[1].contains("预计剩余"))
        assertTrue(stalled[1].contains("00:05"))
    }

    @Test fun shortTransferPausesDoNotFlashZeroSpeedOrDiscardTheEta() {
        val metrics = InstallProgressMetrics(0)
        metrics.describe(1024 * 1024, 8 * 1024 * 1024, 1_000_000_000, false)
        val pause = metrics.describe(1024 * 1024, 8 * 1024 * 1024, 1_500_000_000, false)
        assertTrue(pause[0].contains("/s"))
        assertTrue(pause[1].contains("预计剩余"))
        metrics.describe(3 * 1024 * 1024, 8 * 1024 * 1024, 2_000_000_000, false)
        val recovered = metrics.describe(3 * 1024 * 1024, 8 * 1024 * 1024, 2_500_000_000, false)
        assertTrue(recovered[0].contains("/s"))
    }

    @Test fun stageResetPreservesOverallTimeAndFinishedStateHidesEta() {
        val metrics = InstallProgressMetrics(0)
        metrics.describe(1024, 4096, 1_000_000_000, false)
        metrics.resetStage(2_000_000_000)
        val details = metrics.describe(512, 1024, 3_000_000_000, false)
        assertTrue(details[1].contains("已用 00:03"))
        val finished = metrics.describe(512, 1024, 4_000_000_000, true)
        assertFalse(finished[0].contains("/s"))
        assertFalse(finished[1].contains("预计剩余"))
    }
}
