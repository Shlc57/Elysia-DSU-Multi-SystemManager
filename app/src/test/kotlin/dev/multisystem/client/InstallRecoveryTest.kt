package dev.multisystem.client

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class InstallRecoveryTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun onlyUnwrittenMatchingUserdataCanBeReusedWithoutDeletingAnything() {
        val roots = fixture()
        val userdata = File(roots.first, "userdata_gsi.img.0000")
        assertEquals(0, preflight(roots, 4096))
        assertTrue(File(roots.first, ".elysia-installing").isFile)
        assertEquals(4096L, userdata.length())
        assertEquals(9, preflight(roots, 8192))
        assertEquals(4096L, userdata.length())
    }

    @Test fun completeSlotsAndAnyExistingSystemPartitionAreNeverReused() {
        val roots = fixture()
        File(roots.second, "complete").writeText("OK")
        assertEquals(9, preflight(roots, 4096))
        File(roots.second, "complete").delete()
        File(roots.first, "system_ext_gsi.img").writeBytes(byteArrayOf(42))
        assertEquals(9, preflight(roots, 4096))
        assertEquals(42, File(roots.first, "system_ext_gsi.img").readBytes().single().toInt())
    }

    @Test fun unmarkedForeignDirectoriesAndSymlinksAreNeverReused() {
        val roots = fixture()
        File(roots.first, ".elysia-installing").delete()
        assertEquals(9, preflight(roots, 4096))
        File(roots.first, ".elysia-installing").createNewFile()
        File(roots.first, "userdata_gsi.img.0000").delete()
        val outside = temporary.newFile().apply { writeBytes(ByteArray(4096) { 42 }) }
        java.nio.file.Files.createSymbolicLink(File(roots.first, "userdata_gsi.img.0000").toPath(), outside.toPath())
        assertEquals(9, preflight(roots, 4096))
        assertEquals(4096L, outside.length())
    }

    @Test fun stalePropertyCanBeClearedOnlyWithoutAnExistingDeviceOrStatusRecord() {
        val directory = temporary.newFolder()
        val marker = File(directory, "cleared")
        val mapper = File(directory, "mapper").apply { mkdirs() }
        val sys = File(directory, "sys").apply { mkdirs() }
        val metadata = File(directory, "metadata").apply { mkdirs() }
        val prefix = "getprop() { case \"\$1\" in ro.gsid.image_running) echo 0;; gsid.mapped_image.system_gsi) echo /dev/block/dm-18;; esac; }; " +
            "pidof() { :; }; setprop() { echo \"\$1\" >> '${marker.path}'; }; "
        val script = prefix + MultiSystemBackend.buildStaleMappingCleanupScript()
            .replace("/dev/block/mapper", mapper.path)
            .replace("/sys/block", sys.path)
            .replace("/metadata/gsi/dsu", metadata.path)
        File(mapper, "system_gsi").createNewFile()
        assertEquals(12, run(script))
        assertFalse(marker.exists())
        File(mapper, "system_gsi").delete()
        val slot = File(metadata, "another_slot").apply { mkdirs() }
        File(slot, "system_gsi.status").writeText("dm:system_gsi")
        assertEquals(12, run(script))
        assertFalse(marker.exists())
        File(slot, "system_gsi.status").delete()
        assertEquals(0, run(script))
        assertEquals("gsid.mapped_image.system_gsi", marker.readText().trim())
    }

    private fun fixture(): Pair<File, File> {
        val root = temporary.newFolder()
        val data = File(root, "data/测试").apply { mkdirs() }
        val metadata = File(root, "metadata/测试").apply { mkdirs() }
        File(data, ".elysia-installing").createNewFile()
        File(metadata, "install_dir").writeText("${data.path}/")
        File(data, "userdata_gsi.img.0000").writeBytes(ByteArray(4096))
        return data to metadata
    }

    private fun preflight(roots: Pair<File, File>, size: Long): Int {
        val script = "gsi_tool() { :; }; " + MultiSystemBackend.buildInstallPreflightScript("测试", size)
            .replace("/data/gsi/dsu", roots.first.parentFile!!.path)
            .replace("/metadata/gsi/dsu", roots.second.parentFile!!.path)
        return run(script)
    }

    private fun run(script: String): Int {
        val process = ProcessBuilder("sh", "-c", script).redirectErrorStream(true).start()
        process.outputStream.close()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(output, process.waitFor(5, TimeUnit.SECONDS))
        return process.exitValue()
    }
}
