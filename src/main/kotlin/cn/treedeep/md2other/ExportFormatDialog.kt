package cn.treedeep.md2other

import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import java.awt.BorderLayout
import java.awt.CardLayout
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
    private val dpiChooser = ComboBox(SUPPORTED_DPI.map(Int::toString).toTypedArray())
    private val navigation = JCheckBox("Include navigation", true)
    private val cards = JPanel(CardLayout())
    private val explanation = JLabel()

    init {
        title = "Export Markdown"
        setOKButtonText("Continue")
        isResizable = false
        formatChooser.selectedIndex = initialOptions.format.ordinal
        singleImage.isSelected = !initialOptions.splitPages
        dpiChooser.selectedItem = initialOptions.dpi
            .takeIf { it in SUPPORTED_DPI }
            ?.toString()
        navigation.isSelected = initialOptions.includeNavigation
        singleImage.addActionListener { updateDpiChoices() }
        init()
    }

    override fun createCenterPanel(): JComponent {
        val formatRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0))
        formatRow.add(JLabel("Format:"))
        formatRow.add(formatChooser)

        val pngOptions = JPanel(GridLayout(0, 2, 8, 8)).apply {
            add(JLabel("Single image:"))
            add(singleImage)
            add(JLabel("DPI:"))
            add(dpiChooser)
        }
        val navigationOptions = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            add(navigation)
        }
        cards.add(pngOptions, ExportFormat.PNG.name)
        cards.add(navigationOptions, "NAVIGATION")

        formatChooser.addActionListener { updateOptions() }
        updateOptions()

        return JPanel(BorderLayout(0, 8)).apply {
            border = BorderFactory.createEmptyBorder(12, 12, 12, 12)
            add(formatRow, BorderLayout.NORTH)
            add(cards, BorderLayout.CENTER)
            add(explanation, BorderLayout.SOUTH)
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

    private fun updateOptions() {
        val format = ExportFormat.entries[formatChooser.selectedIndex]
        if (format == ExportFormat.PNG) {
            (cards.layout as CardLayout).show(cards, ExportFormat.PNG.name)
            updateDpiChoices()
            explanation.text = "Unchecking single image creates one PNG per page."
        } else {
            (cards.layout as CardLayout).show(cards, "NAVIGATION")
            navigation.text = if (format == ExportFormat.PDF) {
                "Include heading bookmarks"
            } else {
                "Include table of contents"
            }
            explanation.text = "Navigation can be changed for the next export."
        }
    }

    private fun updateDpiChoices() {
        val options = if (singleImage.isSelected) SINGLE_IMAGE_DPI else ALL_DPI
        val selected = dpiChooser.selectedItem?.toString()?.toIntOrNull()
        val fallback = if (singleImage.isSelected) 200 else 300
        dpiChooser.removeAllItems()
        options.forEach { dpiChooser.addItem(it.toString()) }
        dpiChooser.selectedItem = (selected?.takeIf { it in options } ?: fallback).toString()
    }

    private companion object {
        val SINGLE_IMAGE_DPI = listOf(72, 96, 150, 200)
        val ALL_DPI = listOf(72, 96, 150, 200, 300)
        val SUPPORTED_DPI = ALL_DPI
    }
}
