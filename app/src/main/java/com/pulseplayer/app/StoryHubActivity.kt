package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.content.res.Configuration
import android.view.WindowInsets
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.VideoView

/**
 * Local-first Short Drama and Novel hub.
 * Imports only user-selected documents. No private MovieBox endpoints or credentials.
 */
class StoryHubActivity : Activity() {
    private val requestVideos = 4101
    private val requestNovel = 4102
    private val videos = mutableListOf<Uri>()
    private var videoIndex = 0
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private var currentScreen = "hub"
    private var language = EntertainmentCatalog.Group.CHINESE
    private var activeNovel: Uri? = null
    private var activeVideo: VideoView? = null
    private var verticalMode = true
    private val episodeEffects = AudioEffectsManager()
    private var resumePosition = 0
    private var foreground = false
    private val history by lazy { getSharedPreferences("story_history", MODE_PRIVATE) }
    private var resumeOnForeground = false

    private fun saveEpisodeProgress() {
        val uri = videos.getOrNull(videoIndex) ?: return
        val video = activeVideo ?: return
        history.edit().putString("last_episode", uri.toString())
            .putInt("position:" + uri.toString(), video.currentPosition.coerceAtLeast(0)).apply()
    }

    private fun restoreLibrary() {
        val granted = contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        val saved = runCatching { org.json.JSONArray(history.getString("library", "[]") ?: "[]") }.getOrNull() ?: return
        for (i in 0 until saved.length()) {
            val value = saved.optString(i)
            if (value in granted) videos.add(Uri.parse(value))
        }
    }

    private fun saveLibrary() {
        history.edit().putString("library", org.json.JSONArray(videos.map { it.toString() }).toString()).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PulseActivityLog.record(PulseComponent.STORIES, PulseEvent.OPENED)
        window.statusBarColor = 0xFF10141F.toInt()
        window.navigationBarColor = 0xFF10141F.toInt()
        window.decorView.systemUiVisibility = 0
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(0xFF10141F.toInt())
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(maxOf(dp(12), bars.left), maxOf(dp(12), bars.top), maxOf(dp(12), bars.right), maxOf(dp(12), bars.bottom))
                insets
            }
        } else {
            root.setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        setContentView(root)
        restoreLibrary()
        if (!restoreState(savedInstanceState)) showHub()
    }

    private fun restoreState(saved: Bundle?): Boolean {
        if (saved == null || !saved.containsKey("story_screen")) return false
        val screen = saved.getString("story_screen") ?: "hub"
        language = EntertainmentCatalog.Group.entries.firstOrNull { it.name == saved.getString("story_language") } ?: EntertainmentCatalog.Group.CHINESE
        saved.getStringArray("story_videos")?.forEach { s ->
            runCatching { Uri.parse(s) }.getOrNull()?.let { if (!videos.contains(it)) videos.add(it) }
        }
        resumePosition = saved.getInt("story_position", 0)
        videoIndex = saved.getInt("story_index", 0).coerceIn(0, maxOf(0, videos.size - 1))
        val novel = saved.getString("story_novel")?.let { runCatching { Uri.parse(it) }.getOrNull() }
        when (screen) {
            "drama" -> showDrama()
            "novel" -> if (novel != null) showNovel(novel) else showHub()
            "player" -> if (videos.isNotEmpty()) playEpisode() else showDrama()
            else -> showHub()
        }
        return true
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        PulseActivityLog.record(PulseComponent.STORIES, PulseEvent.ROTATION)
        // Keep the existing VideoView and media session rather than calling playEpisode().
        activeVideo?.let { video ->
            val width = resources.displayMetrics.widthPixels - dp(36)
            video.layoutParams = video.layoutParams.apply {
                height = episodeHeight(width)
            }
            video.requestLayout()
        }
        root.requestLayout()
        root.requestApplyInsets()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Safety net for process death: with configChanges the rotation itself keeps the
        // same instance, but on recreation the imported episodes and player position
        // survive via the bundle (content URIs are re-resolvable).
        outState.putStringArray("story_videos",
            Array(videos.size) { videos[it].toString() })
        outState.putInt("story_index", videoIndex)
        outState.putInt("story_position", activeVideo?.currentPosition ?: resumePosition)
        outState.putString("story_screen", currentScreen)
        outState.putString("story_language", language.name)
        outState.putString("story_novel", activeNovel?.toString())
        super.onSaveInstanceState(outState)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun action(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(-1)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF263746.toInt()); cornerRadius = dp(10).toFloat()
            }
            minHeight = dp(if (isTelevision()) 64 else 50)
            maxLines = 2
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun isTelevision(): Boolean =
        (getSystemService(UI_MODE_SERVICE) as android.app.UiModeManager)
            .currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION

    private fun header(title: String) {
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        resumeOnForeground = false
        episodeEffects.release()
        activeVideo?.stopPlayback()
        activeVideo = null
        content.removeAllViews()
        content.addView(TextView(this).apply {
            text = title
            textSize = if (isTelevision()) 27f else 22f
            setTextColor(-1)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        })
    }

    private fun posterCard(title: String, subtitle: String, tint: Int, glyph: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))
            val art = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(tint, 0xFF10141F.toInt())).apply { cornerRadius = dp(14).toFloat() }
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x4475E2C0), art, null)
            addView(TextView(context).apply {
                text = glyph; textSize = 32f; gravity = Gravity.CENTER; setTextColor(-1)
            })
            addView(TextView(context).apply {
                text = title; textSize = 16f; gravity = Gravity.CENTER; setTextColor(-1)
                maxLines = 3
            })
            addView(TextView(context).apply {
                text = subtitle; textSize = 12f; gravity = Gravity.CENTER
                setTextColor(0xFFB6C3CD.toInt())
            })
            isFocusable = true
            contentDescription = "$title, $subtitle"
            setOnClickListener { onClick() }
        }

    private fun showHub() {
        currentScreen = "hub"
        header("Pulse · Short Drama")
        content.addView(posterCard("Discover short dramas", "Official channels · availability varies", 0xFF713C85.toInt(), "▶") {
            EntertainmentCatalog.forGroup(language).firstOrNull()?.let { EntertainmentRouter.open(this, it) }
        }, LinearLayout.LayoutParams(-1, dp(140)).apply { bottomMargin = dp(12) })
        content.addView(TextView(this).apply {
            text = "Browse by language · official sources"
            setTextColor(0xFFB6C3CD.toInt())
            textSize = 14f
        })
        EntertainmentCatalog.Group.entries.chunked(2).forEach { groups ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            groups.forEach { group ->
                row.addView(action(group.title) { language = group; showHub() }.apply {
                    if (group == language) setTextColor(0xFF75E2C0.toInt())
                }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            if (groups.size == 1) row.addView(android.view.View(this), LinearLayout.LayoutParams(0, dp(50), 1f))
            content.addView(row)
        }
        content.addView(TextView(this).apply {
            text = language.title + " · Watch online"
            setTextColor(0xFF75E2C0.toInt()); textSize = 18f; setPadding(0, dp(14), 0, dp(6))
        })
        EntertainmentCatalog.forGroup(language).forEach { entry ->
            val tag = if (entry.route == EntertainmentCatalog.Route.EXTERNAL) " · app/web" else " · YouTube"
            content.addView(posterCard(entry.title, tag.trim().trimStart('·').trim(),
                if (entry.route == EntertainmentCatalog.Route.EXTERNAL) 0xFF344F70.toInt() else 0xFF713C85.toInt(), "▶") {
                EntertainmentRouter.open(this, entry)
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        content.addView(TextView(this).apply {
            text = "Your library"; setTextColor(0xFF75E2C0.toInt()); textSize = 18f; setPadding(0, dp(14), 0, dp(6))
        })
        val last = videos.indexOfFirst { it.toString() == history.getString("last_episode", null) }
        if (last >= 0) content.addView(posterCard("Continue watching", "Episode ${last + 1} · Resume", 0xFF245C5B.toInt(), "▶") {
            videoIndex = last
            playEpisode()
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        content.addView(posterCard("My episodes · ${videos.size}", "Local library · Auto next", 0xFF17677B.toInt(), "▣") { showDrama() }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        content.addView(action("Novel · Open local book") { importNovel() })
        content.addView(action("Content rating preferences") { showRatingSettings() })
        content.addView(action("Content & privacy") {
            AlertDialog.Builder(this).setTitle("Your content")
                .setMessage("Public provider links may require sign-in or a subscription. Ratings are preferences for Pulse; provider content is not automatically filtered. Local videos and TXT books stay on your device.")
                .setPositiveButton("OK", null).show()
        })
    }

    private fun showRatingSettings() {
        val prefs = getSharedPreferences("pulse_catalog", MODE_PRIVATE)
        val current = prefs.getString("rating_mode", "STANDARD")
        val choices = arrayOf("Standard (up to PG-13 / TV-14)", "Family Friendly (up to PG / TV-PG)")
        AlertDialog.Builder(this)
            .setTitle("Content rating")
            .setSingleChoiceItems(choices, if (current == "FAMILY_FRIENDLY") 1 else 0) { dialog, selected ->
                prefs.edit().putString("rating_mode", if (selected == 1) "FAMILY_FRIENDLY" else "STANDARD").apply()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDrama() {
        currentScreen = "drama"
        header("🎬 Short Drama")
        content.addView(action("＋ Import episodes (video files)") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "video/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }, requestVideos)
        })
        if (videos.isEmpty()) {
            content.addView(TextView(this).apply {
                text = "No episodes imported yet. Select your own MP4 or supported video files."
                setTextColor(-1)
            })
        }
        videos.forEachIndexed { index, uri ->
            content.addView(action("▶ Episode ${index + 1} · ${uri.lastPathSegment?.takeLast(30) ?: "Video"}") {
                videoIndex = index
                playEpisode()
            })
        }
        content.addView(action("← Stories") { showHub() })
    }

    private fun episodeHeight(width: Int): Int {
        val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        return if (verticalMode && portrait && !isTelevision()) {
            (width * 16 / 9).coerceAtMost((resources.displayMetrics.heightPixels * 0.72f).toInt()).coerceAtLeast(dp(180))
        } else (width * 9 / 16).coerceIn(dp(180), dp(if (isTelevision()) 540 else 400))
    }

    private fun playEpisode() {
        currentScreen = "player"
        val uri = videos.getOrNull(videoIndex) ?: return
        header("Episode ${videoIndex + 1} / ${videos.size}")
        val video = VideoView(this)
        activeVideo = video
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val width = resources.displayMetrics.widthPixels - dp(36)
        val videoHeight = episodeHeight(width)
        content.addView(video, LinearLayout.LayoutParams(-1, videoHeight))
        video.setVideoURI(uri)
        video.setMediaController(android.widget.MediaController(this).apply { setAnchorView(video) })
        video.setOnPreparedListener { mediaPlayer ->
            if (activeVideo === video) {
                episodeEffects.loadSettings(this, SmartAudioTuning.Content.DIALOGUE)
                episodeEffects.attach(mediaPlayer.audioSessionId)
                PulseActivityLog.record(PulseComponent.STORIES, PulseEvent.PLAYING)
                val position = if (resumePosition > 0) resumePosition else history.getInt("position:" + uri.toString(), 0)
                if (position > 0) video.seekTo(position)
                resumePosition = 0
                if (foreground) video.start() else resumeOnForeground = true
            }
        }
        video.setOnCompletionListener {
            if (activeVideo !== video) return@setOnCompletionListener
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            PulseActivityLog.record(PulseComponent.STORIES, PulseEvent.ENDED)
            history.edit().putInt("position:" + uri.toString(), 0).apply()
            if (videoIndex + 1 < videos.size) {
                videoIndex++
                playEpisode()
            }
        }
        content.addView(action("Switch portrait / landscape player") {
            verticalMode = !verticalMode
            video.layoutParams = video.layoutParams.apply { height = episodeHeight(resources.displayMetrics.widthPixels - dp(36)) }
            video.requestLayout()
        })
        content.addView(action("⏮ Previous episode") {
            saveEpisodeProgress()
            video.stopPlayback()
            videoIndex = (videoIndex - 1).coerceAtLeast(0)
            playEpisode()
        })
        content.addView(action("⏭ Next episode") {
            video.stopPlayback()
            videoIndex = (videoIndex + 1).coerceAtMost(videos.lastIndex)
            playEpisode()
        })
        content.addView(action("← Episode list") {
            saveEpisodeProgress()
            video.stopPlayback()
            showDrama()
        })
        video.requestFocus()
    }

    private fun importNovel() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "text/plain"
            addCategory(Intent.CATEGORY_OPENABLE)
        }, requestNovel)
    }

    private fun showNovel(uri: Uri) {
        currentScreen = "novel"
        activeNovel = uri
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                // Cap reads to 2 million characters to avoid freezing on oversized documents.
                val buffer = CharArray(8192)
                val out = StringBuilder()
                while (out.length < 2_000_000) {
                    val n = reader.read(buffer, 0, minOf(buffer.size, 2_000_000 - out.length))
                    if (n <= 0) break
                    out.append(buffer, 0, n)
                }
                out.toString()
            } ?: "Unable to read this document."
        } catch (e: Exception) {
            "Unable to open document: ${e.message ?: "Unknown error"}"
        }
        header("📖 Novel Reader")
        val scroll = ScrollView(this)
        val page = TextView(this).apply {
            this.text = text
            textSize = 19f
            setTextColor(-1)
            setLineSpacing(dp(5).toFloat(), 1f)
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        scroll.addView(page)
        content.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        content.addView(action("A−  Smaller text") { page.textSize = (page.textSize / resources.displayMetrics.scaledDensity - 2).coerceAtLeast(12f) })
        content.addView(action("A＋  Larger text") { page.textSize = (page.textSize / resources.displayMetrics.scaledDensity + 2).coerceAtMost(36f) })
        content.addView(action("← Stories") { showHub() })
        scroll.requestFocus()
    }

    /** Persist SAF read access for both episode and novel imports. */
    private fun persistDocumentReadGrant(uri: Uri, resultFlags: Int) {
        val persisted = StoryUriGrantPolicy.persistReadGrant(
            resultFlags, Intent.FLAG_GRANT_READ_URI_PERMISSION
        ) { granted -> contentResolver.takePersistableUriPermission(uri, granted) }
        if (!persisted) {
            android.widget.Toast.makeText(
                this, "Document access may expire after restart", android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onDestroy() {
        PulseActivityLog.record(PulseComponent.STORIES, PulseEvent.CLOSED)
        episodeEffects.release()
        activeVideo?.stopPlayback()
        activeVideo = null
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (resumeOnForeground) {
            activeVideo?.start()
            resumeOnForeground = false
        }
        if (activeVideo?.isPlaying == true) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onPause() {
        foreground = false
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        saveEpisodeProgress()
        resumeOnForeground = activeVideo?.isPlaying == true
        activeVideo?.pause()
        super.onPause()
    }

    @Deprecated("Uses legacy result API for compatibility with existing Activity architecture")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == requestVideos) {
            val chosen = mutableListOf<Uri>()
            data.clipData?.let { clips ->
                for (i in 0 until clips.itemCount) chosen.add(clips.getItemAt(i).uri)
            }
            data.data?.let { chosen.add(it) }
            chosen.distinct().forEach { uri ->
                persistDocumentReadGrant(uri, data.flags)
                if (!videos.contains(uri)) videos.add(uri)
            }
            saveLibrary()
            if (chosen.isNotEmpty() && videos.isNotEmpty()) {
                videoIndex = videos.indexOf(chosen.first()).coerceAtLeast(0)
                playEpisode()
            } else showDrama()
        } else if (requestCode == requestNovel) {
            data.data?.let { uri ->
                persistDocumentReadGrant(uri, data.flags)
                showNovel(uri)
            }
        }
    }
}
