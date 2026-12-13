package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Responsive Cinema landing page. Honest empty states until licensed catalog is connected. */
class CinemaActivity : Activity() {
    private val bg = 0xFF0B0E18.toInt()
    private val panel = 0xFF20283A.toInt()
    private val accent = 0xFF8C5CF6.toInt()
    private lateinit var body: LinearLayout
    private var selected = "Trending"
    private var query = ""
    private fun dp(v:Int) = (v * resources.displayMetrics.density + .5f).toInt()
    private fun tv() = (getSystemService(UI_MODE_SERVICE) as android.app.UiModeManager)
        .currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    private fun text(value:String,size:Float = 16f) = TextView(this).apply {
        text = value; textSize = size; setTextColor(Color.WHITE)
        setPadding(dp(10),dp(8),dp(10),dp(8))
    }
    private fun button(value:String, click:()->Unit) = Button(this).apply {
        text = value; isAllCaps = false; setTextColor(Color.WHITE)
        textSize = if(tv()) 17f else 13f
        minHeight = dp(if(tv()) 60 else 48)
        isFocusable = true; setOnClickListener { click() }
        background = GradientDrawable().apply {
            setColor(panel); cornerRadius = dp(12).toFloat()
            setStroke(dp(1),0xFF364055.toInt())
        }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        selected = savedInstanceState?.getString("category") ?: "Explore"
        query = savedInstanceState?.getString("query").orEmpty()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
            setPadding(dp(12),dp(12),dp(12),dp(12))
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                view.setPadding(dp(12) + bars.left, dp(12) + bars.top, dp(12) + bars.right, dp(12) + bars.bottom)
                insets
            }
        }
        val title = text("▶  PULSE CINEMA",if(tv()) 27f else 21f)
        val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heading.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(button("Ratings") { showSettings() }, LinearLayout.LayoutParams(dp(88), dp(48)))
        root.addView(heading)
        val search = EditText(this).apply {
            hint = "Search movie / TV title"; setSingleLine(true)
            setTextColor(Color.WHITE); setHintTextColor(0xFFB6BCCB.toInt())
            setText(query); minHeight = dp(if(tv()) 60 else 48)
            setOnEditorActionListener { _, _, _ ->
                query = text.toString().trim()
                showSearchOptions(query)
                true
            }
        }
        val searchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        searchRow.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        searchRow.addView(button("Search") { query = search.text.toString().trim(); showSearchOptions(query) }, LinearLayout.LayoutParams(dp(80), dp(48)))
        root.addView(searchRow)
        val scroller = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroller.addView(body)
        root.addView(scroller,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        render()
    }
    override fun onSaveInstanceState(outState:Bundle) {
        outState.putString("category",selected)
        outState.putString("query",query)
        super.onSaveInstanceState(outState)
    }
    private fun openProvider(provider: String) {
        startActivity(Intent(this, ProviderBrowserActivity::class.java).putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, provider))
    }
    private fun openOnline(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    }
    private fun render() {
        body.removeAllViews()
        val categories = listOf("Explore", "Movies", "TV Series", "Anime", "Short Drama", "Live TV", "Sports", "Asian Drama", "Arabic", "English", "Kids", "Education", "Music", "Novels", "Western", "Games", "Fight Zone")
        val horizontal = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        categories.forEach { name ->
            chips.addView(button(name) { selected = name; render() }.apply {
                if (name == selected) setTextColor(0xFF75E2C0.toInt())
            }, LinearLayout.LayoutParams(dp(if(tv()) 150 else 112), dp(48)).apply { marginEnd = dp(5) })
        }
        horizontal.addView(chips)
        body.addView(horizontal)
        body.addView(text(if (selected == "Trending") "Explore" else selected, 20f))
        body.addView(text("Official sources · availability and access vary", 12f))
        val compact = AdaptiveUiPolicy.compact(resources.configuration.screenWidthDp, resources.configuration.screenHeightDp, tv())
        val columns = if (compact) 3 else 2
        var currentRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        body.addView(currentRow)
        fun card(title: String, click: () -> Unit) {
            if (currentRow.childCount >= columns) {
                currentRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                body.addView(currentRow)
            }
            currentRow.addView(button(title, click).apply { maxLines = 2 }, LinearLayout.LayoutParams(0, dp(if(tv()) 64 else 52), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        fun external(title: String, url: String) = card(title + " · app/web") { EntertainmentRouter.external(this, url) }
        fun searchYouTube(title: String, query: String) = card(title + " · YouTube") {
            startActivity(Intent(this, ProviderBrowserActivity::class.java)
                .putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, "YouTube")
                .putExtra(ProviderBrowserActivity.EXTRA_SEARCH, query))
        }
        fun group(group: EntertainmentCatalog.Group) {
            EntertainmentCatalog.forGroup(group).forEach { entry ->
                card(entry.title) { EntertainmentRouter.open(this, entry) }
            }
        }
        when (selected) {
            "Short Drama" -> {
                card("Browse by language") { startActivity(Intent(this, StoryHubActivity::class.java)) }
                card("Short drama platforms") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.SHORT) }
            }
            "Novels" -> card("Open Pulse Stories") { startActivity(Intent(this, StoryHubActivity::class.java)) }
            "Movies" -> {
                card("Where to watch · Malaysia") { EntertainmentRouter.external(this, "https://www.justwatch.com/my/movies") }
                card("Free / ad-supported movies") { EntertainmentRouter.external(this, "https://www.justwatch.com/my/movies?monetization_types=ads%2Cfree") }
                card("Public movies · WikiFlix") { openProvider("WikiFlix") }
                card("Classic film collections") { showPublicFilmSources() }
                card("Movies & series streaming") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.MOVIES) }
                card("Asian drama streaming") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.ASIAN) }
                searchYouTube("Official movies", "official full movies legally available")
            }
            "Anime" -> {
                card("Public animation · Internet Archive") { openArchive(ArchiveBrowserActivity.ANIMATION) }
                card("Anime platforms") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.ANIME) }
                external("iQIYI", "https://www.iq.com/?lang=ms_my")
                searchYouTube("Official anime", "anime official channel episodes")
            }
            "TV Series", "Asian Drama" -> {
                card("Where to watch TV series") { EntertainmentRouter.external(this, "https://www.justwatch.com/my/tv-shows") }
                card("Asian streaming services") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.ASIAN) }
                group(EntertainmentCatalog.Group.MALAY); group(EntertainmentCatalog.Group.KOREAN); group(EntertainmentCatalog.Group.CHINESE)
            }
            "Arabic" -> {
                external("TV5MONDEplus · Arabic films", "https://www.tv5mondeplus.com/ar/films")
                external("MBC Shahid · Arabic movies", "https://shahid.mbc.net/")
                group(EntertainmentCatalog.Group.ARABIC)
            }
            "English", "Western" -> group(EntertainmentCatalog.Group.ENGLISH)
            "Live TV", "Sports" -> {
                card("Live TV & sports platforms") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.LIVE) }
                card("My IPTV · import M3U") { startActivity(Intent(this, LocalVideoActivity::class.java)) }
                searchYouTube("Official live / highlights", "Malaysia official broadcaster live " + selected)
            }
            "Kids", "Education", "Music", "Games", "Fight Zone" -> searchYouTube("Browse official channels", selected + " official channels")
            else -> {
                card("Find movies & TV · Malaysia") { EntertainmentRouter.external(this, "https://www.justwatch.com/my") }
                card("Free / ad-supported movies") { EntertainmentRouter.external(this, "https://www.justwatch.com/my/movies?monetization_types=ads%2Cfree") }
                card("Search movie / TV metadata") { PublicCatalogDialog.choose(this, listOf(PublicCatalogPolicy.Source.MOVIES, PublicCatalogPolicy.Source.SERIES)) }
                card("Local video / authorized stream URL") { startActivity(Intent(this, LocalVideoActivity::class.java)) }
                card("Streaming platforms") { StreamingDirectoryDialog.show(this, StreamingDirectory.videoCategories) }
                card("Public movies · WikiFlix") { openProvider("WikiFlix") }
                card("Classic film collections") { showPublicFilmSources() }
                card("Short Drama by language") { startActivity(Intent(this, StoryHubActivity::class.java)) }
            }
        }
        while (currentRow.childCount < columns) currentRow.addView(android.view.View(this), LinearLayout.LayoutParams(0, 1, 1f))
    }
    private fun showSearchOptions(value: String) {
        val term = PublicCatalogPolicy.query(value) ?: return
        AlertDialog.Builder(this).setTitle("Find: " + term).setItems(arrayOf("Movie metadata", "TV series metadata", "Public collections", "Where to watch in Malaysia")) { _, index ->
            when(index) {
                0 -> PublicCatalogDialog.choose(this, listOf(PublicCatalogPolicy.Source.MOVIES), term)
                1 -> PublicCatalogDialog.choose(this, listOf(PublicCatalogPolicy.Source.SERIES), term)
                2 -> showLocalSearch(term)
                3 -> EntertainmentRouter.external(this, "https://www.justwatch.com/my")
            }
        }.setNegativeButton("Close", null).show()
    }
    private fun showPublicFilmSources() {
        val names = arrayOf("WikiFlix · public-domain / openly licensed films", "National Screening Room · Library of Congress", "Wikimedia Commons · public-domain film videos", "Internet Archive · classic collections")
        AlertDialog.Builder(this).setTitle("Public cinema sources").setItems(names) { _, index ->
            when(index) {
                0 -> openProvider("WikiFlix")
                1 -> EntertainmentRouter.external(this, "https://www.loc.gov/collections/national-screening-room/")
                2 -> EntertainmentRouter.external(this, "https://commons.wikimedia.org/wiki/Category:Videos_of_films_in_the_public_domain")
                3 -> openArchive(ArchiveBrowserActivity.FILMS)
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun openArchive(url: String) {
        startActivity(Intent(this, ArchiveBrowserActivity::class.java)
            .putExtra(ArchiveBrowserActivity.EXTRA_URL, url))
    }
    private fun showLocalSearch(value:String) {
        if (value.isBlank()) return
        val url = Uri.parse("https://archive.org/search").buildUpon()
            .appendQueryParameter("query", value).build().toString()
        openArchive(url)
    }
    private fun showDownloads() {
        AlertDialog.Builder(this).setTitle("Downloads")
            .setMessage("Existing audio downloads are managed in the Music player. Movie offline downloads require licensed providers.")
            .setPositiveButton("Music downloads") { _, _ -> finish() }
            .setNegativeButton("Close",null).show()
    }
    private fun showSettings() {
        val modes = arrayOf("Standard (PG-13 / TV-14)","Family Friendly (PG / TV-PG)")
        val prefs=getSharedPreferences("pulse_catalog",MODE_PRIVATE)
        val selectedMode=if(prefs.getString("rating_mode","STANDARD")=="FAMILY_FRIENDLY") 1 else 0
        AlertDialog.Builder(this).setTitle("Content rating")
            .setSingleChoiceItems(modes,selectedMode) { dialog,index ->
                prefs.edit().putString("rating_mode",if(index==1) "FAMILY_FRIENDLY" else "STANDARD").apply()
                dialog.dismiss()
            }.setNegativeButton("Cancel",null).show()
    }
}
