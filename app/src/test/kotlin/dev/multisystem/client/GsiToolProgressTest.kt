package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test

class GsiToolProgressTest {
    @Test fun distinguishesUserdataAllocationFromPartitionWrites() {
        assertEquals("正在分配 userdata 空间（0%）", GsiToolProgress.allocationLabel("\rcreate userdata     0% \u001b[32m[----]"))
        assertEquals("正在分配 system 空间（100%）", GsiToolProgress.allocationLabel("create system 100% [====]"))
        assertEquals("", GsiToolProgress.allocationLabel("Could not start live image install: error code 1"))
        assertEquals("", GsiToolProgress.allocationLabel("create userdata 999%"))
    }
}
