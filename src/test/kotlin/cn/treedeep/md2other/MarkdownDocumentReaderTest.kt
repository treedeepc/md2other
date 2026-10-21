package cn.treedeep.md2other

import com.intellij.openapi.application.ApplicationManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.junit.Assert.assertEquals
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class MarkdownDocumentReaderTest : BasePlatformTestCase() {
    fun testReadsOpenDocumentFromPooledThread() {
        val file = myFixture.configureByText(
            "sample.md",
            "# 从编辑器读取",
        ).virtualFile
        val result = CompletableFuture<String>()

        ApplicationManager.getApplication().executeOnPooledThread {
            runCatching { MarkdownDocumentReader.read(file) }
                .onSuccess(result::complete)
                .onFailure(result::completeExceptionally)
        }

        assertEquals("# 从编辑器读取", result.get(10, TimeUnit.SECONDS))
    }
}
