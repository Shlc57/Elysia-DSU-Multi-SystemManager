package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ImageWritePipelineTest {
    @Test fun decodingAndWritingOverlapWithoutChangingBytesOrWaitingForTheWholeImage() {
        val outputStarted = CountDownLatch(1)
        val bytes = ByteArray(6 * 1024 * 1024 + 512) { (it % 251).toByte() }
        val result = object : ByteArrayOutputStream() {
            override fun write(buffer: ByteArray, offset: Int, count: Int) {
                super.write(buffer, offset, count)
                outputStarted.countDown()
            }
        }
        ImageWritePipeline.write({ output ->
            output.write(bytes, 0, 1024 * 1024)
            assertTrue("The sink should receive data while the source is still decoding", outputStarted.await(3, TimeUnit.SECONDS))
            output.write(bytes, 1024 * 1024, bytes.size - 1024 * 1024)
        }, result)
        assertArrayEquals(bytes, result.toByteArray())
    }

    @Test fun corruptSourcesNeverProduceSuccessfulCompletionEvenWhenSomeBytesWereWritten() {
        val output = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            ImageWritePipeline.write({ sink ->
                sink.write(ByteArray(1024 * 1024 + 512))
                throw IOException("CRC failed")
            }, output)
        }
        assertTrue(output.size() <= 1024 * 1024)
    }

    @Test fun earlySinkFailureCancelsAndJoinsTheDecoderInsteadOfLeavingItBlockedOnAFullQueue() {
        val executor = Executors.newSingleThreadExecutor()
        val stopped = CountDownLatch(1)
        try {
            val test = executor.submit {
                assertThrows(IOException::class.java) {
                    ImageWritePipeline.write({ output ->
                        try {
                            val bytes = ByteArray(1024 * 1024)
                            repeat(1024) { output.write(bytes) }
                        } finally { stopped.countDown() }
                    }, object : OutputStream() {
                        override fun write(value: Int) { throw IOException("Broken sink") }
                        override fun write(bytes: ByteArray, offset: Int, count: Int) { throw IOException("Broken sink") }
                    })
                }
            }
            test.get(5, TimeUnit.SECONDS)
            assertEquals(0L, stopped.count)
        } finally { executor.shutdownNow() }
    }
}
