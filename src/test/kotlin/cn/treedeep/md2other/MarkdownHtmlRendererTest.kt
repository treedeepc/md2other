package cn.treedeep.md2other

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownHtmlRendererTest {
    private val renderer = MarkdownHtmlRenderer()

    @Test
    fun `renders GFM extensions and escapes raw HTML`() {
        val html = renderer.render(
            """
            ## 按钮值

            | Value | 业务含义 |
            | --- | --- |
            | 0x01 | 按下 |
            | 0x02 | 松开 |

            - [x] 已完成

            <script>alert('x')</script>
            """.trimIndent(),
        )

        assertTrue(html.contains("<h2>按钮值</h2>"))
        assertTrue(html.contains("<table>"))
        assertTrue(html.contains("table-cell-alt"))
        assertTrue(html.contains("☑"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("font-family: \"Md2Other Sans\""))
    }

    @Test
    fun `renders task boxes without form controls`() {
        val html = renderer.render("- [ ] 未完成\n- [x] 已完成")

        assertTrue(html.contains("☐"))
        assertTrue(html.contains("☑"))
        assertFalse(html.contains("<input"))
    }
}
