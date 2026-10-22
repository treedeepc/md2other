package cn.treedeep.md2other

import java.io.InputStream

/**
 * 打包在插件中的中文字体资源，保证 PDF 和 PNG 在不同平台上的字形一致。
 */
internal object FontResources {
    private val regular: ByteArray by lazy { load("/fonts/NotoSansSC-Regular.ttf") }
    private val bold: ByteArray by lazy { load("/fonts/NotoSansSC-Bold.ttf") }

    fun regularStream(): InputStream = regular.inputStream()

    fun boldStream(): InputStream = bold.inputStream()

    // 字体体积较大，首次使用时才读取并缓存到内存。
    private fun load(resource: String): ByteArray =
        checkNotNull(FontResources::class.java.getResourceAsStream(resource)) {
            "Missing font resource $resource"
        }.use(InputStream::readBytes)
}
