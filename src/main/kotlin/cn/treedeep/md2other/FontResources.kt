package cn.treedeep.md2other

import java.io.InputStream

internal object FontResources {
    private val regular: ByteArray by lazy { load("/fonts/NotoSansSC-Regular.ttf") }
    private val bold: ByteArray by lazy { load("/fonts/NotoSansSC-Bold.ttf") }

    fun regularStream(): InputStream = regular.inputStream()

    fun boldStream(): InputStream = bold.inputStream()

    private fun load(resource: String): ByteArray =
        checkNotNull(FontResources::class.java.getResourceAsStream(resource)) {
            "Missing font resource $resource"
        }.use(InputStream::readBytes)
}
