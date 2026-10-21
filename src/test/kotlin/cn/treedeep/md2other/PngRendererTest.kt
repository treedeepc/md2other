package cn.treedeep.md2other

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import javax.imageio.ImageIO

class PngRendererTest {
    @Test
    fun `renders a 150 dpi long image`() {
        val markdown = buildString {
            appendLine("# PNG 长图")
            appendLine()
            appendLine("## 连续内容")
            repeat(90) { index ->
                appendLine()
                appendLine("第 ${index + 1} 段内容，用于验证长图高度不受 A4 分页限制。")
            }
        }
        val html = MarkdownHtmlRenderer().render(markdown)
        val target = Files.createTempFile("md2other-long-", ".png")

        PngRenderer().render(html, target, splitPages = false, dpi = 150f)

        assertEquals("PNG", pngHeader(target))
        ImageIO.read(target.toFile()).useImage { image ->
            assertTrue(image.width in 1238..1241)
            assertTrue(image.height > 1754)
        }
    }

    @Test
    fun `renders numbered 150 dpi page images in a unique directory`() {
        val markdown = buildString {
            appendLine("# 分页 PNG")
            repeat(140) { index ->
                appendLine()
                appendLine("第 ${index + 1} 段内容，用于验证分页输出。")
            }
        }
        val html = MarkdownHtmlRenderer().render(markdown)
        val outputDirectory = Files.createTempDirectory("md2other-pages-")
        val target = outputDirectory.resolve("sample.PNG")

        val files = PngRenderer().render(html, target, splitPages = true, dpi = 150f)

        assertTrue(files.size >= 2)
        assertEquals(outputDirectory.resolve("sample-png"), files.first().parent)
        assertEquals("sample-01.png", files.first().fileName.toString())
        files.forEach { file ->
            assertEquals("PNG", pngHeader(file))
            ImageIO.read(file.toFile()).useImage { image ->
                assertTrue(image.width in 1238..1241)
            }
        }
    }

    @Test
    fun `rejects a long image before allocating beyond the height limit`() {
        val markdown = buildString {
            repeat(20) { index ->
                appendLine("第 ${index + 1} 段内容。")
                appendLine()
            }
        }
        val html = MarkdownHtmlRenderer().render(markdown)
        val target = Files.createTempFile("md2other-too-tall-", ".png")
        val error = runCatching {
            PngRenderer().renderLongImage(html, target, dpi = 150f, maxHeightPixels = 100)
        }.exceptionOrNull()

        assertTrue(error?.message?.contains("Use Export Pages to PNG") == true)
        assertTrue(Files.size(target) == 0L)
    }

    @Test
    fun `uses a numbered directory when the page output already exists`() {
        val html = MarkdownHtmlRenderer().render("# 分页 PNG\n\n正文")
        val outputDirectory = Files.createTempDirectory("md2other-pages-existing-")
        val target = outputDirectory.resolve("sample.png")
        Files.createDirectories(outputDirectory.resolve("sample-png"))

        val files = PngRenderer().render(html, target, splitPages = true, dpi = 150f)

        assertEquals(outputDirectory.resolve("sample-png-2"), files.first().parent)
    }

    @Test
    fun `honors supported long image DPI values`() {
        val html = MarkdownHtmlRenderer().render("# DPI\n\n正文")
        listOf(
            72 to 590..600,
            200 to 1645..1660,
            300 to 2470..2490,
        ).forEach { (dpi, expectedWidth) ->
            val target = Files.createTempFile("md2other-dpi-$dpi-", ".png")
            PngRenderer().render(html, target, splitPages = false, dpi = dpi.toFloat())
            ImageIO.read(target.toFile()).useImage { image ->
                assertTrue("$dpi DPI width was ${image.width}", image.width in expectedWidth)
            }
        }
    }

    @Test
    fun `page export leaves only PNG files in the output directory`() {
        val html = MarkdownHtmlRenderer().render("# 分页\n\n正文")
        val outputDirectory = Files.createTempDirectory("md2other-pages-clean-")
        val files = PngRenderer().render(
            html,
            outputDirectory.resolve("clean.png"),
            splitPages = true,
            dpi = 150f,
        )

        assertEquals(files.size, Files.list(files.first().parent).use { paths ->
            paths.count().toInt()
        })
        assertTrue(files.all { it.fileName.toString().endsWith(".png") })
    }

    @Test
    fun `removes horizontal rules from PNG HTML only`() {
        val html = MarkdownHtmlRenderer().render("# 第一节\n\n---\n\n# 第二节")

        assertTrue(html.contains("<hr"))
        val pngHtml = PngRenderer().prepareHtml(html)
        assertTrue(!pngHtml.contains("<hr"))
        assertTrue(pngHtml.contains("第一节"))
        assertTrue(pngHtml.contains("第二节"))
    }

    private fun pngHeader(file: java.nio.file.Path): String =
        Files.readAllBytes(file).copyOfRange(1, 4).toString(Charsets.US_ASCII)

    private inline fun <T> T.useImage(block: (java.awt.image.BufferedImage) -> Unit) {
        try {
            block(this as java.awt.image.BufferedImage)
        } finally {
            (this as java.awt.image.BufferedImage).flush()
        }
    }
}
