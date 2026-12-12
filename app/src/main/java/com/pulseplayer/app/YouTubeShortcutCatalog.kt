package com.pulseplayer.app

/** Public search presets; no scraping, stream extraction, or claim of live availability. */
internal object YouTubeShortcutCatalog {
    data class Shortcut(val label: String, val query: String)
    val items = listOf(
        Shortcut("Drama Malaysia", "drama Melayu Malaysia official full episode"),
        Shortcut("Chinese short drama", "Chinese short drama official Malay subtitles"),
        Shortcut("Sports highlights", "Malaysia football badminton sports official highlights"),
        Shortcut("Live sports", "sports live official broadcaster Malaysia"),
        Shortcut("Nasyid", "nasyid Malaysia"),
        Shortcut("Al-Quran", "Al Quran full surah Mishary Rashid Alafasy"),
        Shortcut("Radio live", "radio Malaysia live official"),
        Shortcut("Music Malaysia", "lagu Malaysia official music"),
        Shortcut("International music", "international music official music videos"),
        Shortcut("Karaoke", "karaoke instrumental Malaysia"),
        Shortcut("Islamic lectures", "ceramah agama Malaysia"),
        Shortcut("Podcasts", "podcast Malaysia"),
        Shortcut("News live", "Malaysia news live official"),
        Shortcut("Documentaries", "documentary official full episode")
    )
}
