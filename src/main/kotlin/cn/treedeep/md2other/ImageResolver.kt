package cn.treedeep.md2other

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

data class ImageResolution(
    val html: String,
    val warnings: List<String>,
    private val temporaryFiles: List<Path> = emptyList(),
) : AutoCloseable {
    override fun close() {
        temporaryFiles.forEach { Files.deleteIfExists(it) }
    }
}

class ImageResolver {
    fun resolve(html: String, baseDir: Path): ImageResolution {
        val document = Jsoup.parse(html, "", org.jsoup.parser.Parser.xmlParser())
        val warnings = mutableListOf<String>()

        document.select("img[src]").forEach { image ->
            val source = image.attr("src").trim()
            when {
                source.startsWith("data:image/") -> Unit
                source.startsWith("http://") || source.startsWith("https://") -> Unit
                else -> {
                    resolveLocal(image, baseDir)?.let { warning ->
                        image.replaceWith(warningElement(image, source, warning))
                        warnings += warning
                    }
                }
            }
        }

        document.outputSettings()
            .syntax(Document.OutputSettings.Syntax.xml)
            .escapeMode(Entities.EscapeMode.xhtml)
            .charset(Charsets.UTF_8)
        return ImageResolution(document.outerHtml(), warnings.distinct())
    }

    private fun resolveLocal(image: Element, baseDir: Path): String? {
        val source = image.attr("src").trim().substringBefore('#')
        val path = if (source.startsWith("file:")) {
            Paths.get(URI(source))
        } else {
            val candidate = Paths.get(source)
            if (candidate.isAbsolute) candidate else baseDir.resolve(candidate).normalize()
        }
        if (!Files.isRegularFile(path)) {
            return "Image not found: ${image.attr("src")}"
        }
        image.attr("src", path.toUri().toString())
        return null
    }

    private fun warningElement(image: Element, source: String, warning: String): Element {
        val alt = image.attr("alt").ifBlank { "Image" }
        return Element("span")
            .addClass("image-warning")
            .text("Image unavailable: $alt - $source ($warning)")
    }
}
