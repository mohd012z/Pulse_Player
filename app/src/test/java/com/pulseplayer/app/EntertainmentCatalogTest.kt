package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test

class EntertainmentCatalogTest {
    @Test fun everyLanguageHasPublicAndSearchRoutes() {
        EntertainmentCatalog.Group.entries.forEach { group ->
            val entries = EntertainmentCatalog.forGroup(group)
            assertTrue(entries.any { it.route == EntertainmentCatalog.Route.YOUTUBE_SEARCH })
            assertTrue(entries.any { it.route == EntertainmentCatalog.Route.YOUTUBE_CHANNEL })
            assertTrue(entries.any { it.route == EntertainmentCatalog.Route.EXTERNAL })
        }
    }
    @Test fun fixedRoutesUseHttpsAndChannelsAreUnique() {
        assertTrue(EntertainmentCatalog.entries.filter { it.route != EntertainmentCatalog.Route.YOUTUBE_SEARCH }.all { it.target.startsWith("https://") })
        assertTrue(EntertainmentCatalog.youtubeChannels.all { it.startsWith("https://www.youtube.com/") })
        assertEquals(EntertainmentCatalog.entries.count { it.route == EntertainmentCatalog.Route.YOUTUBE_CHANNEL }, EntertainmentCatalog.youtubeChannels.size)
    }
}
