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
import android.view.MotionEvent
import android.view.View
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.widget.ImageView
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.util.concurrent.Executors
import android.util.LruCache

/**
 * Local-first Short Drama and Novel hub.
 * Imports only user-selected documents. No private MovieBox endpoints or credentials.
 */
@UnstableApi
class StoryHubActivity : Activity() {
    private val requestVideos = 4101
    private val requestNovel = 4102
    private val videos = mutableListOf<Uri>()
    private var videoIndex = 0
    private val feedTitles = mutableMapOf<String, String>()
    private var feedWorker: Thread? = null
    private var feedGeneration = 0
    private var feedMessage = ""
    private val feedPrefs by lazy { getSharedPreferences("story_feed", MODE_PRIVATE) }
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private var currentScreen = "hub"
    private var language = EntertainmentCatalog.Group.CHINESE
    private var activeNovel: Uri? = null
    private var activeVideo: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var playingUri: Uri? = null
    private var episodeReady = false
    private var episodeEnded = false
    private var fullscreen = false
    private var savedUiFlags = 0
    private val thumbnailExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var thumbnailGeneration = 0
    private val thumbnails = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private var verticalMode = true
    private val episodeEffects = AudioEffectsManager()
    private var resumePosition = 0
    private var foreground = false
    private val history by lazy { getSharedPreferences("story_history", MODE_PRIVATE) }
    private var resumeOnForeground = false

    private fun saveEpisodeProgress() {
        val uri = playingUri ?: return
        val video = activeVideo ?: return
        if (!episodeReady && !episodeEnded) return
        val position = SmartPlaybackPolicy.resumePosition(video.currentPosition, video.duration, episodeEnded)
        history.edit().putString("last_episode", uri.toString())
            .putInt("position:" + uri.toString(), position.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).apply()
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
        history.edit().putString("library", org.json.JSONArray(videos.filter { it.scheme == "content" }.map { it.toString() }).toString()).apply()
    }

    private fun applyFeed(text: String?) {
        val current = videos.getOrNull(videoIndex)
        val newEntries = text?.let { runCatching { StoryFeed.parse(it) }.getOrNull() }.orEmpty()
        videos.removeAll { it.scheme == "https" }
        feedTitles.clear()
        newEntries.forEach {
            val uri = Uri.parse(it.url)
            if (!videos.contains(uri)) {
                videos.add(uri)
                feedTitles[it.url] = it.title
            }
        }
        videoIndex = (current?.let { videos.indexOf(it) } ?: -1).coerceAtLeast(0)
    }

    private fun refreshFeed(manual: Boolean) {
        val url = feedPrefs.getString("url", null) ?: return
        if (feedWorker?.isAlive == true && !manual) return
        feedWorker?.interrupt()
        val generation = ++feedGeneration
        feedMessage = "Refreshing authorized feed…"
        feedWorker = Thread {
            val result = runCatching { StoryFeed.fetch(url) }
            runOnUiThread {
                if (isDestroyed || generation != feedGeneration) return@runOnUiThread
                result.onSuccess { text ->
                    feedPrefs.edit().putString("cache", text).putLong("updated", System.currentTimeMillis()).apply()
                    // Never mutate an active episode queue mid-playback.
                    if (currentScreen != "player") applyFeed(text)
                    feedMessage = "Authorized feed up to date"
                }.onFailure { feedMessage = "Feed unavailable · using last saved list" }
                if (currentScreen == "hub") showHub() else if (currentScreen == "drama") showDrama()
            }
        }.apply { start() }
    }

    private fun configureFeed() {
        val input = android.widget.EditText(this).apply {
            hint = "https://…/episodes.m3u"
            setSingleLine(true)
            setText(feedPrefs.getString("url", ""))
        }
        AlertDialog.Builder(this).setTitle("Authorized episode feed")
            .setMessage("Use a public HTTPS M3U catalog you have permission to watch. Pulse refreshes it when Stories opens (at most every 6 hours). No private APIs, paid episode unlocks or tokens.")
            .setView(input)
            .setPositiveButton("Save & refresh") { _, _ ->
                val url = input.text.toString().trim()
                if (!StoryFeed.validUrl(url)) {
                    Toast.makeText(this, "Enter an unsigned public HTTPS feed URL", Toast.LENGTH_LONG).show()
                } else {
                    if (url != feedPrefs.getString("url", null)) {
                        feedPrefs.edit().remove("cache").remove("updated").putString("url", url).apply()
                        applyFeed(null)
                    }
                    refreshFeed(true)
                }
            }
            .setNeutralButton("Remove feed") { _, _ ->
                feedGeneration++
                feedWorker?.interrupt()
                feedPrefs.edit().clear().apply()
                applyFeed(null)
                feedMessage = ""
                showHub()
            }
            .setNegativeButton("Cancel", null).show()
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
        applyFeed(feedPrefs.getString("cache", null))
        if (!restoreState(savedInstanceState)) showHub()
        val lastFetch = feedPrefs.getLong("updated", 0L)
        if (System.currentTimeMillis() - lastFetch >= StoryFeed.REFRESH_MS) refreshFeed(false)
    }

    private fun restoreState(saved: Bundle?): Boolean {
        if (saved == null || !saved.containsKey("story_screen")) return false
        val screen = saved.getString("story_screen") ?: "hub"
        language = EntertainmentCatalog.Group.entries.firstOrNull { it.name == saved.getString("story_language") } ?: EntertainmentCatalog.Group.CHINESE
        val savedQueue = saved.getStringArray("story_videos").orEmpty()
        val savedUri = savedQueue.getOrNull(saved.getInt("story_index", 0))?.let(Uri::parse)
        savedQueue.forEach { s ->
            runCatching { Uri.parse(s) }.getOrNull()?.let { if (it.scheme == "content" && !videos.contains(it)) videos.add(it) }
        }
        resumePosition = saved.getInt("story_position", 0)
        videoIndex = (savedUri?.let { videos.indexOf(it) } ?: -1).coerceAtLeast(0)
        if (savedUri != videos.getOrNull(videoIndex)) resumePosition = 0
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
        // Keep the existing Media3 player and surface on rotation.
        playerView?.let { video ->
            val width = resources.displayMetrics.widthPixels - dp(36)
            video.layoutParams = video.layoutParams.apply {
                height = if (fullscreen) resources.displayMetrics.heightPixels else episodeHeight(width)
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
        outState.putInt("story_position", activeVideo?.currentPosition?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: resumePosition)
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
        thumbnailGeneration++
        releaseEpisode()
        content.removeAllViews()
        (content.parent as? ScrollView)?.scrollTo(0, 0)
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
        applyFeed(feedPrefs.getString("cache", null))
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
        content.addView(action("Authorized online episodes · ${feedTitles.size}") { showDrama() })
        content.addView(action("Configure episode feed") { configureFeed() })
        if (feedPrefs.contains("url")) content.addView(action("Refresh episode feed") { refreshFeed(true) })
        if (feedMessage.isNotBlank()) content.addView(TextView(this).apply { text = feedMessage; setTextColor(-1) })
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
        applyFeed(feedPrefs.getString("cache", null))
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
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(0xFF283A50.toInt())
                contentDescription = "Episode thumbnail"
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(image, LinearLayout.LayoutParams(dp(88), dp(64)))
                addView(action("▶ Episode ${index + 1} · ${feedTitles[uri.toString()] ?: uri.lastPathSegment?.takeLast(35) ?: "Video"}") {
                    videoIndex = index
                    playEpisode()
                }, LinearLayout.LayoutParams(0, dp(64), 1f))
            }
            content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            // Bounded local decoding; no network preview, UI thread or full-size bitmap.
            if (index < 24 && uri.scheme == "content" && Build.VERSION.SDK_INT >= 27) loadThumbnail(uri, image)
        }
        content.addView(action("← Stories") { showHub() })
    }

    private fun episodeHeight(width: Int): Int {
        val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        return if (verticalMode && portrait && !isTelevision()) {
            (width * 16 / 9).coerceAtMost((resources.displayMetrics.heightPixels * 0.72f).toInt()).coerceAtLeast(dp(180))
        } else (width * 9 / 16).coerceIn(dp(180), dp(if (isTelevision()) 540 else 400))
    }

    @android.annotation.TargetApi(27)
    private fun loadThumbnail(uri: Uri, image: ImageView) {
        val key = uri.toString()
        thumbnails.get(key)?.let { image.setImageBitmap(it); return }
        val generation = thumbnailGeneration
        thumbnailExecutor.execute {
            if (generation != thumbnailGeneration || Thread.currentThread().isInterrupted) return@execute
            val bitmap = runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(this, uri)
                    retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 160)
                } finally { retriever.release() }
            }.getOrNull() ?: return@execute
            runOnUiThread {
                if (!isDestroyed && generation == thumbnailGeneration) {
                    thumbnails.put(key, bitmap)
                    image.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun releaseEpisode() {
        if (fullscreen) setFullscreen(false)
        playerView?.player = null
        playerView = null
        episodeEffects.release()
        val player = activeVideo
        activeVideo = null
        player?.release()
        playingUri = null
        episodeReady = false
        episodeEnded = false
    }

    private fun moveEpisode(step: Int) {
        val next = videoIndex + step
        if (next !in videos.indices) return
        saveEpisodeProgress()
        resumePosition = 0
        videoIndex = next
        playEpisode()
    }

    private fun setFullscreen(enabled: Boolean) {
        val video = playerView ?: return
        fullscreen = enabled
        if (enabled) {
            savedUiFlags = window.decorView.systemUiVisibility
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } else window.decorView.systemUiVisibility = savedUiFlags
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child !== video) child.visibility = if (enabled) View.GONE else View.VISIBLE
        }
        video.layoutParams = video.layoutParams.apply {
            height = if (enabled) resources.displayMetrics.heightPixels else episodeHeight(resources.displayMetrics.widthPixels - dp(36))
        }
        video.requestLayout()
    }

    override fun onBackPressed() {
        if (fullscreen) setFullscreen(false)
        else if (currentScreen == "player") { saveEpisodeProgress(); showDrama() }
        else if (currentScreen != "hub") showHub()
        else super.onBackPressed()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // Recognize vertical episode swipe within the video only; seekbar controls
        // remain horizontal. A second pointer cancels the gesture.
        val view = playerView
        if (view != null && currentScreen == "player") {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val bounds = android.graphics.Rect()
                    swipeTracking = view.getGlobalVisibleRect(bounds) &&
                        bounds.contains(event.rawX.toInt(), event.rawY.toInt()) &&
                        event.rawY < bounds.bottom - dp(64)
                    swipeX = event.rawX
                    swipeY = event.rawY
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> swipeTracking = false
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (swipeTracking) {
                    val step = SmartPlaybackPolicy.swipeStep(event.rawX - swipeX, event.rawY - swipeY, dp(90).toFloat())
                    if (step != 0 && videoIndex + step in videos.indices) {
                        swipeTracking = false
                        val cancel = MotionEvent.obtain(event)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                        moveEpisode(step)
                        return true
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP) swipeTracking = false
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }
    private var swipeTracking = false
    private var swipeX = 0f
    private var swipeY = 0f

    private fun playEpisode() {
        val uri = videos.getOrNull(videoIndex) ?: return
        currentScreen = "player"
        header(feedTitles[uri.toString()] ?: "Episode ${videoIndex + 1} / ${videos.size}")
        playingUri = uri
        val video = PlayerView(this).apply {
            useController = true
            setShowNextButton(false)
            setShowPreviousButton(false)
        }
        playerView = video
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(NetworkPrivacy.mediaSourceFactory(this))
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        activeVideo = player
        video.player = player
        content.addView(video, LinearLayout.LayoutParams(-1, episodeHeight(resources.displayMetrics.widthPixels - dp(36))))
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        episodeEffects.loadSettings(this, SmartAudioTuning.Content.DIALOGUE)
        episodeEffects.attach(player.audioSessionId)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { episodeEffects.attach(audioSessionId) }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (activeVideo !== player) return
                if (isPlaying && foreground) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                PulseActivityLog.record(PulseComponent.STORIES, if (isPlaying) PulseEvent.PLAYING else PulseEvent.NOT_PLAYING)
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (activeVideo !== player) return
                if (playbackState == Player.STATE_READY) { episodeReady = true; episodeEnded = false }
                if (playbackState == Player.STATE_ENDED) {
                    episodeEnded = true
                    saveEpisodeProgress()
                    PulseActivityLog.record(PulseComponent.STORIES, PulseEvent.ENDED)
                    SmartPlaybackPolicy.nextEpisode(videoIndex, videos.size)?.takeIf { foreground && videos[it].scheme == uri.scheme }?.let {
                        videoIndex = it
                        playEpisode()
                    }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                if (activeVideo !== player) return
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                PulseActivityLog.record(PulseComponent.STORIES, PulseEvent.PLAYBACK_ERROR)
                Toast.makeText(this@StoryHubActivity, "Episode unavailable. Use Retry or Next.", Toast.LENGTH_LONG).show()
            }
        })
        val item = MediaItem.Builder().setUri(uri)
        if (uri.scheme == "https") when (uri.path.orEmpty().substringAfterLast('.').lowercase()) {
            "m3u8" -> item.setMimeType(MimeTypes.APPLICATION_M3U8)
            "mpd" -> item.setMimeType(MimeTypes.APPLICATION_MPD)
            else -> Unit
        }
        val pos = if (resumePosition > 0) resumePosition else history.getInt("position:" + uri.toString(), 0)
        resumePosition = 0
        player.setMediaItem(item.build(), pos.toLong().coerceAtLeast(0))
        player.prepare()
        if (foreground) player.play() else resumeOnForeground = true
        content.addView(action("Fullscreen · Back to exit") { setFullscreen(!fullscreen) })
        content.addView(action("Switch portrait / landscape player") {
            verticalMode = !verticalMode
            video.layoutParams = video.layoutParams.apply { height = episodeHeight(resources.displayMetrics.widthPixels - dp(36)) }
            video.requestLayout()
        })
        content.addView(action("⏮ Previous episode") { moveEpisode(-1) }.apply { isEnabled = videoIndex > 0 })
        content.addView(action("⏭ Next episode · swipe up") { moveEpisode(1) }.apply { isEnabled = videoIndex < videos.lastIndex })
        content.addView(action("Retry") { player.prepare(); player.play() })
        content.addView(action("← Episode list") { saveEpisodeProgress(); showDrama() })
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
        saveEpisodeProgress()
        releaseEpisode()
        thumbnailGeneration++
        thumbnailExecutor.shutdownNow()
        feedGeneration++
        feedWorker?.interrupt()
        thumbnails.evictAll()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (resumeOnForeground) {
            activeVideo?.play()
            resumeOnForeground = false
        }
        if (activeVideo?.isPlaying == true) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onPause() {
        foreground = false
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        saveEpisodeProgress()
        resumeOnForeground = activeVideo?.let { it.playWhenReady && it.playbackState != Player.STATE_ENDED } == true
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
                if (!videos.contains(uri)) {
                    val firstRemote = videos.indexOfFirst { it.scheme == "https" }
                    if (firstRemote < 0) videos.add(uri) else videos.add(firstRemote, uri)
                }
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

