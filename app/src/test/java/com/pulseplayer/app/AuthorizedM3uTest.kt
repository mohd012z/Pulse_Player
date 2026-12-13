package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test

class AuthorizedM3uTest {
    @Test fun groupsAndUniqueUrls() {
        val result = AuthorizedM3u.parse("""#EXTM3U
#EXTINF:-1 group-title="News",Example News
https://example.org/live.m3u8
#EXTINF:-1,Film
https://example.org/movie.mp4
#EXTINF:-1,Duplicate
https://example.org/movie.mp4
""")
        assertEquals(2, result.channels.size)
        assertEquals("News", result.channels[0].group)
        assertEquals("Example News", result.channels[0].title)
        assertEquals(AuthorizedM3u.Format.HLS, result.channels[0].format)
        assertEquals(AuthorizedM3u.Format.FILE, result.channels[1].format)
    }
    @Test fun unsupportedEntriesRejected() {
        val result = AuthorizedM3u.parse("""#EXTM3U
http://example.org/movie.mp4
https://127.0.0.1/movie.mp4
https://user@example.org/live.m3u8
https://example.org/live.m3u8?token=x
https://example.org/page
#EXTINF:-1,Unsupported options
#KODIPROP:example=value
https://example.org/other.m3u8
""")
        assertTrue(result.channels.isEmpty())
        assertEquals(6, result.skipped)
    }
    @Test fun limitsAndManifestSeparation() {
        assertTrue(runCatching { AuthorizedM3u.parse("#EXTM3U\n#EXT-X-TARGETDURATION:4\nsegment.ts") }.isFailure)
        assertTrue(runCatching { AuthorizedM3u.parse("#EXTM3Uwrong") }.isFailure)
        assertTrue(runCatching { AuthorizedM3u.parse("#EXTM3U\n" + "a".repeat(AuthorizedM3u.MAX_BYTES)) }.isFailure)
        assertEquals(500, AuthorizedM3u.parse("#EXTM3U\n" + (1..501).joinToString("\n") { "https://example.org/$it.m3u8" }).channels.size)
        assertEquals(AuthorizedM3u.Format.DASH, AuthorizedM3u.parse("\uFEFF#EXTM3U\nhttps://example.org/live.mpd").channels.single().format)
    }
}
