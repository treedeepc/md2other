package cn.treedeep.md2other

import com.openhtmltopdf.extend.FSSupplier
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

class PdfRenderer {
    fun render(html: String, target: Path) {
        Files.newOutputStream(target).use { output ->
            val builder = PdfRendererBuilder()
                .withHtmlContent(html, null)
                .toStream(output)
            registerFont(builder, "/fonts/NotoSansSC-Regular.ttf", 400)
            registerFont(builder, "/fonts/NotoSansSC-Bold.ttf", 700)
            builder.run()
        }
    }

    private fun registerFont(builder: PdfRendererBuilder, resource: String, weight: Int) {
        builder.useFont(
            FSSupplier<InputStream> {
                checkNotNull(javaClass.getResourceAsStream(resource)) {
                    "Missing font resource $resource"
                }
            },
            "Md2Other Sans",
            weight,
            FontStyle.NORMAL,
            true,
        )
    }
}
