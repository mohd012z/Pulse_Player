package com.pulseplayer.app
import org.junit.Assert.*
import org.junit.Test

class PublicCatalogPolicyTest {
    @Test fun queryBounds() {
        assertNull(PublicCatalogPolicy.query(" "))
        assertNull(PublicCatalogPolicy.query("x".repeat(101)))
        assertEquals("song", PublicCatalogPolicy.query(" song "))
    }
    @Test fun onlyExpectedHttpsDestinations() {
        val source = PublicCatalogPolicy.Source.SONGS
        assertNotNull(PublicCatalogPolicy.link(source, "https://music.apple.com/my/album/test/123"))
        assertNull(PublicCatalogPolicy.link(source, "http://music.apple.com/"))
        assertNull(PublicCatalogPolicy.link(source, "https://music.apple.com.example.org/"))
        assertNull(PublicCatalogPolicy.link(source, "https://user@music.apple.com/"))
        assertNull(PublicCatalogPolicy.link(source, "https://music.apple.com:8888/"))
        assertNull(PublicCatalogPolicy.link(source, "https://www.tvmaze.com/shows/1/test"))
        assertNotNull(PublicCatalogPolicy.link(PublicCatalogPolicy.Source.SERIES, "https://www.tvmaze.com/shows/1/test"))
    }
}
