package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RomImageImporterTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun zipPreparationCreatesNoFullArchiveOrPartitionCopies() {
        val archive = zip("images/vendor.img" to ByteArray(1024), "images/system.img" to ByteArray(4 * 1024 * 1024))
        val staging = temporary.newFolder()
        RomImageImporter.extractZip(archive, staging, null).use { rom ->
            MultiSystemBackend.validatePartitionImages(rom.partitions)
            assertEquals(listOf("system", "vendor"), rom.partitions.map { it.partition })
            assertEquals(4L * 1024 * 1024 + 1024, rom.totalBytes)
            assertTrue(staging.listFiles()!!.isEmpty())
            rom.partitions.forEach { it.image.writeTo(OutputStream.nullOutputStream()) }
            assertTrue(staging.listFiles()!!.isEmpty())
        }
    }

    @Test fun grantedZipHandleWorksWhenTheArchivePathCannotBeReopened() {
        val payload = ByteArray(512 * 1024) { (it % 127).toByte() }
        val archive = zip("system.img" to payload)
        val source = SeekableImage.open(archive)
        val staging = temporary.newFolder()
        try {
            assertTrue(archive.delete())
            RomImageImporter.fromSeekable(source, "rom.zip", staging, null).use { rom ->
                assertTrue(staging.listFiles()!!.isEmpty())
                val output = ByteArrayOutputStream()
                rom.partitions.first().image.writeTo(output)
                assertArrayEquals(payload, output.toByteArray())
            }
            assertThrows(IOException::class.java) { source.openStream().read() }
        } finally { source.close() }
    }

    @Test fun grantedRawSuperHandleReadsExtentsWithoutReopeningItsPath() {
        val payload = ByteArray(4096) { (it % 127).toByte() }
        val file = temporary.newFile().apply { writeBytes(superFixture(payload)) }
        val source = SeekableImage.open(file)
        val staging = temporary.newFolder()
        try {
            assertTrue(file.delete())
            RomImageImporter.fromSeekable(source, "super.img", staging, null).use { rom ->
                assertTrue(staging.listFiles()!!.isEmpty())
                val output = ByteArrayOutputStream()
                rom.partitions.first().image.writeTo(output)
                assertArrayEquals(payload, output.toByteArray())
            }
        } finally { source.close() }
    }

    @Test fun rejectsUnsafeZipPathsDuplicatePartitionsAndMixedSuperBeforeWriting() {
        listOf(
            arrayOf("../system.img" to ByteArray(512)),
            arrayOf("system_a.img" to ByteArray(512), "system_b.img" to ByteArray(512)),
            arrayOf("system.img" to ByteArray(512), "super.img" to ByteArray(512)),
        ).forEach { entries ->
            assertThrows(IOException::class.java) {
                RomImageImporter.extractZip(zip(*entries), temporary.newFolder(), null).close()
            }
        }
    }

    @Test fun corruptZipDataCannotBeReportedAsASuccessfulPartition() {
        val archive = temporary.newFile()
        val image = ByteArray(256 * 1024)
        val crc = CRC32().apply { update(image) }.value
        ZipOutputStream(archive.outputStream()).use { output ->
            val entry = ZipEntry("system.img").apply {
                method = ZipEntry.STORED; size = image.size.toLong(); compressedSize = size; this.crc = crc
            }
            output.putNextEntry(entry); output.write(image); output.closeEntry()
        }
        // Corrupt a stored byte after its local header without changing directory CRC metadata.
        val encoded = archive.readBytes()
        encoded[30 + "system.img".length + 128 * 1024] = 1
        archive.writeBytes(encoded)
        RomImageImporter.extractZip(archive, temporary.newFolder(), null).use { rom ->
            assertThrows(IOException::class.java) { rom.partitions.first().image.writeTo(ByteArrayOutputStream()) }
        }
    }

    @Test fun missingSystemIsRejectedBeforeBackendCreatesASlot() {
        RomImageImporter.extractZip(zip("vendor.img" to ByteArray(512)), temporary.newFolder(), null).use { rom ->
            assertThrows(IllegalArgumentException::class.java) { MultiSystemBackend.validatePartitionImages(rom.partitions) }
        }
    }

    @Test fun installCommandStreamsStdinWithoutAnIntermediateRootImage() {
        val command = MultiSystemBackend.buildInstallCommand("测试_2", "system", 4096, 1024L * 1024 * 1024)
        assertTrue(command.startsWith("set -o pipefail; cat | gsi_tool install "))
        assertTrue(command.contains("--gsi-size=4096"))
        assertTrue(command.contains("--partition-name 'system'"))
        assertTrue(command.endsWith("--no-reboot"))
        assertFalse(command.contains("/data/local/tmp"))
        assertFalse(command.contains("cat >"))
        assertThrows(IllegalArgumentException::class.java) {
            MultiSystemBackend.buildInstallCommand("safe; reboot", "system", 4096, 1024)
        }
    }

    @Test fun superPartitionsAreReadByExtentWithoutCreatingPerPartitionImages() {
        val payload = ByteArray(4096) { (it % 127).toByte() }
        val superImage = superFixture(payload)
        val staging = temporary.newFolder()
        RomImageImporter.fromStream(ByteArrayInputStream(superImage), "super.img", staging).use { rom ->
            assertEquals(listOf("system"), rom.partitions.map { it.partition })
            assertEquals(listOf("super-raw.img"), staging.listFiles()!!.map { it.name })
            val written = ByteArrayOutputStream()
            rom.partitions.first().image.writeTo(written)
            assertArrayEquals(payload, written.toByteArray())
        }
    }

    @Test fun superPlanAndPartitionDataAreAvailableBeforeTheContainerTailIsDecoded() {
        val payload = ByteArray(4096) { (it % 127).toByte() }
        val bytes = superFixture(payload)
        val tail = CountDownLatch(1)
        val dataWritten = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        val source = ImageSource.rawPartition(bytes.size.toLong()) {
            object : InputStream() {
                var position = 0
                override fun read(): Int = ByteArray(1).let { if (read(it) == -1) -1 else it[0].toInt() and 255 }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (position >= bytes.size) return -1
                    if (position >= 20480 && !tail.await(5, TimeUnit.SECONDS)) throw IOException("Test tail timed out")
                    val count = minOf(length, bytes.size - position, if (position < 20480) 20480 - position else bytes.size)
                    bytes.copyInto(buffer, offset, position, position + count)
                    position += count
                    return count
                }
            }
        }
        try {
            val plan = executor.submit<RomImageImporter.PreparedRom> {
                RomImageImporter.streamSuper(source, temporary.newFolder(), emptyList(), null)
            }
            plan.get(3, TimeUnit.SECONDS).use { rom ->
                assertTrue(rom.pendingTemporaryBytes() > 0)
                val output = object : ByteArrayOutputStream() {
                    override fun write(bytes: ByteArray, offset: Int, count: Int) {
                        super.write(bytes, offset, count)
                        if (size() == payload.size) dataWritten.countDown()
                    }
                }
                val writing = executor.submit { rom.partitions.first().image.writeTo(output) }
                assertTrue(dataWritten.await(3, TimeUnit.SECONDS))
                assertFalse("Final partition must wait for whole-container verification", writing.isDone)
                tail.countDown()
                writing.get(3, TimeUnit.SECONDS)
                assertArrayEquals(payload, output.toByteArray())
            }
        } finally {
            tail.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun superContainerVerificationFailureCannotCompleteTheFinalPartition() {
        val bytes = superFixture(ByteArray(4096))
        val source = ImageSource.rawPartition(bytes.size.toLong()) { ByteArrayInputStream(bytes) }
            .withVerification { throw IOException("Container CRC failed") }
        assertThrows(IOException::class.java) {
            RomImageImporter.streamSuper(source, temporary.newFolder(), emptyList(), null).use { rom ->
                rom.partitions.first().image.writeTo(OutputStream.nullOutputStream())
            }
        }
    }

    @Test fun zippedSuperUsesOneSharedCacheWithoutExtractedPartitionCopies() {
        val payload = ByteArray(4096) { (it % 127).toByte() }
        val staging = temporary.newFolder()
        RomImageImporter.extractZip(zip("super.img" to superFixture(payload)), staging, null).use { rom ->
            val files = staging.listFiles()!!
            assertEquals(1, files.size)
            assertTrue(files.single().name.startsWith("super-stream-"))
            val output = ByteArrayOutputStream()
            rom.partitions.first().image.writeTo(output)
            assertArrayEquals(payload, output.toByteArray())
            assertEquals(0L, rom.pendingTemporaryBytes())
        }
    }

    private fun superFixture(payload: ByteArray): ByteArray {
        val superImage = ByteArray(32768)
        val geometry = ByteBuffer.allocate(52).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x616c4467); putInt(52); position(40); putInt(512); putInt(1); putInt(4096)
        }.array()
        MessageDigest.getInstance("SHA-256").digest(geometry).copyInto(geometry, 8)
        geometry.copyInto(superImage, 4096)
        val tables = ByteBuffer.allocate(52 + 24).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("system_a".toByteArray()); position(40); putInt(0); putInt(1)
            position(52); putLong(8); putInt(0); putLong(32); putInt(0)
        }.array()
        val header = ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x414c5030); putShort(10); putShort(0); putInt(128)
            position(44); putInt(tables.size)
            put(MessageDigest.getInstance("SHA-256").digest(tables))
            position(80); putInt(0); putInt(1); putInt(52)
            putInt(52); putInt(1); putInt(24)
        }.array()
        MessageDigest.getInstance("SHA-256").digest(header).copyInto(header, 12)
        header.copyInto(superImage, 12288)
        tables.copyInto(superImage, 12288 + 128)
        payload.copyInto(superImage, 16384)
        return superImage
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): File = temporary.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { output ->
            entries.forEach { (name, bytes) ->
                output.putNextEntry(ZipEntry(name)); output.write(bytes); output.closeEntry()
            }
        }
    }
}
