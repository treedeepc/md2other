package cn.treedeep.md2other

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination
import org.apache.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PdfRendererTest {
    @Test
    fun `renders Chinese table and code into a valid PDF`() {
        val html = MarkdownHtmlRenderer().render(
            """
            # 佩嘉蓝牙按键协议

            ## 按钮值

            ---

            <hr class="custom">

            | Value | 业务含义 |
            | --- | --- |
            | 0x01 | 按下 |
            | 0x02 | 松开 |

            - 是 UI 入口和转换实现之间的协调层。
            - 优先读取打开文档的最新内容。
            - 注册到 `ProjectViewPopupMenu` 和 `EditorPopupMenu`。
            - 从 `CommonDataKeys.VIRTUAL_FILE` 获取编辑器文件。
            - 在后台线程执行 `update` 和 `actionPerformed` 中的非 UI 工作。

            ```text
            01 02 01 10 按下"下一条"
            ```
            """.trimIndent(),
        )
        val target = Files.createTempFile("md2other-pdf-", ".pdf")

        PdfRenderer().render(html, target)

        val header = Files.readAllBytes(target).copyOfRange(0, 4).toString(Charsets.US_ASCII)
        assertEquals("%PDF", header)
        PDDocument.load(target.toFile()).use { document ->
            assertTrue(document.numberOfPages >= 1)
            val text = PDFTextStripper().getText(document)
            assertTrue(text.contains("佩嘉蓝牙按键协议"))
            assertTrue(text.contains("按钮值"))
            assertTrue(text.contains("0x01"))
            assertTrue(text.contains("0x02"))
            assertTrue(text.contains("ProjectViewPopupMenu"))
            assertTrue(text.contains("CommonDataKeys.VIRTUAL_FILE"))
        }
    }

    @Test
    fun `adds nested PDF bookmarks from headings`() {
        val markdown = "# 一级标题\n\n" +
            "正文段落。\n\n".repeat(80) +
            "## 二级标题\n\n### 三级标题\n"
        val html = MarkdownHtmlRenderer().render(
            markdown,
            includeBookmarks = true,
        )
        assertTrue(html.contains("<bookmarks>"))
        val target = Files.createTempFile("md2other-bookmarks-", ".pdf")

        PdfRenderer().render(html, target)

        PDDocument.load(target.toFile()).use { document ->
            val outline = document.documentCatalog.documentOutline
            assertNotNull(outline)
            val roots = outline.children().toList()
            assertEquals(listOf("一级标题"), roots.map { it.title })
            assertEquals(listOf("二级标题"), roots.single().children().toList().map { it.title })
            assertEquals(
                listOf("三级标题"),
                roots.single().children().single().children().toList().map { it.title },
            )
            val rootDestination = roots.single().destination as PDPageXYZDestination
            val childDestination = roots.single().children().single().destination as PDPageXYZDestination
            assertTrue(document.pages.indexOf(childDestination.page) > document.pages.indexOf(rootDestination.page))
        }
    }
}
