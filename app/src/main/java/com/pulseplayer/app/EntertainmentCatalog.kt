package com.pulseplayer.app

/** Curated public entry points, not a scraped video catalog. */
internal object EntertainmentCatalog {
    enum class Group(val title: String) { CHINESE("Chinese"), KOREAN("Korean"), MALAY("Malay"), ARABIC("Arabic"), ENGLISH("English") }
    enum class Route { YOUTUBE_CHANNEL, YOUTUBE_SEARCH, EXTERNAL }
    data class Entry(val title: String, val target: String, val route: Route, val group: Group)
    val entries = listOf(
        Entry("iQIYI Short Drama", "https://www.youtube.com/channel/UCveGI-zV3j9LtHhrL-X-aNg", Route.YOUTUBE_CHANNEL, Group.CHINESE),
        Entry("Chinese micro-drama search", "Chinese short drama official Malay English subtitles", Route.YOUTUBE_SEARCH, Group.CHINESE),
        Entry("iQIYI · drama catalog", "https://www.iq.com/drama?lang=ms_my", Route.EXTERNAL, Group.CHINESE),
        Entry("KBS World TV", "https://www.youtube.com/channel/UC5BMQOsAB8hKUyHu9KI6yig", Route.YOUTUBE_CHANNEL, Group.KOREAN),
        Entry("Korean short drama search", "Korean web drama short series official English subtitles", Route.YOUTUBE_SEARCH, Group.KOREAN),
        Entry("iQIYI · Korean dramas", "https://www.iq.com/kdrama?lang=ms_my", Route.EXTERNAL, Group.KOREAN),
        Entry("iQIYI Malaysia", "https://www.youtube.com/channel/UChb0JSDGfsffclCj_VfgyMA", Route.YOUTUBE_CHANNEL, Group.MALAY),
        Entry("Drama pendek Melayu", "drama pendek Melayu Malaysia saluran rasmi", Route.YOUTUBE_SEARCH, Group.MALAY),
        Entry("Tonton · Malaysia", "https://stream.tonton.com.my/my/", Route.EXTERNAL, Group.MALAY),
        Entry("iQIYI Arabic", "https://www.youtube.com/@iQIYIArabic", Route.YOUTUBE_CHANNEL, Group.ARABIC),
        Entry("Arabic short drama search", "مسلسلات عربية قصيرة قناة رسمية", Route.YOUTUBE_SEARCH, Group.ARABIC),
        Entry("MBC Shahid", "https://shahid.mbc.net/en/hub/bundles-landing", Route.EXTERNAL, Group.ARABIC),
        Entry("ReelShort", "https://www.youtube.com/channel/UCTP044C5E93eiI0xFM6eVUQ", Route.YOUTUBE_CHANNEL, Group.ENGLISH),
        Entry("DramaBox official channel", "https://www.youtube.com/@dramaboxapp", Route.YOUTUBE_CHANNEL, Group.ENGLISH),
        Entry("English short drama search", "English vertical short drama official", Route.YOUTUBE_SEARCH, Group.ENGLISH),
        Entry("ReelShort · catalog", "https://www.reelshort.com/", Route.EXTERNAL, Group.ENGLISH),
        Entry("NetShort · Malay catalog", "https://netshort.com/ms", Route.EXTERNAL, Group.MALAY),
        Entry("GoodShort · catalog", "https://www.goodshort.com/dramas/playlets", Route.EXTERNAL, Group.ENGLISH)
    )
    val youtubeChannels = entries.filter { it.route == Route.YOUTUBE_CHANNEL }.map { it.target }.toSet()
    fun forGroup(group: Group) = entries.filter { it.group == group }
}
