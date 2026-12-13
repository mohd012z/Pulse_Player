package com.pulseplayer.app

/** Search presets, not claims of verified availability or filtered provider results. */
internal object YouTubeShortcutCatalog {
    enum class Group(val title: String) {
        MUSIC("Music & karaoke"), DRAMA("Movies & drama"), ISLAMIC("Al-Quran & Islam"),
        SPORTS("Sports & live"), LEARNING("AI & technology"), HISTORY("History & knowledge"),
        DIY("Making & DIY"), GENERAL("News & lifestyle")
    }
    data class Shortcut(val label: String, val query: String, val group: Group)
    val items = listOf(
        Shortcut("Drama Malaysia", "drama Melayu Malaysia official full episode", Group.DRAMA),
        Shortcut("Chinese short drama", "Chinese short drama official Malay subtitles", Group.DRAMA),
        Shortcut("Korean short drama", "Korean web drama official subtitles", Group.DRAMA),
        Shortcut("Arabic short drama", "مسلسلات عربية قصيرة قناة رسمية", Group.DRAMA),
        Shortcut("English short drama", "English vertical short drama official", Group.DRAMA),
        Shortcut("Movies / trailers", "official movie trailers Malaysia", Group.DRAMA),
        Shortcut("Sports highlights", "Malaysia football badminton sports official highlights", Group.SPORTS),
        Shortcut("Live sports", "sports live official broadcaster Malaysia", Group.SPORTS),
        Shortcut("Football", "football official highlights Malaysia", Group.SPORTS),
        Shortcut("Badminton", "BWF badminton official highlights", Group.SPORTS),
        Shortcut("Motorsport", "motorsport official highlights", Group.SPORTS),
        Shortcut("Nasyid", "nasyid Malaysia", Group.ISLAMIC),
        Shortcut("Al-Quran", "Al Quran full surah Mishary Rashid Alafasy", Group.ISLAMIC),
        Shortcut("Taranum", "belajar tarannum Al Quran Bayati Soba Hijaz Nahawand Malaysia", Group.ISLAMIC),
        Shortcut("Tajwid", "belajar tajwid Al Quran Malaysia", Group.ISLAMIC),
        Shortcut("Tafsir", "tafsir Al Quran bahasa Melayu", Group.ISLAMIC),
        Shortcut("Islamic lectures", "ceramah agama Malaysia", Group.ISLAMIC),
        Shortcut("Sejarah Islam", "sejarah Islam dokumentari bahasa Melayu", Group.HISTORY),
        Shortcut("Sejarah Malaysia", "sejarah Malaysia dokumentari arkib negara", Group.HISTORY),
        Shortcut("Sejarah dunia", "sejarah dunia dokumentari bahasa Melayu", Group.HISTORY),
        Shortcut("Documentaries", "documentary official full episode", Group.HISTORY),
        Shortcut("Science & space", "science space documentary official", Group.HISTORY),
        Shortcut("Radio live", "radio Malaysia live official", Group.MUSIC),
        Shortcut("Music Malaysia", "lagu Malaysia official music", Group.MUSIC),
        Shortcut("International music", "international music official music videos", Group.MUSIC),
        Shortcut("Karaoke", "karaoke instrumental Malaysia", Group.MUSIC),
        Shortcut("Aplikasi AI", "aplikasi AI ChatGPT Gemini tutorial bahasa Melayu", Group.LEARNING),
        Shortcut("Bina aplikasi AI", "build AI application tutorial open source", Group.LEARNING),
        Shortcut("AI agents", "AI agents local LLM tutorial", Group.LEARNING),
        Shortcut("Android development", "Android Kotlin app development tutorial", Group.LEARNING),
        Shortcut("Data science", "Python data science machine learning tutorial", Group.LEARNING),
        Shortcut("Robotics & electronics", "robotics electronics ESP32 Arduino tutorial", Group.DIY),
        Shortcut("Pembuatan / manufacturing", "how things are made manufacturing factory process", Group.DIY),
        Shortcut("3D printing & CAD", "3D printing CAD design tutorial", Group.DIY),
        Shortcut("Repair & troubleshooting", "electronics appliance repair troubleshooting tutorial", Group.DIY),
        Shortcut("Aviation engineering", "aircraft maintenance engineering educational", Group.DIY),
        Shortcut("Podcasts", "podcast Malaysia", Group.GENERAL),
        Shortcut("News live", "Malaysia news live official", Group.GENERAL),
        Shortcut("Cooking", "resepi masakan Malaysia", Group.GENERAL),
        Shortcut("Travel", "travel Malaysia documentary", Group.GENERAL)
    )
}
