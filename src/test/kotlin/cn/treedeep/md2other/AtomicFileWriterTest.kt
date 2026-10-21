package cn.treedeep.md2other

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AtomicFileWriterTest {
    @Test
    fun `replaces target after producer succeeds and removes temp file`() {
        val directory = Files.createTempDirectory("md2other-write")
        val target = directory.resolve("result.pdf")
        Files.writeString(target, "old")

        AtomicFileWriter.write(target) { temporary ->
            Files.writeString(temporary, "new")
        }

        assertEquals("new", Files.readString(target))
        assertFalse(Files.list(directory).use { files ->
            files.anyMatch { it.fileName.toString().startsWith(".result.pdf") }
        })
    }

    @Test
    fun `preserves existing target when producer fails`() {
        val directory = Files.createTempDirectory("md2other-write-failure")
        val target = directory.resolve("result.pdf")
        Files.writeString(target, "old")

        runCatching {
            AtomicFileWriter.write(target) { error("render failed") }
        }

        assertEquals("old", Files.readString(target))
        assertTrue(Files.list(directory).use { files ->
            files.noneMatch { it.fileName.toString().startsWith(".result.pdf") }
        })
    }
}
