package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class RootInputRelayTest {
    @Test fun relayPreservesBytesAndPropagatesTheConsumerExitCode() {
        val process = ProcessBuilder("sh", "-c", CommandRunner.relayRootInput("cat; exit 7")).start()
        val bytes = ByteArray(4096) { (it % 251).toByte() }
        process.outputStream.use { it.write(bytes) }
        val output = process.inputStream.readBytes()
        assertTrue(process.waitFor(5, TimeUnit.SECONDS))
        assertArrayEquals(bytes, output)
        assertEquals(7, process.exitValue())
    }

    @Test fun failedRelayCannotBeReportedAsSuccessByTheConsumer() {
        // Replace the shell's cat with a deterministic failure; the consumer succeeds.
        val process = ProcessBuilder("sh", "-c", "cat() { return 9; }; " + CommandRunner.relayRootInput("true")).start()
        process.outputStream.close()
        assertTrue(process.waitFor(5, TimeUnit.SECONDS))
        assertEquals(9, process.exitValue())
    }
}
