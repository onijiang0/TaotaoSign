package com.mangi.taotaosign.ui

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class SettingsLayoutTest {
    @Test fun navigationAndContentUseTheSameSurface() {
        val layoutDir = File("src/main/res/layout")
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val activity = factory.newDocumentBuilder().parse(File(layoutDir, "activity_settings.xml"))
        val content = factory.newDocumentBuilder().parse(File(layoutDir, "fragment_settings_list.xml"))
        val android = "http://schemas.android.com/apk/res/android"
        val surface = content.documentElement.getAttributeNS(android, "background")
        val rail = activity.getElementsByTagName("androidx.recyclerview.widget.RecyclerView").item(0)
        assertEquals(surface, activity.documentElement.getAttributeNS(android, "background"))
        assertEquals(surface, rail.attributes.getNamedItemNS(android, "background").nodeValue)
    }

    @Test fun categoryLabelsFitInsideTheirNavigationRail() {
        val layoutDir = File("src/main/res/layout")
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val main = factory.newDocumentBuilder().parse(File(layoutDir, "activity_settings.xml"))
        val tab = factory.newDocumentBuilder().parse(File(layoutDir, "item_tab.xml"))
        val android = "http://schemas.android.com/apk/res/android"
        val rail = main.getElementsByTagName("androidx.recyclerview.widget.RecyclerView").item(0)
        val attrs = rail.attributes
        val width = attrs.getNamedItemNS(android, "layout_width").nodeValue.removeSuffix("dp").toFloat()
        val minWidth = tab.documentElement.getAttributeNS(android, "minWidth")
        assertTrue("Category minimum width must not exceed navigation rail", minWidth.isEmpty() || minWidth.removeSuffix("dp").toFloat() <= width)
    }
}
