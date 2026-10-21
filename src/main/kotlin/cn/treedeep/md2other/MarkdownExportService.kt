package cn.treedeep.md2other

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import java.awt.Desktop
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption

@Service(Service.Level.PROJECT)
class MarkdownExportService(private val project: Project) {
    fun export(file: VirtualFile) {
        val target = chooseTarget(file) ?: return
        ProgressManager.getInstance().run(object : Task.Backgroundable(
            project,
            "Exporting Markdown to PDF",
            true,
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                try {
                    indicator.text = "Reading Markdown"
                    val markdown = MarkdownDocumentReader.read(file)
                    val sourcePath = Paths.get(file.path)
                    val sourceDirectory = sourcePath.parent ?: project.basePath?.let(Paths::get)
                        ?: sourcePath

                    indicator.text = "Rendering HTML"
                    val rendered = MarkdownHtmlRenderer().render(markdown)
                    ImageResolver().resolve(rendered, sourceDirectory).use { images ->
                        indicator.text = "Writing PDF"
                        AtomicPdfWriter.write(target) { temporary ->
                            PdfRenderer().render(images.html, temporary)
                        }
                        notifySuccess(target, images.warnings)
                    }
                } catch (error: Exception) {
                    notifyFailure(target, error)
                }
            }
        })
    }

    private fun chooseTarget(file: VirtualFile): Path? {
        val descriptor = FileSaverDescriptor(
            "Export Markdown to PDF",
            "Choose where to save the PDF",
            "pdf",
        )
        val wrapper = FileChooserFactory.getInstance()
            .createSaveFileDialog(descriptor, project)
            .save(file.parent, "${file.nameWithoutExtension}.pdf") ?: return null
        val selected = wrapper.file.toPath()
        return if (selected.fileName.toString().endsWith(".pdf", ignoreCase = true)) {
            selected
        } else {
            selected.resolveSibling("${selected.fileName}.pdf")
        }
    }

    private fun notifySuccess(target: Path, warnings: List<String>) {
        ApplicationManager.getApplication().invokeLater {
            val title = if (warnings.isEmpty()) {
                "PDF exported"
            } else {
                "PDF exported with ${warnings.size} image warning(s)"
            }
            val content = if (warnings.isEmpty()) {
                target.toString()
            } else {
                warnings.joinToString("\n")
            }
            val notification = NotificationGroupManager.getInstance()
                .getNotificationGroup("Md2Other.Export")
                .createNotification(title, content, NotificationType.INFORMATION)
            notification.addAction(
                NotificationAction.createSimpleExpiring("Open PDF") {
                    openPdf(target)
                },
            )
            notification.notify(project)
        }
    }

    private fun notifyFailure(target: Path, error: Exception) {
        ApplicationManager.getApplication().invokeLater {
            NotificationGroupManager.getInstance()
                .getNotificationGroup("Md2Other.Export")
                .createNotification(
                    "Failed to export ${target.fileName}",
                    error.message ?: error.javaClass.simpleName,
                    NotificationType.ERROR,
                )
                .notify(project)
        }
    }

    private fun openPdf(target: Path) {
        if (Desktop.isDesktopSupported() &&
            Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
        ) {
            runCatching { Desktop.getDesktop().open(target.toFile()) }
        }
    }

    companion object {
        fun getInstance(project: Project): MarkdownExportService =
            project.service()
    }
}

internal object MarkdownDocumentReader {
    fun read(file: VirtualFile): String = ReadAction.compute<String, RuntimeException> {
        val document = FileDocumentManager.getInstance().getDocument(file)
        document?.text ?: VfsUtilCore.loadText(file)
    }
}

internal object AtomicPdfWriter {
    fun write(target: Path, produce: (Path) -> Unit) {
        val parent = checkNotNull(target.parent) { "Target PDF has no parent: $target" }
        Files.createDirectories(parent)
        val temporary = Files.createTempFile(parent, ".${target.fileName}.", ".tmp")
        try {
            produce(temporary)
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
}
