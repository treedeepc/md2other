package cn.treedeep.md2other

import org.apache.poi.common.usermodel.PictureType
import org.apache.poi.util.Units
import org.apache.poi.xwpf.usermodel.LineSpacingRule
import org.apache.poi.xwpf.usermodel.ParagraphAlignment
import org.apache.poi.xwpf.usermodel.TableRowAlign
import org.apache.poi.xwpf.usermodel.UnderlinePatterns
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.xwpf.usermodel.XWPFParagraph
import org.apache.poi.xwpf.usermodel.XWPFRun
import org.apache.poi.xwpf.usermodel.XWPFTable
import org.apache.poi.xwpf.usermodel.XWPFTableCell
import org.apache.poi.xwpf.usermodel.XWPFRelation
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBorder
import java.io.ByteArrayInputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Base64
import javax.imageio.ImageIO
import java.math.BigInteger
import kotlin.math.min

/**
 * 将可打印 HTML 转换为 Word 文档。
 *
 * 负责段落、标题、列表、表格、代码块、链接和图片映射，并返回无法插入的资源警告。
 */
class DocxRenderer {
    fun render(html: String, target: Path): List<String> =
        render(html, target, includeContents = false)

    fun render(
        html: String,
        target: Path,
        includeContents: Boolean,
    ): List<String> {
        val warnings = mutableListOf<String>()
        XWPFDocument().use { document ->
            // HTML 渲染器统一把正文包在 article.markdown-body 中，Word 只消费这一部分。
            val root = Jsoup.parse(html)
                .selectFirst("article.markdown-body")
                ?: error("Missing printable Markdown body")
            DocxWriter(document, warnings, includeContents).write(root)
            Files.newOutputStream(target).use(document::write)
        }
        return warnings
    }
}

/**
 * 在单个 [XWPFDocument] 上执行 DOM 到 Word 结构的逐块映射。
 */
private class DocxWriter(
    private val document: XWPFDocument,
    private val warnings: MutableList<String>,
    private val includeContents: Boolean,
) {
    private val hyperlinks = mutableMapOf<String, String>()
    private var pageBreakBeforeNext = false

    fun write(root: Element) {
        configurePage()
        if (includeContents) {
            renderContents()
            pageBreakBeforeNext = true
        }
        root.children().forEach { renderBlock(it) }
    }

    private fun renderBlock(element: Element, quoteDepth: Int = 0) {
        // 块级元素按结构递归处理；未知标签退化为普通段落。
        when (element.tagName()) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> renderHeading(element, quoteDepth)
            "p" -> renderParagraph(element, quoteDepth)
            "ul", "ol" -> renderList(element, 0, quoteDepth)
            "blockquote" -> element.children().forEach { renderBlock(it, quoteDepth + 1) }
            "pre" -> renderCodeBlock(element, quoteDepth)
            "table" -> renderTable(element)
            "hr" -> renderRule()
            "img" -> {
                val paragraph = newParagraph(quoteDepth)
                appendInline(element, paragraph, InlineStyle())
            }
            else -> {
                if (element.text().isNotBlank()) {
                    val paragraph = newParagraph(quoteDepth)
                    appendInlineChildren(element, paragraph, InlineStyle())
                }
            }
        }
    }

    private fun renderHeading(element: Element, quoteDepth: Int) {
        val level = element.tagName().removePrefix("h").toInt()
        val size = when (level) {
            1 -> 20.0
            2 -> 15.0
            3 -> 12.5
            4 -> 11.0
            5 -> 10.5
            else -> 10.0
        }
        val paragraph = newParagraph(quoteDepth)
        paragraph.setSpacingBefore(
            when (level) {
                1 -> 0
                2 -> 240
                3 -> 180
                else -> 120
            },
        )
        paragraph.setSpacingAfter(if (level == 1) 200 else 60)
        paragraph.setSpacingBetween(1.15, LineSpacingRule.AUTO)
        paragraph.setKeepNext(true)
        if (includeContents) setOutlineLevel(paragraph, level)
        if (level == 1) setBottomBorder(paragraph, "D8DEE4", 6)
        appendInlineChildren(
            element,
            paragraph,
            InlineStyle(bold = true, size = size, color = "1F2328", font = BODY_FONT),
        )
    }

    private fun renderParagraph(element: Element, quoteDepth: Int) {
        val paragraph = newParagraph(quoteDepth)
        appendInlineChildren(element, paragraph, InlineStyle())
    }

    private fun renderList(element: Element, depth: Int, quoteDepth: Int) {
        // 嵌套列表保持独立段落层级，任务列表则直接沿用 HTML 中的任务标记。
        val ordered = element.tagName() == "ol"
        var number = element.attr("start").toIntOrNull() ?: 1
        element.children().filter { it.tagName() == "li" }.forEach { item ->
            val paragraph = newParagraph(quoteDepth)
            paragraph.setIndentationLeft(280 * (depth + 1) + 280 * quoteDepth)
            paragraph.setIndentationHanging(220)
            paragraph.setSpacingAfter(if (quoteDepth > 0) 40 else 60)

            if (item.hasClass("task-list-item")) {
                appendInlineChildren(item, paragraph, InlineStyle())
            } else {
                val marker = if (ordered) "${number++}. " else "• "
                appendRun(paragraph, marker, InlineStyle())
                appendInlineChildren(
                    item,
                    paragraph,
                    InlineStyle(),
                    skipChild = { it.tagName() == "ul" || it.tagName() == "ol" },
                )
            }

            item.children()
                .filter { it.tagName() == "ul" || it.tagName() == "ol" }
                .forEach { renderList(it, depth + 1, quoteDepth) }
        }
    }

    private fun renderCodeBlock(element: Element, quoteDepth: Int) {
        val paragraph = newParagraph(quoteDepth)
        shade(paragraph, "F6F8FA")
        paragraph.setSpacingBefore(100)
        paragraph.setSpacingAfter(160)
        paragraph.setSpacingBetween(1.25, LineSpacingRule.AUTO)
        appendInlineChildren(
            element,
            paragraph,
            InlineStyle(
                code = true,
                blockCode = true,
                font = CODE_FONT,
                size = 8.8,
                color = "24292F",
            ),
        )
    }

    private fun renderTable(element: Element) {
        val rows = element.select("tr")
        if (rows.isEmpty()) return
        val columns = rows.maxOf { row -> row.children().count { it.tagName() == "td" || it.tagName() == "th" } }
        val table = document.createTable(rows.size, columns)
        configureTable(table)

        rows.forEachIndexed { rowIndex, rowElement ->
            val cells = rowElement.children().filter { it.tagName() == "td" || it.tagName() == "th" }
            val header = cells.any { it.tagName() == "th" }
            val row = table.getRow(rowIndex)
            val rowProperties = if (row.ctRow.isSetTrPr) {
                row.ctRow.trPr
            } else {
                row.ctRow.addNewTrPr()
            }
            if (header) rowProperties.addNewTblHeader()
            rowProperties.addNewCantSplit()
            cells.forEachIndexed { columnIndex, cellElement ->
                val cell = row.getCell(columnIndex)
                // 表头使用浅灰，正文使用交替底色，形成类似 Markdown 预览的斑马纹。
                cell.setColor(
                    when {
                        header -> "F6F8FA"
                        rowIndex % 2 == 0 -> "F3F6F9"
                        else -> "FFFFFF"
                    },
                )
                cell.removeParagraph(0)
                val paragraph = cell.addParagraph()
                configureParagraph(paragraph)
                val alignment = cellElement.attr("align").ifBlank {
                    Regex("text-align:\\s*(left|center|right)", RegexOption.IGNORE_CASE)
                        .find(cellElement.attr("style"))
                        ?.groupValues
                        ?.get(1)
                        .orEmpty()
                }
                paragraph.alignment = when (alignment.lowercase()) {
                    "center" -> ParagraphAlignment.CENTER
                    "right" -> ParagraphAlignment.RIGHT
                    else -> ParagraphAlignment.LEFT
                }
                appendInlineChildren(
                    cellElement,
                    paragraph,
                    InlineStyle(bold = header, size = 9.5),
                )
            }
        }
    }

    private fun renderRule() {
        val paragraph = document.createParagraph()
        setBottomBorder(paragraph, "E5E7EB", 6)
        paragraph.setSpacingBefore(120)
        paragraph.setSpacingAfter(200)
    }

    private fun newParagraph(quoteDepth: Int): XWPFParagraph {
        val paragraph = document.createParagraph()
        if (pageBreakBeforeNext) {
            paragraph.setPageBreak(true)
            pageBreakBeforeNext = false
        }
        configureParagraph(paragraph)
        if (quoteDepth > 0) {
            paragraph.setIndentationLeft(320 * quoteDepth)
            paragraph.setSpacingAfter(40)
            shade(paragraph, "F6F8FA")
            setLeftBorder(paragraph, "D0D7DE", 8)
        }
        return paragraph
    }

    private fun renderContents() {
        // 使用 Word 的 TOC 域而不是生成静态文本，打开文档后可刷新页码和标题。
        val title = newParagraph(0)
        title.setSpacingAfter(120)
        title.setSpacingBetween(1.15, LineSpacingRule.AUTO)
        appendRun(
            title,
            "目录",
            InlineStyle(bold = true, size = 16.0, color = "1F2328", font = BODY_FONT),
        )

        val fieldParagraph = document.createParagraph()
        val field = fieldParagraph.ctp.addNewFldSimple()
        field.instr = """TOC \o "1-3" \h \z \u"""
        field.addNewR().addNewT().setStringValue("打开 Word 后自动更新目录")

        document.enforceUpdateFields()
    }

    private fun configureParagraph(paragraph: XWPFParagraph) {
        paragraph.alignment = ParagraphAlignment.LEFT
        paragraph.setSpacingAfter(160)
        paragraph.setSpacingBetween(1.4, LineSpacingRule.AUTO)
    }

    private fun configurePage() {
        // A4 尺寸和页边距使用 twip（1/20 磅）为单位。
        val body = document.document.body
        val section = if (body.isSetSectPr) body.sectPr else body.addNewSectPr()
        val size = if (section.isSetPgSz) section.pgSz else section.addNewPgSz()
        size.w = BigInteger.valueOf(11906)
        size.h = BigInteger.valueOf(16838)

        val margins = if (section.isSetPgMar) section.pgMar else section.addNewPgMar()
        margins.top = BigInteger.valueOf(1020)
        margins.bottom = BigInteger.valueOf(1020)
        margins.left = BigInteger.valueOf(1020)
        margins.right = BigInteger.valueOf(1020)
    }

    private fun setOutlineLevel(paragraph: XWPFParagraph, level: Int) {
        val properties = if (paragraph.ctp.isSetPPr) {
            paragraph.ctp.pPr
        } else {
            paragraph.ctp.addNewPPr()
        }
        val outline = if (properties.isSetOutlineLvl) {
            properties.outlineLvl
        } else {
            properties.addNewOutlineLvl()
        }
        outline.setVal(BigInteger.valueOf((level - 1).toLong()))
    }

    private fun configureTable(table: XWPFTable) {
        table.setWidth("100%")
        table.setTableAlignment(TableRowAlign.CENTER)
        table.setCellMargins(60, 100, 60, 100)
        table.setInsideHBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "D8DEE4")
        table.setInsideVBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "D8DEE4")
        table.setTopBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "D8DEE4")
        table.setBottomBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "D8DEE4")
        table.setLeftBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "D8DEE4")
        table.setRightBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "D8DEE4")
    }

    private fun appendInlineChildren(
        element: Element,
        paragraph: XWPFParagraph,
        style: InlineStyle,
        skipChild: (Element) -> Boolean = { false },
    ) {
        element.childNodes().forEach { node ->
            if (node !is Element || !skipChild(node)) {
                appendInline(node, paragraph, style)
            }
        }
    }

    private fun appendInline(node: Node, paragraph: XWPFParagraph, style: InlineStyle) {
        // 行内样式通过不可变副本向下传递，嵌套标签会自然叠加粗体、斜体等效果。
        when (node) {
            is TextNode -> appendText(paragraph, node.wholeText, style)
            is Element -> when (node.tagName()) {
                "strong", "b" -> appendInlineChildren(node, paragraph, style.copy(bold = true))
                "em", "i" -> appendInlineChildren(node, paragraph, style.copy(italic = true))
                "del", "s", "strike" -> appendInlineChildren(node, paragraph, style.copy(strike = true))
                "code" -> appendInlineChildren(
                    node,
                    paragraph,
                    style.copy(code = true, font = CODE_FONT, size = 8.6),
                )
                "a" -> appendInlineChildren(
                    node,
                    paragraph,
                    style.copy(link = node.attr("href").takeIf(String::isNotBlank)),
                )
                "br" -> paragraph.createRun().addBreak()
                "img" -> appendImage(node, paragraph)
                "span" -> {
                    if (node.hasClass("task-marker")) {
                        appendTaskMarker(node, paragraph)
                    } else {
                        appendInlineChildren(node, paragraph, style.withCodeClass(node))
                    }
                }
                else -> appendInlineChildren(node, paragraph, style)
            }
        }
    }

    private fun appendText(paragraph: XWPFParagraph, text: String, style: InlineStyle) {
        if (text.isEmpty()) return
        if (!style.code) {
            appendRun(
                paragraph,
                text.replace(Regex("[\\r\\n]+"), " "),
                style,
            )
            return
        }
        val lines = text.split('\n')
        lines.forEachIndexed { index, line ->
            if (index > 0) paragraph.createRun().addBreak()
            if (line.isEmpty()) return@forEachIndexed
            val content = if (style.code) preserveLeadingSpaces(line) else line
            appendRun(paragraph, content, style)
        }
    }

    private fun appendRun(paragraph: XWPFParagraph, text: String, style: InlineStyle) {
        val run = style.link?.let { url ->
            runCatching {
                val relationshipId = hyperlinks.getOrPut(url) {
                    document.getPackage()
                        .addExternalRelationship(url, XWPFRelation.HYPERLINK.relation)
                        .id
                }
                paragraph.createHyperlinkRun(relationshipId)
            }.getOrElse { paragraph.createRun() }
        } ?: paragraph.createRun()

        run.setText(text)
        run.setBold(style.bold)
        run.setItalic(style.italic)
        run.setStrikeThrough(style.strike)
        run.setColor(style.color)
        run.setFontSize(style.size)
        run.setFontFamily(style.font)
        run.setFontFamily(style.font, XWPFRun.FontCharRange.eastAsia)
        if (style.code && !style.blockCode) shadeRun(run, "F3F4F6")
        if (style.link != null) {
            run.setColor("0969DA")
            run.setUnderline(UnderlinePatterns.SINGLE)
        }
    }

    private fun appendTaskMarker(element: Element, paragraph: XWPFParagraph) {
        val checked = element.hasClass("task-marker-checked")
        appendRun(
            paragraph,
            if (checked) "☑ " else "☐ ",
            InlineStyle(
                bold = checked,
                color = if (checked) "0969DA" else "57606A",
                font = "Segoe UI Symbol",
                size = 10.5,
            ),
        )
    }

    private fun appendImage(element: Element, paragraph: XWPFParagraph) {
        val source = element.attr("src")
        val alt = element.attr("alt").ifBlank { "Image" }
        val image = readImage(source)
        if (image == null) {
            warnings += "Word image skipped: $alt - $source"
            appendRun(paragraph, "[Image: $alt]", InlineStyle(italic = true, color = "57606A"))
            return
        }

        runCatching {
            paragraph.alignment = ParagraphAlignment.CENTER
            paragraph.createRun().addPicture(
                ByteArrayInputStream(image.bytes),
                image.type,
                "image-${image.extension}",
                Units.toEMU(image.widthPoints),
                Units.toEMU(image.heightPoints),
            )
        }.onFailure {
            warnings += "Word image skipped: $alt - $source"
            appendRun(paragraph, "[Image: $alt]", InlineStyle(italic = true, color = "57606A"))
        }
    }

    private fun readImage(source: String): WordImage? {
        if (source.startsWith("data:image/")) {
            val metadata = source.substringAfter("data:").substringBefore(',')
            val data = source.substringAfter(',')
            val bytes = runCatching { Base64.getDecoder().decode(data) }.getOrNull() ?: return null
            return imageFromBytes(bytes, metadata.substringBefore(';').removePrefix("image/"))
        }

        val path = runCatching {
            if (source.startsWith("file:")) Paths.get(URI(source)) else Paths.get(source)
        }.getOrNull() ?: return null
        if (!Files.isRegularFile(path)) return null
        return imageFromBytes(Files.readAllBytes(path), path.fileName.toString().substringAfterLast('.', ""))
    }

    private fun imageFromBytes(bytes: ByteArray, hint: String): WordImage? {
        val extension = hint.lowercase().ifBlank {
            when {
                bytes.startsWith(PNG_SIGNATURE) -> "png"
                bytes.startsWith(JPEG_SIGNATURE) -> "jpg"
                bytes.startsWith(GIF_SIGNATURE) -> "gif"
                else -> "img"
            }
        }
        val type = when (extension) {
            "png" -> PictureType.PNG
            "jpg", "jpeg" -> PictureType.JPEG
            "gif" -> PictureType.GIF
            "bmp" -> PictureType.BMP
            "tif", "tiff" -> PictureType.TIFF
            "emf" -> PictureType.EMF
            "wmf" -> PictureType.WMF
            "svg" -> PictureType.SVG
            else -> return null
        }
        val dimensions = if (type == PictureType.SVG) {
            // SVG 无法由 ImageIO 读取尺寸，优先使用 width/height，再回退到 viewBox。
            svgDimensions(bytes)
        } else {
            ImageIO.read(ByteArrayInputStream(bytes))?.let {
                (it.width * 0.75) to (it.height * 0.75)
            }
        } ?: return null

        val scale = min(1.0, min(430.0 / dimensions.first, 600.0 / dimensions.second))
        return WordImage(
            bytes = bytes,
            type = type,
            extension = extension,
            widthPoints = dimensions.first * scale,
            heightPoints = dimensions.second * scale,
        )
    }

    private fun svgDimensions(bytes: ByteArray): Pair<Double, Double>? {
        val svg = Jsoup.parse(String(bytes), "", Parser.xmlParser()).selectFirst("svg") ?: return null
        val width = svgLength(svg.attr("width"))
        val height = svgLength(svg.attr("height"))
        if (width != null && height != null) return width to height

        val viewBox = svg.attr("viewBox").split(Regex("\\s+")).mapNotNull(String::toDoubleOrNull)
        return if (viewBox.size == 4 && viewBox[2] > 0 && viewBox[3] > 0) {
            (viewBox[2] * 0.75) to (viewBox[3] * 0.75)
        } else {
            null
        }
    }

    private fun svgLength(value: String): Double? =
        Regex("([0-9]+(?:\\.[0-9]+)?)").find(value)?.groupValues?.get(1)?.toDoubleOrNull()

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun shade(paragraph: XWPFParagraph, fill: String) {
        val properties = if (paragraph.ctp.isSetPPr) {
            paragraph.ctp.pPr
        } else {
            paragraph.ctp.addNewPPr()
        }
        val shading = if (properties.isSetShd) properties.shd else properties.addNewShd()
        shading.fill = fill
    }

    private fun shadeRun(run: XWPFRun, fill: String) {
        val properties = if (run.ctr.isSetRPr) run.ctr.rPr else run.ctr.addNewRPr()
        properties.addNewShd().fill = fill
    }

    private fun setBottomBorder(paragraph: XWPFParagraph, color: String, size: Long) {
        val properties = if (paragraph.ctp.isSetPPr) {
            paragraph.ctp.pPr
        } else {
            paragraph.ctp.addNewPPr()
        }
        val borders = if (properties.isSetPBdr) properties.pBdr else properties.addNewPBdr()
        val bottom = if (borders.isSetBottom) borders.bottom else borders.addNewBottom()
        bottom.setVal(STBorder.SINGLE)
        bottom.setColor(color)
        bottom.setSz(BigInteger.valueOf(size))
        bottom.setSpace(BigInteger.valueOf(4))
    }

    private fun setLeftBorder(paragraph: XWPFParagraph, color: String, size: Long) {
        val properties = if (paragraph.ctp.isSetPPr) {
            paragraph.ctp.pPr
        } else {
            paragraph.ctp.addNewPPr()
        }
        val borders = if (properties.isSetPBdr) properties.pBdr else properties.addNewPBdr()
        val left = if (borders.isSetLeft) borders.left else borders.addNewLeft()
        left.setVal(STBorder.SINGLE)
        left.setColor(color)
        left.setSz(BigInteger.valueOf(size))
        left.setSpace(BigInteger.valueOf(6))
    }

    private fun preserveLeadingSpaces(line: String): String {
        val leading = line.takeWhile { it == ' ' || it == '\t' }
            .replace(" ", "\u00A0")
            .replace("\t", "\u00A0\u00A0\u00A0\u00A0")
        return leading + line.drop(leading.length)
    }

    private fun InlineStyle.withCodeClass(element: Element): InlineStyle = when {
        element.hasClass("code-comment") -> copy(color = "6E7781", italic = true)
        element.hasClass("code-keyword") -> copy(color = "CF222E", bold = true)
        element.hasClass("code-string") -> copy(color = "0A3069")
        element.hasClass("code-number") || element.hasClass("code-literal") -> copy(color = "0550AE")
        element.hasClass("code-function") -> copy(color = "8250DF")
        element.hasClass("code-type") -> copy(color = "953800")
        element.hasClass("code-annotation") -> copy(color = "116329")
        element.hasClass("code-key") -> copy(color = "0550AE")
        element.hasClass("code-variable") -> copy(color = "953800")
        else -> this
    }

    private data class InlineStyle(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val strike: Boolean = false,
        val code: Boolean = false,
        val blockCode: Boolean = false,
        val font: String = BODY_FONT,
        val size: Double = 10.5,
        val color: String = "202124",
        val link: String? = null,
    )

    private data class WordImage(
        val bytes: ByteArray,
        val type: PictureType,
        val extension: String,
        val widthPoints: Double,
        val heightPoints: Double,
    )

    private companion object {
        val BODY_FONT = when {
            System.getProperty("os.name").contains("Mac", ignoreCase = true) -> "PingFang SC"
            System.getProperty("os.name").contains("Windows", ignoreCase = true) -> "Microsoft YaHei"
            else -> "Noto Sans CJK SC"
        }
        val CODE_FONT = when {
            System.getProperty("os.name").contains("Mac", ignoreCase = true) -> "Menlo"
            System.getProperty("os.name").contains("Windows", ignoreCase = true) -> "Consolas"
            else -> "DejaVu Sans Mono"
        }
        val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
        val GIF_SIGNATURE = "GIF".toByteArray()
    }
}
