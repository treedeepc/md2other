package cn.treedeep.md2other

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ui.JBUI
import javax.swing.JComboBox

class ExportFormatDialogTest : BasePlatformTestCase() {
    fun testUsesCompactContentWidth() {
        val dialog = ExportFormatDialog(ExportOptions.DEFAULT)
        val contentPanel = dialog.buildContentPanel()

        assertEquals(JBUI.scale(350), contentPanel.preferredSize.width)
        assertEquals(JBUI.scale(350), contentPanel.minimumSize.width)
        assertEquals(contentPanel.preferredSize.height, contentPanel.minimumSize.height)
        assertTrue(contentPanel.preferredSize.height <= JBUI.scale(60))
    }

    fun testRestoresCompactHeightAfterSelectingPng() {
        val dialog = ExportFormatDialog(ExportOptions.DEFAULT)
        val contentPanel = dialog.buildContentPanel()
        val formatChooser = contentPanel.components
            .filterIsInstance<JComboBox<*>>()
            .single { it.itemCount == ExportFormat.entries.size }
        val compactHeight = contentPanel.preferredSize.height

        formatChooser.selectedIndex = ExportFormat.PNG.ordinal
        val pngHeight = contentPanel.preferredSize.height
        formatChooser.selectedIndex = ExportFormat.DOCX.ordinal

        assertTrue(pngHeight > compactHeight)
        assertEquals(compactHeight, contentPanel.preferredSize.height)
    }
}
