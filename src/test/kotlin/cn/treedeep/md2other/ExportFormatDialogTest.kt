package cn.treedeep.md2other

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ui.JBUI

class ExportFormatDialogTest : BasePlatformTestCase() {
    fun testUsesCompactContentWidth() {
        val dialog = ExportFormatDialog(ExportOptions.DEFAULT)
        val contentPanel = dialog.buildContentPanel()

        assertEquals(JBUI.scale(350), contentPanel.preferredSize.width)
        assertEquals(JBUI.scale(350), contentPanel.minimumSize.width)
        assertEquals(contentPanel.preferredSize.height, contentPanel.minimumSize.height)
        assertTrue(contentPanel.preferredSize.height <= JBUI.scale(60))
    }
}
