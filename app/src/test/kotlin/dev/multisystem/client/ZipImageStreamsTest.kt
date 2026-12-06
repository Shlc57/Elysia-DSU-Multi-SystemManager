package dev.multisystem.client

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.Random
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipImageStreamsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun largeBufferReturnsLargeBlocksAndReopensEntryWithoutChangingItsBytes() {
        val bytes = ByteArray(4 * 1024 * 1024).also { Random(42).nextBytes(it) }
        withZip(bytes) { zip, entry ->
            ZipImageStreams.open(zip, entry).use { input ->
                val buffer = ByteArray(1024 * 1024)
                val count = input.read(buffer)
                assertTrue("Decoder must not fragment output at 512 compressed bytes", count > 64 * 1024)
                assertArrayEquals(bytes.copyOf(count), buffer.copyOf(count))
            }
            ZipImageStreams.open(zip, entry).use { assertArrayEquals(bytes, it.readBytes()) }
        }
    }

    @Test fun deflatedStoredEmptyAndHighlyCompressibleEntriesRetainCrcChecks() {
        listOf(ByteArray(0), ByteArray(2 * 1024 * 1024), ByteArray(2 * 1024 * 1024).also { Random(7).nextBytes(it) })
            .forEach { bytes ->
                listOf(ZipEntry.DEFLATED, ZipEntry.STORED).forEach { method ->
                    withZip(bytes, method) { zip, entry ->
                        ZipImageStreams.open(zip, entry).use { assertArrayEquals(bytes, it.readBytes()) }
                        entry.crc = entry.crc xor 1L
                        assertThrows(IOException::class.java) {
                            ZipImageStreams.open(zip, entry).use { it.readBytes() }
                        }
                    }
                }
            }
    }

    @Test fun wrongDeclaredLengthAndTruncatedCompressedDataAreRejected() {
        val bytes = ByteArray(1024 * 1024).also { Random(12).nextBytes(it) }
        withZip(bytes) { zip, entry ->
            entry.size = bytes.size + 512L
            assertThrows(IOException::class.java) { ZipImageStreams.open(zip, entry).use { it.readBytes() } }
            entry.size = bytes.size.toLong()
            entry.compressedSize /= 2
            assertThrows(IOException::class.java) { ZipImageStreams.open(zip, entry).use { it.readBytes() } }
        }
    }

    private fun withZip(bytes: ByteArray, method: Int = ZipEntry.DEFLATED, action: (ZipFile, ZipArchiveEntry) -> Unit) {
        val file = temporary.newFile()
        ZipOutputStream(file.outputStream()).use { output ->
            val entry = ZipEntry("system.img").apply {
                this.method = method
                if (method == ZipEntry.STORED) {
                    size = bytes.size.toLong(); compressedSize = size
                    crc = CRC32().apply { update(bytes) }.value
                }
            }
            output.putNextEntry(entry); output.write(bytes); output.closeEntry()
        }
        ZipFile.builder().setFile(file).get().use { zip -> action(zip, zip.getEntry("system.img")) }
    }
}
