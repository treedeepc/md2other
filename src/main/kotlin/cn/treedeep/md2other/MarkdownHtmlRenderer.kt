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

class MarkdownHtmlRenderer {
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

    fun render(markdown: String): String {
        val body = renderer.render(parser.parse(markdown))
        val printableBody = normalizePrintableHtml(body)
        return """
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head>
              <meta charset="UTF-8"/>
              <style>${loadCss()}</style>
            </head>
            <body><article class="markdown-body">$printableBody</article></body>
            </html>
        """.trimIndent()
    }

    private fun normalizePrintableHtml(body: String): String {
        val document = Jsoup.parseBodyFragment(body)
        document.select("input[type=checkbox]").forEach { input ->
            val marker = if (input.hasAttr("checked")) "☑" else "☐"
            input.replaceWith(
                Element("span")
                    .addClass("task-marker")
                    .text(marker),
            )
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
        return document.body().html()
    }

    private fun loadCss(): String =
        checkNotNull(javaClass.getResource("/pdf/pdf.css")) {
            "Missing /pdf/pdf.css"
        }.readText()
}
