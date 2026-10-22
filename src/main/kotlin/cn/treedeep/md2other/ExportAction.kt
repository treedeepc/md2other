package cn.treedeep.md2other

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.PlatformDataKeys
import com.intellij.openapi.vfs.VirtualFile

/**
 * 在项目树、编辑器或预览器右键菜单中触发 Markdown 导出。
 */
class ExportAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = markdownFile(event) ?: return
        MarkdownExportService.getInstance(project).export(file)
    }

    override fun update(event: AnActionEvent) {
        event.presentation.isEnabledAndVisible = markdownFile(event) != null
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    private fun markdownFile(event: AnActionEvent): VirtualFile? {
        // 多选时菜单含义不明确，因此只在恰好选中一个文件时启用。
        val selected = event.getData(CommonDataKeys.VIRTUAL_FILE_ARRAY)
        if (selected != null && selected.size != 1) return null
        val file = event.getData(CommonDataKeys.VIRTUAL_FILE)
            ?: event.getData(CommonDataKeys.PSI_FILE)?.virtualFile
            ?: event.getData(PlatformDataKeys.FILE_EDITOR)?.file
            ?: return null
        if (file.isDirectory) return null
        return file.takeIf {
            it.extension?.lowercase() in setOf("md", "markdown")
        }
    }
}
