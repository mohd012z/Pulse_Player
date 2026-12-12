package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class StreamingDirectoryTest {
    @Test fun categoriesAreNonemptyAndDisjoint() {
        val groups = StreamingDirectory.musicCategories + StreamingDirectory.videoCategories
        assertEquals(StreamingDirectory.Category.entries.toSet(), groups.toSet())
        assertEquals(groups.size, groups.distinct().size)
        assertTrue(groups.all { StreamingDirectory.forCategory(it).isNotEmpty() })
    }
    @Test fun destinationsUseHttpsWithoutCredentials() {
        val items = StreamingDirectory.entries
        assertEquals(items.size, items.map { it.name }.distinct().size)
        assertTrue(items.all { entry ->
            val uri = URI(entry.url)
            uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
        })
    }
    @Test fun onlySupportedBrowserProvidersUseInternalGateway() {
        assertEquals(setOf("Spotify", "JOOX", "YouTube Music"),
            StreamingDirectory.entries.mapNotNull { it.browserProvider }.toSet())
    }
}
