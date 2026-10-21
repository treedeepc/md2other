package cn.treedeep.md2other

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.jsoup.Jsoup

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
        assertTrue(html.contains("task-marker-checked"))
        assertTrue(html.contains("✓"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("font-family: \"Md2Other Sans\""))
    }

    @Test
    fun `renders task boxes without form controls`() {
        val html = renderer.render("- [ ] 未完成\n- [x] 已完成")

        assertTrue(html.contains("task-marker-unchecked"))
        assertTrue(html.contains("task-marker-checked"))
        assertFalse(html.contains("<input"))
    }

    @Test
    fun `highlights fenced code by language`() {
        val html = renderer.render(
            """
            ```kotlin
            fun main() {
                val name = "demo" // comment
            }
            ```
            """.trimIndent(),
        )

        assertTrue(html.contains("code-keyword\">fun"))
        assertTrue(html.contains("code-keyword\">val"))
        assertTrue(html.contains("code-string\">\"demo\""))
        assertTrue(html.contains("code-comment\">// comment"))
        assertTrue(html.contains("code-function\">main"))
    }

    @Test
    fun `highlights JSON keys and shell commands`() {
        val html = renderer.render(
            """
            ```json
            {"name": "Md2Other"}
            ```

            ```bash
            ./gradlew check
            ```
            """.trimIndent(),
        )

        assertTrue(html.contains("code-key\">\"name\""))
        assertTrue(html.contains("code-keyword\">gradlew"))
    }

    @Test
    fun `does not treat uppercase constants as types`() {
        val html = renderer.render(
            """
            ```kotlin
            val MAX_SIZE = 10
            val user: User? = null
            ```
            """.trimIndent(),
        )

        assertFalse(html.contains("code-type\">MAX_SIZE"))
        assertTrue(html.contains("code-type\">User"))
    }

    @Test
    fun `preserves and styles Markdown and explicit horizontal rules`() {
        val html = renderer.render(
            """
            # 第一节

            ---

            <hr class="custom">

            # 第二节
            """.trimIndent(),
        )
        val document = Jsoup.parse(html)

        assertEquals(2, document.select("hr").size)
        assertEquals(1, document.select("hr.explicit-hr").size)
        assertTrue(document.text().contains("第一节"))
        assertTrue(document.text().contains("第二节"))
    }
}
