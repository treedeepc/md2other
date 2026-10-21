package cn.treedeep.md2other

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files
import java.time.Duration

class NetworkImageResolverTest {
    private lateinit var server: HttpServer

    @Before
    fun startServer() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ok.png") { exchange ->
            exchange.responseHeaders.add("Content-Type", "image/png")
            exchange.sendResponseHeaders(200, ImageResolverTest.ONE_PIXEL_PNG.size.toLong())
            exchange.responseBody.use { it.write(ImageResolverTest.ONE_PIXEL_PNG) }
        }
        server.createContext("/not-image") { exchange ->
            val body = "plain text".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/plain")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/large.png") { exchange ->
            val body = ByteArray(65) { 1 }
            exchange.responseHeaders.add("Content-Type", "image/png")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/slow.png") { exchange ->
            Thread.sleep(250)
            val body = ImageResolverTest.ONE_PIXEL_PNG
            exchange.responseHeaders.add("Content-Type", "image/png")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    @After
    fun stopServer() {
        server.stop(0)
    }

    @Test
    fun `downloads image content to a temporary file`() {
        val html = """<html><body><img src="http://127.0.0.1:${server.address.port}/ok.png"/></body></html>"""

        ImageResolver().resolve(html, Files.createTempDirectory("base")).use { result ->
            assertTrue(result.warnings.isEmpty())
            assertTrue(result.html.contains("file:"))
        }
    }

    @Test
    fun `rejects non-image and oversized responses as warnings`() {
        val resolver = ImageResolver(maxImageBytes = 64)
        val html = """
            <html><body>
              <img src="http://127.0.0.1:${server.address.port}/not-image"/>
              <img src="http://127.0.0.1:${server.address.port}/large.png"/>
            </body></html>
        """.trimIndent()

        resolver.resolve(html, Files.createTempDirectory("base")).use { result ->
            assertEquals(2, result.warnings.size)
            assertTrue(result.html.contains("Image unavailable"))
        }
    }

    @Test
    fun `times out a slow image without failing the batch`() {
        val resolver = ImageResolver(perImageTimeout = Duration.ofMillis(50))
        val html = """<html><body><img src="http://127.0.0.1:${server.address.port}/slow.png"/></body></html>"""

        resolver.resolve(html, Files.createTempDirectory("base")).use { result ->
            assertEquals(1, result.warnings.size)
            assertTrue(result.html.contains("Image unavailable"))
        }
    }
}
