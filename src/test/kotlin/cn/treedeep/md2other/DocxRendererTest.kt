package cn.treedeep.md2other

import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class DocxRendererTest {
    @Test
    fun `renders Markdown HTML into a Word document with table code list and image`() {
        val directory = Files.createTempDirectory("md2other-docx")
        Files.write(directory.resolve("pixel.png"), ImageResolverTest.ONE_PIXEL_PNG)
        val markdown = """
            # Word 导出

            ## 结构化内容

            - 普通列表
            - [x] 已完成
            - [ ] 未完成

            > 引用内容

            | 项目 | 结果 |
            | --- | --- |
            | 表格 | 通过 |

            ```kotlin
            fun main() {
                println("hello")
            }
            ```

            ![像素](pixel.png)
        """.trimIndent()
        val target = directory.resolve("document.docx")

        val html = MarkdownHtmlRenderer().render(markdown)
        ImageResolver().resolve(html, directory).use { images ->
            val warnings = DocxRenderer().render(images.html, target)
            assertTrue(warnings.isEmpty())
        }

        val bytes = Files.readAllBytes(target)
        assertEquals("PK", bytes.copyOfRange(0, 2).toString(Charsets.US_ASCII))
        XWPFDocument(Files.newInputStream(target)).use { document ->
            val text = document.paragraphs.joinToString("\n") { it.text }
            assertTrue(text.contains("Word 导出"))
            assertTrue(text.contains("结构化内容"))
            assertTrue(text.contains("已完成"))
            assertTrue(text.contains("引用内容"))
            assertEquals(1, document.tables.size)
            assertTrue(document.tables.single().text.contains("表格"))
            assertTrue(document.allPictures.isNotEmpty())
        }
    }

    @Test
    fun `adds Word table of contents field and heading outline levels`() {
        val directory = Files.createTempDirectory("md2other-docx-toc")
        val target = directory.resolve("document.docx")
        val html = MarkdownHtmlRenderer().render(
            """
            # 第一章

            ## 第一节

            正文
            """.trimIndent(),
        )

        DocxRenderer().render(html, target, includeContents = true)

        XWPFDocument(Files.newInputStream(target)).use { document ->
            val xml = document.document.xmlText()
            assertTrue(xml.contains("TOC"))
            assertTrue(xml.contains("outlineLvl"))
            assertTrue(document.paragraphs.first().text.contains("目录"))
        }
    }

    @Test
    fun `embeds SVG images in Word documents`() {
        val directory = Files.createTempDirectory("md2other-docx-svg")
        Files.writeString(
            directory.resolve("icon.svg"),
            """
            <svg xmlns="http://www.w3.org/2000/svg" width="40" height="40" viewBox="0 0 40 40">
              <rect width="40" height="40" fill="#087CFA"/>
            </svg>
            """.trimIndent(),
        )
        val target = directory.resolve("document.docx")
        val html = MarkdownHtmlRenderer().render("![图标](icon.svg)")

        ImageResolver().resolve(html, directory).use { images ->
            val warnings = DocxRenderer().render(images.html, target)
            assertTrue(warnings.isEmpty())
        }

        XWPFDocument(Files.newInputStream(target)).use { document ->
            assertEquals(1, document.allPictures.size)
            assertEquals("svg", document.allPictures.single().suggestFileExtension())
        }
    }
}
