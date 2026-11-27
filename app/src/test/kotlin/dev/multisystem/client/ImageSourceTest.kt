package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.GZIPOutputStream

class ImageSourceTest {
    private fun source(bytes: ByteArray, name: String = "system.img", declaredSize: Long = bytes.size.toLong()) =
        ImageSource.inspect(name, declaredSize) { ByteArrayInputStream(bytes) }

    private fun write(image: ImageSource) = ByteArrayOutputStream().also { image.writeTo(it) }.toByteArray()

    @Test fun rawImageIsInspectedWithoutReadingItsWholeBody() {
        var read = 0L
        val bytes = 12L * 1024 * 1024 * 1024
        val image = ImageSource.inspect("system.img", bytes) {
            object : InputStream() {
                override fun read(): Int { read++; return 0 }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    buffer.fill(0, offset, offset + length)
                    read += length
                    return length
                }
            }
        }
        assertEquals(bytes, image.sizeBytes)
        assertTrue("Only the header buffer should be read", read <= 64 * 1024)
    }

    @Test fun rawBytesAreStreamedUnchangedAndCanBeReopened() {
        val bytes = ByteArray(4096) { (it % 251).toByte() }
        val image = source(bytes)
        assertArrayEquals(bytes, write(image))
        assertArrayEquals(bytes, write(image))
    }

    @Test fun sparseRawFillAndZeroChunksStreamWithTheirChecksum() {
        val raw = ByteArray(512) { (it % 127).toByte() }
        val fill = ByteArray(512) { byteArrayOf(1, 2, 3, 4)[it % 4] }
        val expected = raw + fill + ByteArray(512)
        val encoded = sparse(expected, raw)
        val image = source(encoded)
        assertEquals(expected.size.toLong(), image.sizeBytes)
        assertArrayEquals(expected, write(image))
    }

    @Test fun sparseGzipKnowsItsExpandedSizeWithoutFullDecompression() {
        val expected = ByteArray(512) + ByteArray(512) { byteArrayOf(1, 2, 3, 4)[it % 4] } + ByteArray(512)
        val gzip = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(sparse(expected, ByteArray(512))) }
        }.toByteArray()
        assertArrayEquals(expected, write(source(gzip, "system.img.gz")))
    }

    @Test fun rawGzipRequestsCompatibilityStagingInsteadOfGuessingTheSize() {
        val gzip = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(ByteArray(512)) }
        }.toByteArray()
        assertThrows(ImageSource.UnknownSizeException::class.java) { source(gzip, "system.img.gz") }
    }

    @Test fun truncatedAndOversizedStreamsFailDuringWriting() {
        assertThrows(IOException::class.java) { write(source(ByteArray(512), declaredSize = 1024)) }
        assertThrows(IOException::class.java) { write(source(ByteArray(1024), declaredSize = 512)) }
    }

    @Test fun corruptSparseChecksumsAndTrailingDataAreRejected() {
        val expected = ByteArray(512) + ByteArray(512) { byteArrayOf(1, 2, 3, 4)[it % 4] } + ByteArray(512)
        val valid = sparse(expected, ByteArray(512))
        val corrupt = valid.copyOf().also { it[28 + 12] = 1 }
        assertThrows(IOException::class.java) { write(source(corrupt)) }
        assertThrows(IOException::class.java) { write(source(valid + byteArrayOf(1))) }
    }

    @Test fun zipEntryCrcAndLengthAreVerifiedAtEofWhileInspectionStaysLazy() {
        val bytes = ByteArray(256 * 1024)
        val crc = CRC32().apply { update(bytes) }.value
        val valid = ImageSource.inspect("system.img", bytes.size.toLong()) {
            ImageSource.checkedZip(ByteArrayInputStream(bytes), bytes.size.toLong(), crc)
        }
        assertArrayEquals(bytes, write(valid))
        val corrupt = ImageSource.inspect("system.img", bytes.size.toLong()) {
            ImageSource.checkedZip(ByteArrayInputStream(bytes), bytes.size.toLong(), crc xor 1)
        }
        assertThrows(IOException::class.java) { write(corrupt) }
        val short = ImageSource.inspect("system.img", bytes.size.toLong()) {
            ImageSource.checkedZip(ByteArrayInputStream(bytes), bytes.size + 1L, crc)
        }
        assertThrows(IOException::class.java) { write(short) }
    }

    @Test fun zipCrcIsVerifiedEvenWhenTheDecoderDoesNotRequestUnderlyingEof() {
        val bytes = ByteArray(512)
        ImageSource.checkedZip(ByteArrayInputStream(bytes), bytes.size.toLong(), 123).use { input ->
            assertThrows(IOException::class.java) { input.read(bytes) }
        }
    }

    @Test fun partitionWriterReportsActualBytesAndRejectsIncompleteInput() {
        val image = source(ByteArray(4096))
        val reported = mutableListOf<Long>()
        CommandRunner.writeCounted(image::writeTo, OutputStream.nullOutputStream(), image.sizeBytes) { sent, _ -> reported += sent }
        assertEquals(4096L, reported.last())
        assertThrows(IOException::class.java) {
            CommandRunner.writeCounted({ it.write(ByteArray(512)) }, OutputStream.nullOutputStream(), 1024, null)
        }
        assertThrows(IOException::class.java) {
            CommandRunner.writeCounted({ it.write(ByteArray(1024)) }, OutputStream.nullOutputStream(), 512, null)
        }
    }

    private fun sparse(expected: ByteArray, raw: ByteArray): ByteArray {
        val crc = CRC32().apply { update(expected) }.value
        return ByteBuffer.allocate(28 + 12 + 512 + 12 + 4 + 12 + 12 + 4).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0xed26ff3a.toInt()); putShort(1); putShort(0); putShort(28); putShort(12)
            putInt(512); putInt(3); putInt(4); putInt(crc.toInt())
            putShort(0xcac1.toShort()); putShort(0); putInt(1); putInt(524); put(raw)
            putShort(0xcac2.toShort()); putShort(0); putInt(1); putInt(16); put(byteArrayOf(1, 2, 3, 4))
            putShort(0xcac3.toShort()); putShort(0); putInt(1); putInt(12)
            putShort(0xcac4.toShort()); putShort(0); putInt(0); putInt(16); putInt(crc.toInt())
        }.array()
    }
}
