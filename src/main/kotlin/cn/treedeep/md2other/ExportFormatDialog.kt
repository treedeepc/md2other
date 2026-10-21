package cn.treedeep.md2other

import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.GridLayout
import javax.swing.BorderFactory
import javax.swing.JCheckBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel

internal enum class ExportFormat(
    val label: String,
    val extension: String,
) {
    PDF("PDF", "pdf"),
    PNG("PNG", "png"),
    DOCX("Word", "docx"),
}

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

internal class ExportFormatDialog(
    private val initialOptions: ExportOptions,
) : DialogWrapper(true) {
    private val formatChooser = ComboBox(arrayOf("PDF", "PNG", "Word"))
    private val singleImage = JCheckBox("Merge all pages into one PNG", true)
    private val dpiChooser = ComboBox(arrayOf("72", "96", "150", "200", "300"))
    private val navigation = JCheckBox("Table of contents / bookmarks", true)

    init {
        title = "Export to X"
        setOKButtonText("Continue")
        isResizable = false
        formatChooser.selectedIndex = initialOptions.format.ordinal
        singleImage.isSelected = !initialOptions.splitPages
        dpiChooser.selectedItem = initialOptions.dpi.toString()
        navigation.isSelected = initialOptions.includeNavigation
        init()
    }

    override fun createCenterPanel(): JComponent {
        val formatRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0))
        formatRow.add(JLabel("Format:"))
        formatRow.add(formatChooser)

        val pngOptions = JPanel(GridLayout(0, 2, 8, 8))
        pngOptions.add(JLabel("Single image:"))
        pngOptions.add(singleImage)
        pngOptions.add(JLabel("DPI:"))
        pngOptions.add(dpiChooser)
        pngOptions.add(JLabel("Navigation:"))
        pngOptions.add(navigation)

        formatChooser.addActionListener { updatePngOptions() }
        updatePngOptions()

        return JPanel(BorderLayout(0, 8)).apply {
            border = BorderFactory.createEmptyBorder(12, 12, 12, 12)
            add(formatRow, BorderLayout.NORTH)
            add(pngOptions, BorderLayout.CENTER)
            add(
                JLabel("Unchecking single image creates one PNG per page."),
                BorderLayout.SOUTH,
            )
        }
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

    private fun updatePngOptions() {
        val isPng = formatChooser.selectedIndex == ExportFormat.PNG.ordinal
        singleImage.isEnabled = isPng
        dpiChooser.isEnabled = isPng
        navigation.isEnabled = !isPng
    }
}
