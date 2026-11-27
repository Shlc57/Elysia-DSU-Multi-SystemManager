package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class StreamingImageCacheTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun completeCacheContainsExactSourceBytesAndHasNoRemainingBudget() {
        val bytes = ByteArray(1024 * 1024) { (it % 251).toByte() }
        val source = ImageSource.rawPartition(bytes.size.toLong()) { ByteArrayInputStream(bytes) }
        StreamingImageCache(source, temporary.newFolder(), null).use { cache ->
            cache.verifyComplete()
            assertEquals(0L, cache.pendingBytes())
            assertArrayEquals(bytes, cache.file.readBytes())
            assertThrows(IOException::class.java) { cache.await(bytes.size.toLong(), 1) }
        }
    }

    @Test fun producerVerificationFailureIsPropagatedEvenIfTheRequestedBytesExist() {
        val source = ImageSource.rawPartition(4096) { ByteArrayInputStream(ByteArray(4096)) }
            .withVerification { throw IOException("Source checksum mismatch") }
        StreamingImageCache(source, temporary.newFolder(), null).use { cache ->
            assertThrows(IOException::class.java) { cache.verifyComplete() }
            assertThrows(IOException::class.java) { cache.await(0, 512) }
        }
    }

    @Test fun closingCacheInterruptsDecoderAndReleasesWaitingPartitionReaders() {
        val blocked = CountDownLatch(1)
        val source = ImageSource.rawPartition(8192) {
            object : InputStream() {
                var sent = 0
                override fun read(): Int = throw UnsupportedOperationException()
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (sent >= 4096) {
                        blocked.countDown()
                        CountDownLatch(1).await()
                    }
                    val count = minOf(length, 4096 - sent)
                    buffer.fill(0, offset, offset + count)
                    sent += count
                    return count
                }
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val cache = StreamingImageCache(source, temporary.newFolder(), null)
        try {
            assertTrue(blocked.await(3, TimeUnit.SECONDS))
            cache.await(0, 4096)
            assertEquals(4096L, cache.pendingBytes())
            val waiting = executor.submit { cache.await(4096, 4096) }
            cache.close()
            val failure = assertThrows(ExecutionException::class.java) { waiting.get(3, TimeUnit.SECONDS) }
            assertTrue(failure.cause is IOException)
        } finally {
            cache.close()
            executor.shutdownNow()
        }
    }
}
