package com.pulseplayer.app
import org.junit.Assert.*
import org.junit.Test
class YouTubeShortcutCatalogTest {
    @Test fun allShortcutsAreUniqueAndHaveSearchTerms() {
        val items = YouTubeShortcutCatalog.items
        assertEquals(14, items.size)
        assertEquals(items.size, items.map { it.label }.distinct().size)
        assertTrue(items.all { it.query.isNotBlank() && it.query.length <= 160 && !it.query.contains("://") })
    }
    @Test fun requiredCategoriesRemainAvailable() {
        val labels = YouTubeShortcutCatalog.items.map { it.label }
        assertTrue(labels.containsAll(listOf("Drama Malaysia", "Chinese short drama", "Live sports", "Nasyid", "Al-Quran", "Radio live")))
    }
}
