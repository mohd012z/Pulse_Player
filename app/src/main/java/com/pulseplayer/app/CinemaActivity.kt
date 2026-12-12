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
        selected = savedInstanceState?.getString("category") ?: "Trending"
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
        root.addView(title)
        val search = EditText(this).apply {
            hint = "Search movies / public collections"; setSingleLine(true)
            setTextColor(Color.WHITE); setHintTextColor(0xFFB6BCCB.toInt())
            setText(query); minHeight = dp(if(tv()) 60 else 48)
            setOnEditorActionListener { _, _, _ ->
                query = text.toString().trim()
                showLocalSearch(query)
                true
            }
        }
        root.addView(search)
        val scroller = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroller.addView(body)
        root.addView(scroller,LinearLayout.LayoutParams(-1,0,1f))
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Movies","ShortTV","Ratings").forEach { label ->
            nav.addView(button(label) {
                when(label) {
                    "ShortTV" -> startActivity(Intent(this,StoryHubActivity::class.java))
                    "Ratings" -> showSettings()
                    "Movies" -> { selected = "Movies"; render() }
                    else -> { selected = "Trending"; render() }
                }
            },LinearLayout.LayoutParams(0,dp(if(tv()) 64 else 52),1f).apply {
                marginStart=dp(2); marginEnd=dp(2)
            })
        }
        root.addView(nav)
        setContentView(root)
        render()
    }
    override fun onSaveInstanceState(outState:Bundle) {
        outState.putString("category",selected)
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
        fun card(title: String, click: () -> Unit) {
            body.addView(button(title, click), LinearLayout.LayoutParams(-1, dp(if(tv()) 64 else 52)).apply { bottomMargin = dp(6) })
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
                card("Public films · Internet Archive") { openArchive(ArchiveBrowserActivity.FILMS) }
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
                card("Asian streaming services") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.ASIAN) }
                group(EntertainmentCatalog.Group.MALAY); group(EntertainmentCatalog.Group.KOREAN); group(EntertainmentCatalog.Group.CHINESE)
            }
            "Arabic" -> group(EntertainmentCatalog.Group.ARABIC)
            "English", "Western" -> group(EntertainmentCatalog.Group.ENGLISH)
            "Live TV", "Sports" -> {
                card("Live TV & sports platforms") { StreamingDirectoryDialog.showCategory(this, StreamingDirectory.Category.LIVE) }
                searchYouTube("Official live / highlights", "Malaysia official broadcaster live " + selected)
            }
            "Kids", "Education", "Music", "Games", "Fight Zone" -> searchYouTube("Browse official channels", selected + " official channels")
            else -> {
                card("Search movie / TV metadata") { PublicCatalogDialog.choose(this, listOf(PublicCatalogPolicy.Source.MOVIES, PublicCatalogPolicy.Source.SERIES)) }
                card("Local video / authorized stream URL") { startActivity(Intent(this, LocalVideoActivity::class.java)) }
                card("Streaming platforms") { StreamingDirectoryDialog.show(this, StreamingDirectory.videoCategories) }
                card("Public films · Internet Archive") { openArchive(ArchiveBrowserActivity.FILMS) }
                card("Short Drama by language") { startActivity(Intent(this, StoryHubActivity::class.java)) }
            }
        }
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
