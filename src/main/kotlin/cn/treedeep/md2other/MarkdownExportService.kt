package cn.treedeep.md2other

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.application.ReadAction
import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import java.awt.Desktop
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption

/**
 * Markdown 导出的项目级编排服务。
 *
 * 负责收集导出选项、选择目标文件、在后台完成资源解析与渲染，并通过 IDE 通知反馈结果。
 */
@Service(Service.Level.PROJECT)
class MarkdownExportService(private val project: Project) {
    fun export(file: VirtualFile) {
        // 选项和目标路径必须在 EDT 上确认，耗时处理再交给后台任务。
        val options = ExportFormatDialog(loadOptions()).choose() ?: return
        saveOptions(options)
        val format = options.format
        val target = chooseTarget(file, format, options.splitPages) ?: return
        ProgressManager.getInstance().run(object : Task.Backgroundable(
            project,
            Md2OtherBundle.message("progress.export", format.label),
            true,
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                try {
                    indicator.text = Md2OtherBundle.message("progress.reading")
                    val markdown = MarkdownDocumentReader.read(file)
                    val sourcePath = Paths.get(file.path)
                    val sourceDirectory = sourcePath.parent ?: project.basePath?.let(Paths::get)
                        ?: sourcePath

                    indicator.text = Md2OtherBundle.message("progress.rendering")
                    // 先把 Markdown 统一转成可打印 HTML，后续三种导出器共用同一份内容。
                    val rendered = MarkdownHtmlRenderer().render(
                        markdown,
                        includeBookmarks = format == ExportFormat.PDF && options.includeNavigation,
                    )
                    ImageResolver().resolve(rendered, sourceDirectory).use { images ->
                        indicator.text = Md2OtherBundle.message("progress.writing", format.label)
                        val renderWarnings = mutableListOf<String>()
                        val targets = when (format) {
                            ExportFormat.PDF -> {
                                AtomicFileWriter.write(target) { temporary ->
                                    PdfRenderer().render(images.html, temporary)
                                }
                                listOf(target)
                            }

                            ExportFormat.PNG -> PngRenderer().render(
                                images.html,
                                target,
                                options.splitPages,
                                options.dpi.toFloat(),
                            )

                            ExportFormat.DOCX -> {
                                AtomicFileWriter.write(target) { temporary ->
                                    renderWarnings += DocxRenderer().render(
                                        images.html,
                                        temporary,
                                        includeContents = options.includeNavigation,
                                    )
                                }
                                listOf(target)
                            }
                        }
                        notifySuccess(format, targets, images.warnings + renderWarnings)
                    }
                } catch (error: Exception) {
                    notifyFailure(target, error)
                }
            }
        })
    }

    private fun chooseTarget(
        file: VirtualFile,
        format: ExportFormat,
        splitPages: Boolean,
    ): Path? {
        // PNG 分页导出实际选择的是输出目录，每个页面会生成一个文件。
        if (format == ExportFormat.PNG && splitPages) {
            val descriptor = FileChooserDescriptor(
                false,
                true,
                false,
                false,
                false,
                false,
            ).withTitle(Md2OtherBundle.message("chooser.png.directory"))
            val directory = FileChooser.chooseFile(descriptor, project, file.parent) ?: return null
            return Paths.get(directory.path).resolve("${file.nameWithoutExtension}.png")
        }
        val descriptor = FileSaverDescriptor(
            Md2OtherBundle.message("chooser.export.title", format.label),
            Md2OtherBundle.message("chooser.export.description", format.label),
            format.extension,
        )
        val wrapper = FileChooserFactory.getInstance()
            .createSaveFileDialog(descriptor, project)
            .save(file.parent, "${file.nameWithoutExtension}.${format.extension}") ?: return null
        val selected = wrapper.file.toPath()
        return if (selected.fileName.toString().endsWith(".${format.extension}", ignoreCase = true)) {
            selected
        } else {
            selected.resolveSibling("${selected.fileName}.${format.extension}")
        }
    }

    private fun notifySuccess(
        format: ExportFormat,
        targets: List<Path>,
        warnings: List<String>,
    ) {
        // 通知属于 UI 操作，必须切回应用线程执行。
        ApplicationManager.getApplication().invokeLater {
            val exported = if (format == ExportFormat.PNG && targets.size > 1) {
                Md2OtherBundle.message("notification.pages", targets.size)
            } else {
                Md2OtherBundle.message("notification.exported", format.label)
            }
            val title = if (warnings.isEmpty()) {
                exported
            } else {
                Md2OtherBundle.message("notification.withWarnings", exported, warnings.size)
            }
            val notificationContent = buildString {
                if (format == ExportFormat.PNG && targets.size > 1) {
                    append(
                        Md2OtherBundle.message(
                            "notification.pagesLocation",
                            targets.size,
                            targets.first().parent,
                        ),
                    )
                } else {
                    append(targets.single())
                }
                if (warnings.isNotEmpty()) {
                    append("\n\n")
                    append(warnings.joinToString("\n"))
                }
            }
            val notification = NotificationGroupManager.getInstance()
                .getNotificationGroup("Md2Other.Export")
                .createNotification(title, notificationContent, NotificationType.INFORMATION)
            val openTarget = if (format == ExportFormat.PNG && targets.size > 1) {
                targets.first().parent ?: targets.first()
            } else {
                targets.first()
            }
            notification.addAction(
                NotificationAction.createSimpleExpiring(
                    if (format == ExportFormat.PNG && targets.size > 1) {
                        Md2OtherBundle.message("notification.open.folder")
                    } else {
                        Md2OtherBundle.message("notification.open.format", format.label)
                    },
                ) {
                    openFile(openTarget)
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
                    Md2OtherBundle.message("notification.failure", target.fileName),
                    error.message ?: error.javaClass.simpleName,
                    NotificationType.ERROR,
                )
                .notify(project)
        }
    }

    private fun openFile(target: Path) {
        if (Desktop.isDesktopSupported() &&
            Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
        ) {
            runCatching { Desktop.getDesktop().open(target.toFile()) }
        }
    }

    companion object {
        private const val FORMAT_KEY = "Md2Other.export.format"
        private const val SPLIT_PAGES_KEY = "Md2Other.export.splitPages"
        private const val DPI_KEY = "Md2Other.export.dpi"
        private const val NAVIGATION_KEY = "Md2Other.export.navigation"

        fun getInstance(project: Project): MarkdownExportService =
            project.service()
    }

    private fun loadOptions(): ExportOptions {
        // 选项保存在项目级组件中，这样同一项目的下次导出可以沿用上次设置。
        val properties = PropertiesComponent.getInstance(project)
        val format = properties.getValue(FORMAT_KEY)
            ?.let { value -> ExportFormat.entries.find { it.name == value } }
            ?: ExportOptions.DEFAULT.format
        return ExportOptions(
            format = format,
            splitPages = properties.getBoolean(
                SPLIT_PAGES_KEY,
                ExportOptions.DEFAULT.splitPages,
            ),
            dpi = properties.getInt(DPI_KEY, ExportOptions.DEFAULT.dpi),
            includeNavigation = properties.getBoolean(
                NAVIGATION_KEY,
                ExportOptions.DEFAULT.includeNavigation,
            ),
        )
    }

    private fun saveOptions(options: ExportOptions) {
        PropertiesComponent.getInstance(project).apply {
            setValue(FORMAT_KEY, options.format.name)
            setValue(SPLIT_PAGES_KEY, options.splitPages)
            setValue(DPI_KEY, options.dpi.toString())
            setValue(NAVIGATION_KEY, options.includeNavigation)
        }
    }
}

/**
 * 读取编辑器中的最新文本；存在未保存修改时也能导出当前内容。
 */
internal object MarkdownDocumentReader {
    fun read(file: VirtualFile): String =
        ReadAction.nonBlocking<String> {
            val document = FileDocumentManager.getInstance().getDocument(file)
            document?.text ?: VfsUtilCore.loadText(file)
        }.executeSynchronously()
}

/**
 * 先写入同目录临时文件，再原子替换目标文件，避免渲染失败时留下半个文件。
 */
internal object AtomicFileWriter {
    fun write(target: Path, produce: (Path) -> Unit) {
        val parent = checkNotNull(target.parent) { "Target file has no parent: $target" }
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
