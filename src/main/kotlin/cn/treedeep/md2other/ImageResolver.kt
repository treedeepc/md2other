package cn.treedeep.md2other

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * 图片解析结果。
 *
 * 网络图片会下载到临时文件；[close] 必须在本次导出结束后调用，以清理这些文件。
 */
data class ImageResolution(
    val html: String,
    val warnings: List<String>,
    private val temporaryFiles: List<Path> = emptyList(),
) : AutoCloseable {
    override fun close() {
        temporaryFiles.forEach { temporary ->
            runCatching { Files.deleteIfExists(temporary) }
        }
    }
}

/**
 * 将 Markdown 中的本地图片和网络图片转换为渲染器可直接读取的 `file:` URL。
 *
 * 网络请求采用有限并发和总超时；无法解析的图片会替换为占位文本，不中断整篇导出。
 */
class ImageResolver(
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build(),
    private val maxImageBytes: Long = 15L * 1024L * 1024L,
    private val perImageTimeout: Duration = Duration.ofSeconds(10),
    private val totalTimeout: Duration = Duration.ofSeconds(30),
) {
    fun resolve(html: String, baseDir: Path): ImageResolution {
        // 第一阶段处理本地资源；第二阶段并发下载远程图片，避免网络问题阻塞全文。
        val document = Jsoup.parse(html, "", org.jsoup.parser.Parser.xmlParser())
        val remoteImages = document.select("img[src]").filter {
            it.attr("src").startsWith("http://") || it.attr("src").startsWith("https://")
        }
        val warnings = mutableListOf<String>()
        val temporaryFiles = mutableListOf<Path>()

        document.select("img[src]")
            .filterNot { it in remoteImages }
            .forEach { image ->
                val source = image.attr("src").trim()
                if (!source.startsWith("data:image/")) {
                    resolveLocal(image, baseDir)?.let { warning ->
                        image.replaceWith(warningElement(image, source, warning))
                        warnings += warning
                    }
                }
            }

        if (remoteImages.isNotEmpty()) {
            // 限制并发数，既缩短整体等待时间，也避免同时下载过多图片。
            val executor = Executors.newFixedThreadPool(4)
            try {
                val futures = remoteImages.map { image ->
                    CompletableFuture.supplyAsync(
                        { download(image.attr("src")) },
                        executor,
                    )
                }
                val deadline = System.nanoTime() + totalTimeout.toNanos()
                futures.forEachIndexed { index, future ->
                    val image = remoteImages[index]
                    val source = image.attr("src")
                    val remainingNanos = (deadline - System.nanoTime()).coerceAtLeast(0L)
                    try {
                        val downloaded = future.get(remainingNanos, TimeUnit.NANOSECONDS)
                        if (downloaded == null) {
                            addNetworkWarning(image, source, "Network image unavailable", warnings)
                        } else {
                            image.attr("src", downloaded.path.toUri().toString())
                            temporaryFiles.add(downloaded.path)
                        }
                    } catch (_: TimeoutException) {
                        future.cancel(true)
                        runCatching { future.getNow(null) }
                            .getOrNull()
                            ?.let { temporaryFiles.add(it.path) }
                        addNetworkWarning(image, source, "Network image timed out", warnings)
                    } catch (error: InterruptedException) {
                        Thread.currentThread().interrupt()
                        future.cancel(true)
                        addNetworkWarning(image, source, "Network image unavailable", warnings)
                    } catch (_: Exception) {
                        addNetworkWarning(image, source, "Network image unavailable", warnings)
                    }
                }
            } finally {
                executor.shutdownNow()
            }
        }

        document.outputSettings()
            .syntax(Document.OutputSettings.Syntax.xml)
            .escapeMode(Entities.EscapeMode.xhtml)
            .charset(Charsets.UTF_8)
        return ImageResolution(document.outerHtml(), warnings.distinct(), temporaryFiles)
    }

    private fun download(source: String): DownloadedImage? = try {
        val request = HttpRequest.newBuilder(URI.create(source))
            .timeout(perImageTimeout)
            .GET()
            .build()
        val response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
        val contentLength = response.headers().firstValueAsLong("Content-Length").orElse(-1L)
        val contentType = response.headers().firstValue("Content-Type").orElse("").lowercase()
        // 只接受成功响应的图片类型，并在已知长度时提前拒绝超大资源。
        if (response.statusCode() !in 200..299 ||
            !contentType.startsWith("image/") ||
            contentLength > maxImageBytes
        ) {
            response.body().close()
            null
        } else {
            val suffix = when {
                contentType.startsWith("image/png") -> ".png"
                contentType.startsWith("image/jpeg") -> ".jpg"
                contentType.startsWith("image/gif") -> ".gif"
                contentType.startsWith("image/webp") -> ".webp"
                else -> ".img"
            }
            val target = Files.createTempFile("md2other-image-", suffix)
            try {
                // 服务端不一定提供 Content-Length，因此写入过程中仍需再次检查大小。
                response.body().use { input ->
                    Files.newOutputStream(target).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > maxImageBytes) {
                                Files.deleteIfExists(target)
                                return null
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
            } catch (error: Exception) {
                Files.deleteIfExists(target)
                throw error
            }
            DownloadedImage(target)
        }
    } catch (_: Exception) {
        null
    }

    private fun resolveLocal(image: Element, baseDir: Path): String? {
        val source = image.attr("src").trim().substringBefore('#')
        val path = if (source.startsWith("file:")) {
            Paths.get(URI(source))
        } else {
            // 路径可能包含 URL 编码空格或查询串，需要解码后再相对 Markdown 文件定位。
            val decoded = runCatching {
                URLDecoder.decode(
                    source.substringBefore('?').replace("+", "%2B"),
                    StandardCharsets.UTF_8,
                )
            }.getOrDefault(source)
            val candidate = Paths.get(decoded)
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

    private fun addNetworkWarning(
        image: Element,
        source: String,
        warning: String,
        warnings: MutableList<String>,
    ) {
        image.replaceWith(warningElement(image, source, warning))
        warnings += "$warning: $source"
    }

    private data class DownloadedImage(val path: Path)
}
