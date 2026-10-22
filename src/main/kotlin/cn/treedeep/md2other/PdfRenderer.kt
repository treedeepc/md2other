package cn.treedeep.md2other

import com.openhtmltopdf.extend.FSSupplier
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * 使用 openhtmltopdf 将统一的可打印 HTML 输出为 PDF。
 */
class PdfRenderer {
    fun render(html: String, target: Path) {
        Files.newOutputStream(target).use { output ->
            val builder = PdfRendererBuilder()
                .withHtmlContent(html, null)
                .toStream(output)
            registerFont(builder, 400, FontResources::regularStream)
            registerFont(builder, 700, FontResources::boldStream)
            builder.run()
        }
    }

    private fun registerFont(
        builder: PdfRendererBuilder,
        weight: Int,
        stream: () -> InputStream,
    ) {
        // 显式注册中文字体，避免生成 PDF 时依赖运行环境中的系统字体。
        builder.useFont(
            FSSupplier<InputStream>(stream),
            "Md2Other Sans",
            weight,
            FontStyle.NORMAL,
            true,
        )
    }
}
