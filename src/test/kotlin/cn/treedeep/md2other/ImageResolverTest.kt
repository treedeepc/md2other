package cn.treedeep.md2other

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class ImageResolverTest {
    @Test
    fun `resolves a relative image to a file URI`() {
        val directory = Files.createTempDirectory("md2other-local")
        Files.createDirectories(directory.resolve("images"))
        Files.write(directory.resolve("images/pixel.png"), ONE_PIXEL_PNG)
        val html = """<html><body><img src="images/pixel.png" alt="pixel"/></body></html>"""

        ImageResolver().resolve(html, directory).use { result ->
            assertTrue(result.html.contains("file:"))
            assertTrue(result.warnings.isEmpty())
        }
    }

    @Test
    fun `missing image becomes a visible warning without aborting`() {
        val directory = Files.createTempDirectory("md2other-missing")
        val html = """<html><body><img src="missing.png" alt="流程图"/></body></html>"""

        ImageResolver().resolve(html, directory).use { result ->
            assertEquals(1, result.warnings.size)
            assertFalse(result.html.contains("src=\"missing.png\""))
            assertTrue(result.html.contains("Image unavailable"))
            assertTrue(result.html.contains("流程图"))
            assertTrue(result.html.contains("missing.png"))
        }
    }

    @Test
    fun `decodes a percent-encoded relative image path`() {
        val directory = Files.createTempDirectory("md2other-encoded")
        Files.write(directory.resolve("按钮 图.png"), ONE_PIXEL_PNG)
        val html = """
            <html><body><img src="%E6%8C%89%E9%92%AE%20%E5%9B%BE.png"/></body></html>
        """.trimIndent()

        ImageResolver().resolve(html, directory).use { result ->
            assertTrue(result.warnings.isEmpty())
            assertTrue(result.html.contains("file:"))
        }
    }

    companion object {
        val ONE_PIXEL_PNG: ByteArray = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        )
    }
}
