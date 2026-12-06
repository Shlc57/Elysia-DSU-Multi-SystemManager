package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class SeekableImageTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun independentStreamsReuseOneHandleAfterTheOriginalPathIsRemoved() {
        val bytes = ByteArray(4096) { (it % 251).toByte() }
        val file = temporary.newFile().apply { writeBytes(bytes) }
        SeekableImage.open(file).use { source ->
            assertTrue(file.delete())
            source.openStream().use { first ->
                assertEquals(bytes[0].toInt() and 255, first.read())
                source.openStream().use { second -> assertArrayEquals(bytes, second.readBytes()) }
                assertArrayEquals(bytes.drop(1).toByteArray(), first.readBytes())
            }
            val inspected = ImageSource.inspect("system.img", source.sizeBytes, source::openStream)
            val output = java.io.ByteArrayOutputStream()
            inspected.writeTo(output)
            assertArrayEquals(bytes, output.toByteArray())
        }
    }

    @Test fun closingOneArchiveViewDoesNotCloseTheSharedDescriptor() {
        val file = temporary.newFile().apply { writeBytes(ByteArray(512) { 42 }) }
        SeekableImage.open(file).use { source ->
            source.archiveChannel().close()
            assertEquals(42, source.openStream().read())
        }
    }

    @Test fun closingTheOwnerInvalidatesAllReaders() {
        val file = temporary.newFile().apply { writeBytes(ByteArray(512)) }
        val source = SeekableImage.open(file)
        val stream = source.openStream()
        val archive = source.archiveChannel()
        source.close()
        assertFalse(archive.isOpen)
        assertThrows(IOException::class.java) { stream.read() }
    }
}
