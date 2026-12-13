package com.pulseplayer.app

/** First-party destinations only. External apps keep ownership of playback and authentication. */
internal object StreamingDirectory {
    enum class Category(val title: String) {
        MUSIC("Music streaming"), HIFI("Hi-Fi music"), INDEPENDENT("Independent music"),
        MOVIES("Movies & series"), ASIAN("Asian drama"), ANIME("Anime"), LIVE("Live TV & sports"),
        SHORT("Short drama")
    }
    data class Entry(val name: String, val url: String, val category: Category, val browserProvider: String? = null)
    val entries = listOf(
        Entry("Spotify", "https://open.spotify.com/", Category.MUSIC, "Spotify"),
        Entry("JOOX", "https://www.joox.com/", Category.MUSIC, "JOOX"),
        Entry("YouTube Music", "https://music.youtube.com/", Category.MUSIC, "YouTube Music"),
        Entry("Apple Music", "https://music.apple.com/my/new", Category.MUSIC),
        Entry("Deezer", "https://www.deezer.com/", Category.MUSIC),
        Entry("TIDAL", "https://tidal.com/", Category.HIFI),
        Entry("SoundCloud", "https://soundcloud.com/", Category.INDEPENDENT),
        Entry("Bandcamp", "https://bandcamp.com/", Category.INDEPENDENT),
        Entry("Audiomack", "https://audiomack.com/", Category.INDEPENDENT),
        Entry("Netflix", "https://www.netflix.com/my", Category.MOVIES),
        Entry("Prime Video", "https://www.primevideo.com/-/ms_MY/", Category.MOVIES),
        Entry("Disney+", "https://www.disneyplus.com/ms-my", Category.MOVIES),
        Entry("HBO Max", "https://www.hbomax.com/my/ms", Category.MOVIES),
        Entry("TV5MONDEplus · films", "https://www.tv5mondeplus.com/en/films", Category.MOVIES),
        Entry("MBC Shahid · Arabic", "https://shahid.mbc.net/", Category.MOVIES),
        Entry("iQIYI", "https://www.iq.com/?lang=ms_my", Category.ASIAN),
        Entry("Viu", "https://www.viu.com/ott/viuscene/trending/malaysia/", Category.ASIAN),
        Entry("WeTV", "https://wetv.vip/en", Category.ASIAN),
        Entry("Rakuten Viki", "https://www.viki.com/", Category.ASIAN),
        Entry("Crunchyroll", "https://www.crunchyroll.com/", Category.ANIME),
        Entry("RTM Klik", "https://rtmklik.rtm.gov.my/", Category.LIVE),
        Entry("Tonton", "https://stream.tonton.com.my/my/", Category.LIVE),
        Entry("sooka", "https://sooka.my/", Category.LIVE),
        Entry("Astro GO · subscription access", "https://astrogo.astro.com.my/", Category.LIVE),
        Entry("Astro AWANI · official news", "https://www.astroawani.com/", Category.LIVE),
        Entry("ReelShort", "https://www.reelshort.com/", Category.SHORT),
        Entry("NetShort", "https://netshort.com/ms", Category.SHORT),
        Entry("GoodShort", "https://www.goodshort.com/dramas/playlets", Category.SHORT)
    )
    val musicCategories = listOf(Category.MUSIC, Category.HIFI, Category.INDEPENDENT)
    val videoCategories = listOf(Category.MOVIES, Category.ASIAN, Category.ANIME, Category.LIVE, Category.SHORT)
    fun forCategory(category: Category) = entries.filter { it.category == category }
}
