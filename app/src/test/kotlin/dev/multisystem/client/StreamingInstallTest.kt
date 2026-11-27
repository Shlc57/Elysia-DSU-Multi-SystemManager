package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.OutputStream

class StreamingInstallTest {
    @Test fun aggregateProgressCountsEachPartitionExactlyOnceAndClearsMarkerOnlyAfterVerification() {
        val runner = FakeRunner()
        val progress = RecordingProgress()
        MultiSystemBackend(runner).install("测试", listOf(image("system", 4096), image("vendor", 1024)), 1L shl 30, progress)

        assertEquals(listOf(4096L, 5120L), progress.aggregate)
        assertEquals(listOf("system", "vendor"), progress.completed)
        assertTrue(progress.finalizing)
        assertTrue(runner.markerCleared)
        assertEquals(2, runner.writes)
        assertFalse(runner.commands.any { it.contains("dsu_install_") })
    }

    @Test fun truncatedSecondPartitionCancelsAndKeepsTheIncompleteMarker() {
        val runner = FakeRunner()
        val progress = RecordingProgress()
        val truncated = MultiSystemBackend.PartitionImage("vendor",
            ImageSource.inspect("vendor.img", 1024) { ByteArrayInputStream(ByteArray(512)) })

        assertThrows(IOException::class.java) {
            MultiSystemBackend(runner).install("测试", listOf(image("system", 4096), truncated), 1L shl 30, progress)
        }
        assertEquals(listOf("system"), progress.completed)
        assertFalse(progress.finalizing)
        assertFalse(runner.markerCleared)
        assertTrue(runner.commands.contains("gsi_tool cancel"))
        assertTrue(runner.commands.contains("gsi_tool disable"))
    }

    @Test fun gsidFailureDoesNotAdvanceCompletionOrClearTheIncompleteMarker() {
        val runner = FakeRunner(failWrite = true)
        val progress = RecordingProgress()
        assertThrows(IllegalStateException::class.java) {
            MultiSystemBackend(runner).install("测试", listOf(image("system", 4096)), 1L shl 30, progress)
        }
        assertTrue(progress.completed.isEmpty())
        assertFalse(runner.markerCleared)
    }

    @Test fun preflightIncludesTheSpaceStillNeededByTheParallelSuperDecoder() {
        val runner = FakeRunner(freeKiB = 4L * 1024 * 1024)
        assertThrows(IllegalStateException::class.java) {
            MultiSystemBackend(runner).install("测试", listOf(image("system", 4096)), 1L shl 30,
                4L shl 30, RecordingProgress())
        }
        assertEquals(0, runner.writes)
        assertFalse(runner.commands.any { it.contains("echo PREFLIGHT_OK") })
    }

    private fun image(partition: String, size: Int) = MultiSystemBackend.PartitionImage(partition,
        ImageSource.inspect("$partition.img", size.toLong()) { ByteArrayInputStream(ByteArray(size)) })

    private class RecordingProgress : MultiSystemBackend.InstallProgressListener {
        val aggregate = mutableListOf<Long>()
        val completed = mutableListOf<String>()
        var finalizing = false
        override fun onPartitionStarted(partition: String, index: Int, count: Int, totalBytes: Long) {}
        override fun onPartitionProgress(partition: String, sentBytes: Long, partitionBytes: Long, aggregateBytes: Long, totalBytes: Long) {
            assertTrue(sentBytes <= partitionBytes)
            assertTrue(aggregateBytes <= totalBytes)
            aggregate += aggregateBytes
        }
        override fun onPartitionCompleted(partition: String, index: Int, count: Int, aggregateBytes: Long, totalBytes: Long) {
            completed += partition
        }
        override fun onFinalizing() { finalizing = true }
    }

    private class FakeRunner(val failWrite: Boolean = false, val freeKiB: Long = 104857600) : CommandRunner() {
        val commands = mutableListOf<String>()
        var writes = 0
        var markerCleared = false

        override fun root(vararg args: String): Result {
            commands += args.joinToString(" ")
            val output = when {
                args.contentEquals(arrayOf("id")) -> "uid=0(root)"
                args.last() == "command -v gsi_tool" -> "/system/bin/gsi_tool"
                args.contentEquals(arrayOf("gsi_tool", "status")) -> if (writes == 0) "not installed\ndisabled" else
                    "installed\ndisabled\n[0] 测试\ninstalled: userdata_gsi\ninstalled: system_gsi\ninstalled: vendor_gsi"
                args.last().contains("__DSU_SELECTED__") -> """
                    __DSU_SELECTED__
                    __DSU_RUNNING_SLOT__
                    __DSU_RUNNING_FLAG__0
                    __DSU_RUNNING_FLAG2__0
                    __DSU_ONE_SHOT__0
                    __DSU_SIZES__
                    __DSU_SIZES_END__
                    __DSU_SLOT_CHECKS__
                    COMPLETE:测试
                    SYSTEM_IMAGE:测试
                    USERDATA_IMAGE:测试
                    __DSU_SLOT_CHECKS_END__
                    __DSU_FREE__$freeKiB
                    __DSU_FREE_END__
                """.trimIndent()
                args.first() == "rm" -> { markerCleared = true; "" }
                else -> "PREFLIGHT_OK"
            }
            return Result(0, output)
        }

        override fun rootWithWriter(command: String, writer: StreamWriter, totalBytes: Long,
                                    listener: ProgressListener?, outputListener: OutputListener?): Result {
            commands += command
            CommandRunner.writeCounted(writer, OutputStream.nullOutputStream(), totalBytes, listener)
            writes++
            return Result(if (failWrite) 7 else 0, if (failWrite) "write failed" else "done")
        }
    }
}
