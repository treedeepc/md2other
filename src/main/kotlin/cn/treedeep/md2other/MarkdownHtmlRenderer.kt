package cn.treedeep.md2other

import com.vladsch.flexmark.ext.autolink.AutolinkExtension
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension
import com.vladsch.flexmark.ext.tables.TablesExtension
import com.vladsch.flexmark.html.HtmlRenderer
import com.vladsch.flexmark.parser.Parser
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities

/**
 * Markdown 到可打印 HTML 的统一渲染入口。
 *
 * 在 Flexmark 输出基础上补充任务列表、代码高亮、表格斑马纹、显式分隔线和 PDF 书签结构。
 */
class MarkdownHtmlRenderer {
    private val codeHighlighter = CodeHighlighter()
    private val extensions = listOf(
        AutolinkExtension.create(),
        StrikethroughExtension.create(),
        TablesExtension.create(),
        TaskListExtension.create(),
    )
    private val parser = Parser.builder().extensions(extensions).build()
    private val renderer = HtmlRenderer.builder()
        .escapeHtml(true)
        .extensions(extensions)
        .build()

    fun render(markdown: String): String = render(markdown, includeBookmarks = false)

    fun render(markdown: String, includeBookmarks: Boolean): String {
        // Flexmark 会把独立 `<hr>` 当作普通段落；先用占位符保护，渲染后再恢复成真正节点。
        val protectedMarkdown = protectExplicitHorizontalRules(markdown)
        val markdownDocument = parser.parse(protectedMarkdown.content)
        var body = renderer.render(markdownDocument)
        protectedMarkdown.explicitRules.forEach { (token, html) ->
            body = body.replace("<p>$token</p>", html)
            body = body.replace(token, html)
        }
        val printable = normalizePrintableHtml(body, includeBookmarks)
        return """
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head>
              <meta charset="UTF-8"/>
              <style>${loadCss()}</style>
            </head>
            <body>
              <article class="markdown-body">${printable.content}</article>
              ${printable.outline}
            </body>
            </html>
        """.trimIndent()
    }

    private fun normalizePrintableHtml(body: String, includeBookmarks: Boolean): PrintableHtml {
        // Jsoup 阶段统一处理三种导出器都需要的基础视觉结构。
        val document = Jsoup.parseBodyFragment(body)
        val outline = if (includeBookmarks) addBookmarks(document) else ""
        document.select("input[type=checkbox]").forEach { input ->
            val checked = input.hasAttr("checked")
            val marker = Element("span")
                .addClass("task-marker")
                .addClass(if (checked) "task-marker-checked" else "task-marker-unchecked")
            if (checked) {
                marker.text("✓")
            }
            input.replaceWith(marker)
        }
        document.select("pre > code").forEach { block ->
            // 高亮器只处理带 language-* 标记的代码块，未知语言保持纯文本。
            val language = block.classNames()
                .firstOrNull { it.startsWith("language-") }
                ?.removePrefix("language-")
                ?: return@forEach
            block.html(codeHighlighter.highlight(block.wholeText(), language))
        }
        document.select("table tbody tr").forEachIndexed { index, row ->
            if (index % 2 == 1) {
                row.select("td").addClass("table-cell-alt")
            }
        }
        document.outputSettings()
            .syntax(Document.OutputSettings.Syntax.xml)
            .escapeMode(Entities.EscapeMode.xhtml)
            .charset(Charsets.UTF_8)
        return PrintableHtml(document.body().html(), outline)
    }

    private fun addBookmarks(document: Document): String {
        // 用栈把标题序列转换为层级书签，供 PDF 大纲直接消费。
        val headings = document.select("h1, h2, h3, h4, h5, h6")
        if (headings.isEmpty()) return ""

        val roots = mutableListOf<BookmarkNode>()
        val stack = mutableListOf<BookmarkNode>()
        headings.forEachIndexed { index, heading ->
            val level = heading.tagName().removePrefix("h").toInt()
            val id = "md2other-heading-${index + 1}"
            val href = "#$id"
            heading.attr("id", id)
            val node = BookmarkNode(heading.text().ifBlank { "Heading ${index + 1}" }, href)

            while (stack.size >= level) stack.removeLast()
            if (stack.isEmpty()) roots += node else stack.last().children += node
            stack += node
        }

        val bookmarks = Element("bookmarks")
        roots.forEach { appendBookmark(bookmarks, it) }
        return bookmarks.outerHtml()
    }

    private fun protectExplicitHorizontalRules(markdown: String): ProtectedMarkdown {
        // 代码围栏内的 `---` 或 `<hr>` 是代码内容，不能被误识别为文档分隔线。
        val explicitRules = linkedMapOf<String, String>()
        var fence: String? = null
        val lines = markdown.lineSequence().mapIndexed { index, line ->
            val trimmed = line.trim()
            val candidateFence = when {
                trimmed.startsWith("```") -> "```"
                trimmed.startsWith("~~~") -> "~~~"
                else -> null
            }
            if (fence != null) {
                if (candidateFence == fence) fence = null
                return@mapIndexed line
            }
            if (candidateFence != null) {
                fence = candidateFence
                return@mapIndexed line
            }
            if (EXPLICIT_HR.matches(line)) {
                val token = "MD2OTHER_EXPLICIT_HR_$index"
                explicitRules[token] = """<hr class="explicit-hr"/>"""
                token
            } else {
                line
            }
        }.toList()
        return ProtectedMarkdown(lines.joinToString("\n"), explicitRules)
    }

    private fun appendBookmark(parent: Element, node: BookmarkNode) {
        val bookmark = parent.appendElement("bookmark")
            .attr("name", node.name)
            .attr("href", node.href)
        node.children.forEach { appendBookmark(bookmark, it) }
    }

    private data class PrintableHtml(val content: String, val outline: String)

    private data class ProtectedMarkdown(
        val content: String,
        val explicitRules: Map<String, String>,
    )

    private data class BookmarkNode(
        val name: String,
        val href: String,
        val children: MutableList<BookmarkNode> = mutableListOf(),
    )

    private fun loadCss(): String =
        checkNotNull(javaClass.getResource("/pdf/pdf.css")) {
            "Missing /pdf/pdf.css"
        }.readText()

    private companion object {
        val EXPLICIT_HR = Regex("""^\s*<hr(?:\s+[^<>]*)?/?>\s*$""", RegexOption.IGNORE_CASE)
    }
}
