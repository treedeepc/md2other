package cn.treedeep.md2other

import com.openhtmltopdf.extend.FSSupplier
import com.openhtmltopdf.java2d.api.BufferedImagePageProcessor
import com.openhtmltopdf.java2d.api.FSPage
import com.openhtmltopdf.java2d.api.FSPageProcessor
import com.openhtmltopdf.java2d.api.Java2DRendererBuilder
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * 将可打印 HTML 输出为 PNG。
 *
 * 支持单张长图和逐页目录两种模式；逐页模式先借助 PDF 分页，再按指定 DPI 转成图片。
 */
class PngRenderer {
    fun render(
        html: String,
        target: Path,
        splitPages: Boolean,
        dpi: Float,
    ): List<Path> {
        // 分页模式需要目录；长图模式最终只产生一个文件。
        return if (splitPages) {
            renderPageDirectory(html, target, dpi)
        } else {
            renderLongImage(html, target, dpi)
            listOf(target)
        }
    }

    fun renderLongImage(
        html: String,
        target: Path,
        dpi: Float = 150f,
        maxHeightPixels: Int = MAX_LONG_IMAGE_HEIGHT,
    ) {
        // 先写临时文件再替换，避免图片导出失败破坏已有同名文件。
        val parent = checkNotNull(target.parent) { "Target PNG has no parent: $target" }
        Files.createDirectories(parent)
        val temporary = Files.createTempFile(parent, ".${target.fileName}.", ".tmp")
        try {
            writeLongImage(html, temporary, dpi, maxHeightPixels)
            Files.move(
                temporary,
                target,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            runCatching { Files.deleteIfExists(temporary) }
        }
    }

    fun renderPages(
        html: String,
        outputDirectory: Path,
        baseName: String,
        dpi: Float = 150f,
    ): List<Path> {
        // openhtmltopdf 的 PNG 页面处理器不易直接分页，复用 PDF 渲染器获得稳定分页。
        Files.createDirectories(outputDirectory)
        val temporaryPdf = Files.createTempFile(outputDirectory, ".$baseName.", ".pdf")
        val writtenFiles = mutableListOf<Path>()
        try {
            PdfRenderer().render(html, temporaryPdf)
            PDDocument.load(temporaryPdf.toFile()).use { document ->
                val pdfRenderer = PDFRenderer(document)
                repeat(document.numberOfPages) { index ->
                    val target = outputDirectory.resolve(
                        "%s-%02d.png".format(baseName, index + 1),
                    )
                    val image = pdfRenderer.renderImageWithDPI(
                        index,
                        dpi,
                        ImageType.RGB,
                    )
                    try {
                        writePng(image, target)
                        writtenFiles.add(target)
                    } finally {
                        image.flush()
                    }
                }
            }
            return writtenFiles
        } catch (error: Exception) {
            writtenFiles.forEach { runCatching { Files.deleteIfExists(it) } }
            throw error
        } finally {
            runCatching { Files.deleteIfExists(temporaryPdf) }
        }
    }

    private fun renderPageDirectory(html: String, target: Path, dpi: Float): List<Path> {
        // 所有页面先在临时目录生成，成功后再整体移动，避免留下不完整目录。
        val parent = checkNotNull(target.parent) { "Target PNG has no parent: $target" }
        Files.createDirectories(parent)
        val fileName = target.fileName.toString()
        val baseName = if (fileName.endsWith(".png", ignoreCase = true)) {
            fileName.dropLast(4)
        } else {
            fileName
        }
        val finalDirectory = uniqueDirectory(parent, "$baseName-png")
        val temporaryDirectory = Files.createTempDirectory(parent, ".$baseName-png.")
        try {
            val temporaryFiles = renderPages(html, temporaryDirectory, baseName, dpi)
            Files.move(
                temporaryDirectory,
                finalDirectory,
                StandardCopyOption.ATOMIC_MOVE,
            )
            return temporaryFiles.map { finalDirectory.resolve(it.fileName) }
        } finally {
            if (Files.exists(temporaryDirectory)) {
                deleteRecursively(temporaryDirectory)
            }
        }
    }

    private fun writeLongImage(html: String, target: Path, dpi: Float, maxHeightPixels: Int) {
        val processor = HeightLimitedPageProcessor(
            scale = dpi / JAVA2D_DOTS_PER_INCH,
            maxHeightPixels = maxHeightPixels,
        )
        createJava2DBuilder(html)
            .toSinglePage(processor)
            .runPaged()
        val image = processor.pageImages().singleOrNull()
            ?: error("Expected one long PNG image")
        try {
            writePng(image, target)
        } finally {
            image.flush()
        }
    }

    private fun uniqueDirectory(parent: Path, baseName: String): Path {
        var candidate = parent.resolve(baseName)
        var suffix = 2
        while (Files.exists(candidate)) {
            candidate = parent.resolve("$baseName-$suffix")
            suffix++
        }
        return candidate
    }

    private fun deleteRecursively(directory: Path) {
        runCatching {
            Files.walk(directory).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private fun createJava2DBuilder(html: String): Java2DRendererBuilder =
        Java2DRendererBuilder()
            .withHtmlContent(html, null)
            .useFastMode()
            .also { builder ->
                registerFont(builder, 400, FontResources::regularStream)
                registerFont(builder, 700, FontResources::boldStream)
            }

    private fun registerFont(
        builder: Java2DRendererBuilder,
        weight: Int,
        stream: () -> InputStream,
    ) {
        builder.useFont(
            FSSupplier<InputStream>(stream),
            "Md2Other Sans",
            weight,
            FontStyle.NORMAL,
            true,
        )
    }

    private fun writePng(image: BufferedImage, target: Path) {
        check(ImageIO.write(image, "png", target.toFile())) {
            "No PNG image writer is available"
        }
    }

    companion object {
        // 部分图片查看器无法稳定打开更高的单张图片，因此设置明确上限并提示用户分页导出。
        private const val MAX_LONG_IMAGE_HEIGHT = 30_000
        private const val JAVA2D_DOTS_PER_INCH = 72.0
    }

    /**
     * 在页面创建阶段检查缩放后的图片高度，超限时尽早终止而不是等到内存耗尽。
     */
    private class HeightLimitedPageProcessor(
        private val scale: Double,
        private val maxHeightPixels: Int,
    ) : FSPageProcessor {
        private val delegate = BufferedImagePageProcessor(BufferedImage.TYPE_INT_RGB, scale)

        override fun createPage(zeroBasedPageNumber: Int, width: Int, height: Int): FSPage {
            val imageWidth = (width * scale).roundToInt()
            val imageHeight = (height * scale).roundToInt()
            require(imageHeight <= maxHeightPixels) {
                "Document is too large for one PNG (${imageWidth}x$imageHeight). " +
                    "Use Export Pages to PNG or lower the DPI."
            }
            return delegate.createPage(zeroBasedPageNumber, width, height)
        }

        override fun finishPage(page: FSPage) {
            delegate.finishPage(page)
        }

        fun pageImages(): List<BufferedImage> = delegate.pageImages
    }
}
