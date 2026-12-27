package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.util.Rational
import android.view.View
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Button
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/** Separate video session: never replaces PlaybackService's music queue or EQ session. */
class LocalVideoActivity : Activity() {
    private var player: ExoPlayer? = null
    private val effects = AudioEffectsManager()
    private var view: PlayerView? = null
    private val requestVideo = 8122
    private val requestPlaylist = 8123
    private var playlistGeneration = 0
    private var playlistWorker: Thread? = null
    private var playingUri: Uri? = null
    private var playingMime: String? = null
    private lateinit var controls: LinearLayout
    private lateinit var floatingButton: Button
    private lateinit var sourceButton: Button

    companion object {
        private const val EXTRA_URI = "movie_uri"
        private const val EXTRA_MIME = "movie_mime"
        private const val EXTRA_POS = "movie_pos"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PulseActivityLog.record(PulseComponent.NATIVE_VIDEO, PulseEvent.OPENED)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(controls)
        controls.addView(TextView(this).apply {
            text = "Local video · separate player (music queue preserved)"
            textSize = 17f
        })
        controls.addView(Button(this).apply {
            text = "Choose a video"
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "video/*"
                }, requestVideo)
            }
        })
        controls.addView(Button(this).apply {
            text = "Import M3U playlist"
            isAllCaps = false
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }, requestPlaylist)
            }
        })
        val urlInput = EditText(this).apply {
            hint = "Paste authorized HTTPS video URL (.mp4 / .m3u8 / .mpd)"
            setSingleLine(true)
        }
        controls.addView(urlInput)
        controls.addView(Button(this).apply {
            text = "Play online URL"
            setOnClickListener {
                val url = urlInput.text.toString().trim()
                when (VideoUrlRouter.classify(url)) {
                    VideoUrlRouter.Kind.HLS -> play(Uri.parse(url), MimeTypes.APPLICATION_M3U8)
                    VideoUrlRouter.Kind.DASH -> play(Uri.parse(url), MimeTypes.APPLICATION_MPD)
                    VideoUrlRouter.Kind.VIDEO -> play(Uri.parse(url), null)
                    VideoUrlRouter.Kind.YOUTUBE -> startActivity(
                        Intent(this@LocalVideoActivity, ProviderBrowserActivity::class.java)
                            .putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, "YouTube"))
                    VideoUrlRouter.Kind.WEBPAGE -> Toast.makeText(this@LocalVideoActivity,
                        "Webpage is not a direct video stream", Toast.LENGTH_LONG).show()
                    VideoUrlRouter.Kind.INVALID -> Toast.makeText(this@LocalVideoActivity,
                        "Use a valid public HTTPS media URL", Toast.LENGTH_LONG).show()
                }
            }
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        floatingButton = Button(this).apply {
            text = "Float video"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { enterFloatingPlayer() }
        }
        sourceButton = Button(this).apply {
            text = "Playing source"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { showPlayingSource() }
        }
        actions.addView(floatingButton, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(sourceButton, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(actions)
        view = PlayerView(this).apply { useController = true }
        layout.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(layout)
        restorePlayingMovie(savedInstanceState)
        updateFloatingControls(isInPictureInPictureMode)
    }

    private fun updateFloatingControls(inPip: Boolean) {
        if (!::controls.isInitialized) return
        controls.visibility = if (inPip) View.GONE else View.VISIBLE
        view?.useController = !inPip
        if (inPip) view?.hideController()
        floatingButton.isEnabled = FloatingPlaybackPolicy.canFloat(
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE),
            player?.isPlaying == true, playingUri != null)
        sourceButton.isEnabled = playingUri != null
    }

    private fun enterFloatingPlayer() {
        val supported = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if (!FloatingPlaybackPolicy.canFloat(supported, player?.isPlaying == true, playingUri != null)) {
            Toast.makeText(this, "Start a video first. Floating mode requires device support.", Toast.LENGTH_SHORT).show()
            return
        }
        val size = player?.videoSize
        val ratio = FloatingPlaybackPolicy.aspectRatio(size?.width ?: 0, size?.height ?: 0)
        val params = PictureInPictureParams.Builder().setAspectRatio(Rational(ratio.first, ratio.second)).build()
        val entered = runCatching { enterPictureInPictureMode(params) }.getOrDefault(false)
        if (!entered) Toast.makeText(this, "Picture-in-Picture unavailable. Check Android app settings.", Toast.LENGTH_LONG).show()
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(inPip, newConfig)
        updateFloatingControls(inPip)
    }

    private fun showPlayingSource() {
        val uri = playingUri ?: return
        val publicLink = FloatingPlaybackPolicy.publicDirectLink(uri.toString())
        val builder = AlertDialog.Builder(this).setTitle("Playing source")
            .setMessage(publicLink ?: if (uri.scheme == "content")
                "Local file · use Android file picker to manage your copy."
            else "Source is not an unsigned public direct-file link. Use the original provider or file source.")
            .setNegativeButton("Close", null)
        if (publicLink != null) {
            builder.setPositiveButton("Open source") { _, _ ->
                EntertainmentRouter.external(this, publicLink)
            }
            builder.setNeutralButton("Copy link") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Public media source", publicLink))
            }
        }
        builder.show()
    }

    private fun restorePlayingMovie(savedInstanceState: Bundle?) {
        val saved = savedInstanceState ?: return
        if (!saved.containsKey(EXTRA_URI)) return
        val uri = runCatching { Uri.parse(saved.getString(EXTRA_URI) ?: return) }.getOrNull() ?: return
        val mime = saved.getString(EXTRA_MIME)
        val pos = saved.getLong(EXTRA_POS, 0L)
        // Rotation (configChanges) normally keeps the same player instance; this is the
        // safety net for process-death or unexpected recreation.
        play(uri, mime, pos)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val p = player
        if (p != null && playingUri != null) {
            outState.putString(EXTRA_URI, playingUri.toString())
            outState.putString(EXTRA_MIME, playingMime)
            outState.putLong(EXTRA_POS, p.currentPosition.coerceAtLeast(0L))
        }
        super.onSaveInstanceState(outState)
    }
    @Deprecated("Activity result API maintained for compatibility with existing Activity code")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestPlaylist && resultCode == RESULT_OK) {
            data?.data?.takeIf { it.scheme == "content" }?.let { importPlaylist(it) }
            return
        }
        if (requestCode != requestVideo || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (uri.scheme != "content") return
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } // Some document providers only grant a temporary read permission.
        play(uri, null)
    }
    private fun importPlaylist(uri: Uri) {
        val generation = ++playlistGeneration
        playlistWorker?.interrupt()
        playlistWorker = kotlin.concurrent.thread(name = "pulse-m3u-import") {
            val result = runCatching {
                val text = contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
                        val n = stream.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= AuthorizedM3u.MAX_BYTES)
                        out.write(buffer, 0, n)
                    }
                    out.toString("UTF-8")
                } ?: error("Cannot read playlist")
                AuthorizedM3u.parse(text)
            }
            runOnUiThread {
                if (isDestroyed || isFinishing || generation != playlistGeneration) return@runOnUiThread
                playlistWorker = null
                result.onSuccess { parsed ->
                    if (parsed.channels.isEmpty()) {
                        Toast.makeText(this, "No supported media entries", Toast.LENGTH_LONG).show()
                    } else {
                        AlertDialog.Builder(this).setTitle("Select channel · ${parsed.channels.size} available")
                            .setItems(parsed.channels.map { if (it.group.isBlank()) it.title else "${it.title} · ${it.group}" }.toTypedArray()) { _, index ->
                                val channel = parsed.channels[index]
                                val mime = when (channel.format) {
                                    AuthorizedM3u.Format.HLS -> MimeTypes.APPLICATION_M3U8
                                    AuthorizedM3u.Format.DASH -> MimeTypes.APPLICATION_MPD
                                    AuthorizedM3u.Format.FILE -> null
                                }
                                play(Uri.parse(channel.url), mime)
                            }.setNegativeButton("Close", null).show()
                    }
                }.onFailure { Toast.makeText(this, "Invalid or unsupported M3U playlist", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun play(uri: Uri, mimeType: String?, startPositionMs: Long = 0L) {
        playingUri = uri
        playingMime = mimeType
        view?.player = null
        effects.release()
        player?.release()
        effects.loadSettings(this, SmartAudioTuning.Content.DIALOGUE)
        player = ExoPlayer.Builder(this).setMediaSourceFactory(NetworkPrivacy.mediaSourceFactory(this))
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK).build().also {
            it.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            view?.player = it
            it.addListener(object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) { effects.attach(audioSessionId) }
                override fun onPlaybackStateChanged(playbackState: Int) {
                        val event = when (playbackState) {
                            Player.STATE_BUFFERING -> PulseEvent.BUFFERING
                            Player.STATE_READY -> PulseEvent.READY
                            Player.STATE_ENDED -> PulseEvent.ENDED
                            else -> PulseEvent.IDLE
                        }
                        PulseActivityLog.record(PulseComponent.NATIVE_VIDEO, event)
                    }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    PulseActivityLog.record(PulseComponent.NATIVE_VIDEO, if (isPlaying) PulseEvent.PLAYING else PulseEvent.NOT_PLAYING)
                    if (isPlaying && !isInPictureInPictureMode) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    updateFloatingControls(isInPictureInPictureMode)
                }
                override fun onPlayerError(error: PlaybackException) {
                    PulseActivityLog.record(PulseComponent.NATIVE_VIDEO, PulseEvent.PLAYBACK_ERROR)
                    Toast.makeText(this@LocalVideoActivity,
                        "Playback failed: ${error.errorCodeName}", Toast.LENGTH_LONG).show()
                }
            })
            effects.attach(it.audioSessionId)
            it.setMediaItem(MediaItem.Builder().setUri(uri).apply { if (mimeType != null) setMimeType(mimeType) }.build())
            it.prepare()
            if (startPositionMs > 0L) it.seekTo(startPositionMs)
            it.playWhenReady = true
        }
        updateFloatingControls(isInPictureInPictureMode)
    }
    override fun onStop() {
        // Pause only when the user leaves the video screen — not during rotation,
        // where the activity briefly passes through STOP while staying visible.
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (FloatingPlaybackPolicy.pauseOnStop(isChangingConfigurations, isInPictureInPictureMode)) player?.pause()
        super.onStop()
    }
    override fun onDestroy() {
        playlistGeneration++
        playlistWorker?.interrupt()
        playlistWorker = null
        PulseActivityLog.record(PulseComponent.NATIVE_VIDEO, PulseEvent.CLOSED)
        view?.player = null
        effects.release()
        player?.release()
        player = null
        super.onDestroy()
    }
}

