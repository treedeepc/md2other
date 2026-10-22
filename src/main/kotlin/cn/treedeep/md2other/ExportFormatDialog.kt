package cn.treedeep.md2other

import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.util.ui.JBUI
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.JCheckBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel

/**
 * 插件支持的导出格式，扩展名同时用于保存对话框的默认过滤。
 */
internal enum class ExportFormat(
    val extension: String,
) {
    PDF("pdf"),
    PNG("png"),
    DOCX("docx");

    val label: String
        get() = Md2OtherBundle.message("format.${name.lowercase()}")
}

/**
 * 导出对话框中可持久化的选项。
 */
internal data class ExportOptions(
    val format: ExportFormat,
    val splitPages: Boolean,
    val dpi: Int,
    val includeNavigation: Boolean,
) {
    companion object {
        val DEFAULT = ExportOptions(
            format = ExportFormat.PDF,
            splitPages = false,
            dpi = 150,
            includeNavigation = true,
        )
    }
}

/**
 * 导出前选择格式和参数的统一入口。
 *
 * 三种格式共用固定宽度和高度，避免切换格式时窗口跳动；不可用的选项按需隐藏。
 */
internal class ExportFormatDialog(
    private val initialOptions: ExportOptions,
) : DialogWrapper(true) {
    private val formatChooser = ComboBox(
        ExportFormat.entries.map(ExportFormat::label).toTypedArray(),
    )
    private val singleImage = JCheckBox(
        Md2OtherBundle.message("dialog.png.singleImage.option"),
        true,
    )
    private val dpiChooser = ComboBox(SUPPORTED_DPI.map(Int::toString).toTypedArray())
    private val navigation = JCheckBox("", true)
    private val formatLabel = JLabel(Md2OtherBundle.message("dialog.format.label"))
    private val singleImageLabel = JLabel(Md2OtherBundle.message("dialog.png.singleImage.label"))
    private val dpiLabel = JLabel(Md2OtherBundle.message("dialog.png.dpi.label"))
    private val navigationLabel = JLabel(Md2OtherBundle.message("dialog.navigation.label"))
    private val explanation = JLabel()
    private lateinit var content: JPanel
    private var pngContentHeight = 0

    init {
        setOKButtonText(Md2OtherBundle.message("dialog.continue"))
        setCancelButtonText(Md2OtherBundle.message("dialog.cancel"))
        isResizable = false
        formatChooser.selectedIndex = initialOptions.format.ordinal
        singleImage.isSelected = !initialOptions.splitPages
        dpiChooser.selectedItem = initialOptions.dpi
            .takeIf { it in SUPPORTED_DPI }
            ?.toString()
        navigation.isSelected = initialOptions.includeNavigation
        singleImage.addActionListener { updateDpiChoices() }
        init()
        // 布局完成后再设置标题，确保 macOS 根据最终窗口宽度重新计算标题位置。
        title = Md2OtherBundle.message("dialog.title")
    }

    override fun createCenterPanel(): JComponent = buildContentPanel()

    internal fun buildContentPanel(): JPanel {
        content = JPanel(GridBagLayout()).apply {
            border = BorderFactory.createEmptyBorder(8, 20, 8, 20)
        }
        addRow(0, formatLabel, formatChooser, GridBagConstraints.HORIZONTAL, 1.0)
        addRow(1, singleImageLabel, singleImage, GridBagConstraints.NONE, 0.0)
        addRow(2, dpiLabel, dpiChooser, GridBagConstraints.HORIZONTAL, 1.0)
        addRow(3, navigationLabel, navigation, GridBagConstraints.NONE, 0.0)
        content.add(
            explanation,
            GridBagConstraints().apply {
                gridx = 0
                gridy = 4
                gridwidth = 2
                weightx = 1.0
                fill = GridBagConstraints.HORIZONTAL
                anchor = GridBagConstraints.WEST
                insets = Insets(4, 0, 0, 0)
            },
        )
        content.add(
            Box.createVerticalGlue(),
            GridBagConstraints().apply {
                gridx = 0
                gridy = 5
                gridwidth = 2
                weighty = 1.0
                fill = GridBagConstraints.BOTH
            },
        )

        formatChooser.addActionListener { updateOptions() }
        navigation.text = Md2OtherBundle.message("dialog.navigation.pdf")
        explanation.text = Md2OtherBundle.message("dialog.png.explanation")
        // 以参考图为准，PNG 内容区在自然高度上减少 20 逻辑像素。
        pngContentHeight = content.preferredSize.height - JBUI.scale(20)
        updateOptions()
        return content
    }

    fun choose(): ExportOptions? {
        if (!showAndGet()) return null
        return ExportOptions(
            format = ExportFormat.entries[formatChooser.selectedIndex],
            splitPages = !singleImage.isSelected,
            dpi = dpiChooser.selectedItem.toString().toInt(),
            includeNavigation = navigation.isSelected,
        )
    }

    private fun updateOptions() {
        // PNG 使用图片专用选项，PDF 和 Word 使用导航选项。
        val format = ExportFormat.entries[formatChooser.selectedIndex]
        val isPng = format == ExportFormat.PNG
        singleImageLabel.isVisible = isPng
        singleImage.isVisible = isPng
        dpiLabel.isVisible = isPng
        dpiChooser.isVisible = isPng
        navigationLabel.isVisible = !isPng
        navigation.isVisible = !isPng
        if (isPng) {
            updateDpiChoices()
            explanation.text = Md2OtherBundle.message("dialog.png.explanation")
        } else {
            navigation.text = if (format == ExportFormat.PDF) {
                Md2OtherBundle.message("dialog.navigation.pdf")
            } else {
                Md2OtherBundle.message("dialog.navigation.docx")
            }
            explanation.text = Md2OtherBundle.message("dialog.navigation.explanation")
        }
        content.revalidate()
        updateContentHeight(format)
        content.repaint()
    }

    private fun updateContentHeight(format: ExportFormat) {
        // PDF/Word 行数较少，额外缩短内容区，让说明文字到按钮的距离与 PNG 一致。
        val contentHeight = if (format == ExportFormat.PNG) {
            pngContentHeight
        } else {
            pngContentHeight - JBUI.scale(40)
        }
        val dialogSize = Dimension(JBUI.scale(DIALOG_WIDTH), contentHeight)
        if (content.preferredSize == dialogSize && content.minimumSize == dialogSize) return

        content.preferredSize = dialogSize
        content.minimumSize = dialogSize
        if (window?.isShowing == true) {
            pack()
            // macOS 的弹窗实现可能保留切换前尺寸，显式回写首选尺寸确保能够缩小。
            val preferredSize = preferredSize
            window?.setSize(preferredSize.width, preferredSize.height)
        }
    }

    private fun addRow(
        row: Int,
        label: JLabel,
        component: JComponent,
        fill: Int,
        weightX: Double,
    ) {
        content.add(
            label,
            GridBagConstraints().apply {
                gridx = 0
                gridy = row
                weightx = 0.0
                this.fill = GridBagConstraints.NONE
                anchor = GridBagConstraints.WEST
                insets = Insets(3, 0, 3, 12)
            },
        )
        content.add(
            component,
            GridBagConstraints().apply {
                gridx = 1
                gridy = row
                weightx = weightX
                this.fill = fill
                anchor = GridBagConstraints.WEST
                insets = Insets(3, 0, 3, 0)
            },
        )
    }

    private fun updateDpiChoices() {
        // 单张长图限制在 200 DPI，降低超大文档超过图片高度上限的概率。
        val options = if (singleImage.isSelected) SINGLE_IMAGE_DPI else ALL_DPI
        val selected = dpiChooser.selectedItem?.toString()?.toIntOrNull()
        val fallback = if (singleImage.isSelected) 200 else 300
        dpiChooser.removeAllItems()
        options.forEach { dpiChooser.addItem(it.toString()) }
        dpiChooser.selectedItem = (selected?.takeIf { it in options } ?: fallback).toString()
    }

    private companion object {
        const val DIALOG_WIDTH = 350
        val SINGLE_IMAGE_DPI = listOf(72, 96, 150, 200)
        val ALL_DPI = listOf(72, 96, 150, 200, 300)
        val SUPPORTED_DPI = ALL_DPI
    }
}
