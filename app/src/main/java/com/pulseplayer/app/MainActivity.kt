package com.pulseplayer.app

import com.pulseplayer.ui.dialogs.Phase1InspectorDialog
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ActivityNotFoundException
import android.media.MediaRouter2
import android.provider.Settings
import android.widget.Toast
import org.json.JSONArray
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.View
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.GridView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.text.Editable
import android.text.TextWatcher
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.concurrent.thread

/** Fully native, dependency-light player UI; service owns playback. */
class MainActivity : Activity() {
    companion object {
        private const val REQUEST_AUDIO_PERMISSION = 101
        private const val REQUEST_OPEN_AUDIO = 102
        private const val REQUEST_OPEN_FOLDER = 103
        private const val REQUEST_LYRICS = 104
        private const val REQUEST_SPECTRUM_PERMISSION = 105
        private const val EXTRA_SHORTCUT = "shortcut"
        private const val COLOR_BG = 0xFF10141FL.toInt()
        private const val COLOR_PANEL = 0xFF1B2331L.toInt()
        private const val COLOR_ACCENT = 0xFF75E2C0L.toInt()
        private const val COLOR_MUTED = 0xFFB6C3CDL.toInt()
    }

    private val clock = Handler(Looper.getMainLooper())
    private val uiExecutor = Executor { task -> clock.post(task) }
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val songs = ArrayList<MusicRepository.Song>()
    private val visibleSongs = ArrayList<MusicRepository.Song>()
    private val folderTracks = ArrayList<FolderAudioRepository.Track>()
    private val radioRepo by lazy { RadioRepository(this) }
    private val lyricsPrefs by lazy { getSharedPreferences("song_lyrics", MODE_PRIVATE) }
    private var lyricsTrackId: String? = null
    private var lyricLines: List<TimedLyrics.Line> = emptyList()
    private var lyricGeneration = 0
    private var spectrumView: SpectrumView? = null
    private val powerSaving by lazy { PowerSavingManager(this) }
    private var customLow = 0
    private var customMid = 0
    private var customHigh = 0
    private val folderPrefs by lazy { getSharedPreferences("selected_folders", MODE_PRIVATE) }
    private var source = "DEVICE"
    private lateinit var contextualTools: Button
    private var page = InfinityPage.MUSIC
    private var musicSource = "DEVICE"
    private var radioSource = "RADIO"
    private lateinit var swipeHost: InfinitySwipeHost
    private lateinit var pageIndicator: TextView
    private val panels = mutableMapOf<InfinityPage, View>()
    private val pageTabs = mutableMapOf<InfinityPage, Button>()
    private var folderScanGeneration = 0
    private var currentDisplaySize = 0
    private var displayedRows: List<String> = emptyList()
    private var scanGeneration = 0
    private var scanning = false
    private var pendingShortcut: String? = null
    private var pendingPickedUri: Uri? = null
    private var seeking = false
    private var bassStrength = 0

    private lateinit var lyricView: TextView
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var progressView: TextView
    private lateinit var statusView: TextView
    private lateinit var libraryView: TextView
    private lateinit var sourceView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var playButton: Button
    private lateinit var sourceButton: Button
    private lateinit var filterView: EditText
    private lateinit var trackList: GridView
    private val layoutPrefs by lazy { getSharedPreferences("pulse_layout", MODE_PRIVATE) }
    private var libraryMode = LibraryColumnPolicy.Mode.AUTO
    private lateinit var trackAdapter: ArrayAdapter<String>

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refreshNowPlaying()
            scheduleTicker()
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            status("Playback error: ${error.errorCodeName}. Try another audio file.")
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (controller?.isPlaying != true) return
            refreshNowPlaying()
            scheduleTicker()
        }
    }

    private fun scheduleTicker() {
        clock.removeCallbacks(ticker)
        if (controller?.isPlaying == true) clock.postDelayed(ticker, powerSaving.refreshIntervalMillis(true))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = COLOR_BG
        window.navigationBarColor = COLOR_BG
        libraryMode = LibraryColumnPolicy.mode(layoutPrefs.getString("library_columns", null))
        buildUi()
        savedInstanceState?.let { saved ->
            musicSource = saved.getString("infinity.music") ?: "DEVICE"
            radioSource = saved.getString("infinity.radio") ?: "RADIO"
            selectPage(InfinityPage.entries.firstOrNull { it.name == saved.getString("infinity.page") } ?: InfinityPage.MUSIC)
            filterView.setText(saved.getString("library_query").orEmpty())
        }
        publishShortcuts()
        PulseUpdateManager.autoCheck(this)
        pendingShortcut = intent.getStringExtra(EXTRA_SHORTCUT)
    }

    override fun onStart() {
        super.onStart()
        PulseActivityLog.record(PulseActivityLog.page(page), PulseEvent.ACTIVE)
        connect()
        checkAudioPermissionAndScan()
        scanFolders()
    }

    override fun onStop() {
        spectrumView?.stop()
        clock.removeCallbacks(ticker)
        seeking = false
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    override fun onDestroy() {
        lyricGeneration++
        spectrumView?.stop()
        scanGeneration++
        folderScanGeneration++
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingShortcut = intent.getStringExtra(EXTRA_SHORTCUT)
        resolvePendingAction()
    }

    private fun connect() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture !== future || isFinishing || isDestroyed) return@addListener
            val result = runCatching { future.get() }.getOrElse {
                status("Cannot connect to playback service: ${it.message}")
                return@addListener
            }
            controller = result
            result.addListener(playerListener)
            refreshNowPlaying()
            scheduleTicker()
            fetchEffectCapabilities()
            pendingPickedUri?.let { uri ->
                pendingPickedUri = null
                playDocument(uri)
            }
            resolvePendingAction()
        }, uiExecutor)
    }

    private fun checkAudioPermissionAndScan() {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            scanLibrary()
        } else {
            requestPermissions(arrayOf(permission), REQUEST_AUDIO_PERMISSION)
            status("Allow audio-library access to display device music. Open File works separately.")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_SPECTRUM_PERMISSION) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                showSpectrum()
            } else {
                status("FFT visualization requires optional audio capture permission")
            }
        }
        if (requestCode == REQUEST_AUDIO_PERMISSION) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                scanLibrary()
            } else {
                status("Music-library permission denied. Use Open File for individual tracks.")
            }
        }
    }

    private fun scanLibrary() {
        if (scanning) return
        scanning = true
        val generation = ++scanGeneration
        libraryView.text = "Scanning local music…"
        thread(name = "PulseLibraryScan", isDaemon = true) {
            val result = runCatching { MusicRepository(applicationContext).scan() }
            runOnUiThread {
                if (isFinishing || isDestroyed || generation != scanGeneration) return@runOnUiThread
                scanning = false
                result.onSuccess { found ->
                    songs.clear()
                    songs.addAll(found)
                    filterLibrary()
                    resolvePendingAction()
                    status("Library ready: ${songs.size} audio tracks")
                }.onFailure { error ->
                    libraryView.text = "Unable to read library"
                    status("Library scan failed: ${error.message}")
                }
            }
        }
    }

    private fun filterLibrary() {
        val query = filterView.text?.toString()?.trim().orEmpty()
        visibleSongs.clear()
        visibleSongs.addAll(if (query.isEmpty()) songs else songs.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true)
        })
        val lines: List<String> = when (source) {
            "FOLDERS" -> folderTracks.filter { it.name.contains(query, true) || it.folder.contains(query, true) }
                .map { "${it.name}\n${it.folder}" }
            "RADIO", "MY RADIO" -> filteredStations(query)
                .map { "${it.name}\nLIVE STREAM" }
            else -> visibleSongs.map { "${it.title}\n${it.artist}" }
        }
        currentDisplaySize = lines.size
        if (displayedRows != lines) {
            // Batch adapter mutations into one notification and avoid unchanged redraws.
            trackAdapter.setNotifyOnChange(false)
            trackAdapter.clear()
            trackAdapter.addAll(lines)
            trackAdapter.notifyDataSetChanged()
            displayedRows = lines
        }
        libraryView.text = "${source}  ·  $currentDisplaySize tracks / stations"
        if (::sourceView.isInitialized) sourceView.text = "${source.replace('_', ' ')} · ${currentDisplaySize} items"
        if (::sourceButton.isInitialized) sourceButton.text = "${source} ▾"
    }

    private fun playSelection(index: Int) {
        val c = controller ?: run { status("Connecting to player…"); return }
        val query = filterView.text?.toString()?.trim().orEmpty()
        val (queue, name) = when (source) {
            "FOLDERS" -> {
                val tracks = folderTracks.filter { it.name.contains(query, true) || it.folder.contains(query, true) }
                tracks.map { it.toMediaItem() } to tracks.getOrNull(index)?.name
            }
            "RADIO", "MY RADIO" -> {
                val stations = filteredStations(query)
                stations.map { it.toMediaItem() } to stations.getOrNull(index)?.name
            }
            else -> visibleSongs.map { it.toMediaItem() } to visibleSongs.getOrNull(index)?.title
        }
        if (index !in queue.indices) return
        c.setMediaItems(queue, index, 0L)
        c.prepare()
        c.play()
        status("Playing: ${name ?: "Selected track"}")
    }

    private fun switchPlaylist(next: String, startPlayback: Boolean = false) {
        val target = if (next == "RADIO" || next == "MY RADIO") InfinityPage.RADIO else InfinityPage.MUSIC
        selectPage(target, sourceOverride = next)
        if (startPlayback) {
            if (currentDisplaySize > 0) playSelection(0)
            else status("No tracks in $source. Import a folder or choose another playlist.")
        }
    }

    private fun rotatePlaylist() {
        val choices = listOf("DEVICE", "FOLDERS", "MY RADIO", "RADIO")
        switchPlaylist(choices[(choices.indexOf(source) + 1) % choices.size], true)
    }

    private fun folderUris(): List<Uri> = folderPrefs.getStringSet("tree_uris", emptySet())
        .orEmpty().mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }

    private fun openFolderPicker() {
        runCatching {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }, REQUEST_OPEN_FOLDER)
        }.onFailure { status("Folder picker unavailable: ${it.message}") }
    }

    private fun scanFolders() {
        val generation = ++folderScanGeneration
        val trees = folderUris()
        if (trees.isEmpty()) {
            folderTracks.clear()
            filterLibrary()
            return
        }
        thread(name = "PulseFolderScan", isDaemon = true) {
            val found = runCatching { FolderAudioRepository(applicationContext).scanTrees(trees) }
            runOnUiThread {
                if (isFinishing || isDestroyed || generation != folderScanGeneration) return@runOnUiThread
                found.onSuccess {
                    folderTracks.clear()
                    folderTracks.addAll(it)
                    filterLibrary()
                    status("Imported folders: ${folderTracks.size} audio files")
                }.onFailure { status("Folder scan failed: ${it.message}") }
            }
        }
    }

    private fun shareCurrentTrack() {
        val item = controller?.currentMediaItem ?: run { status("Choose a local song first"); return }
        val uri = item.localConfiguration?.uri ?: run { status("No file is selected"); return }
        shareLocalUri(uri)
    }

    private fun shareLocalUri(uri: Uri) {
        if (uri.scheme != "content") {
            status("Only local audio files are shareable; radio audio is not a music file")
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Audio file", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(intent, "Share audio using")) }
            .onFailure { status("Cannot share this file: ${it.message}") }
    }

    private fun clearFolders() {
        AlertDialog.Builder(this)
            .setTitle("Remove imported folders?")
            .setMessage("The indexed folder list and persistent access permissions will be removed. Music files are not deleted.")
            .setPositiveButton("Remove") { _, _ ->
                folderUris().forEach { uri ->
                    runCatching { contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                folderPrefs.edit().remove("tree_uris").apply()
                folderTracks.clear()
                ++folderScanGeneration
                if (source == "FOLDERS") filterLibrary()
                status("Imported folder access cleared. No source files were modified.")
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun onTrackLongPress(index: Int) {
        val query = filterView.text?.toString()?.trim().orEmpty()
        when (source) {
            "RADIO", "MY RADIO" -> {
                val station = filteredStations(query).getOrNull(index) ?: return
                AlertDialog.Builder(this)
                    .setTitle(station.name)
                    .setItems(arrayOf("Play station", "Save as favorite", "Remove from favorites")) { _, selected ->
                        when (selected) {
                            0 -> playSelection(index)
                            1 -> status(if (radioRepo.add(station.name, station.url))
                                "Added to radio favorites" else "Station already bookmarked")
                            2 -> status(if (radioRepo.remove(station.url))
                                "Removed from favorites" else "No removable favorite found")
                        }
                        filterLibrary()
                    }.show()
            }
            "FOLDERS" -> {
                val track = folderTracks.filter { it.name.contains(query, true) || it.folder.contains(query, true) }.getOrNull(index)
                track?.let { shareLocalUri(it.uri) }
            }
            else -> visibleSongs.getOrNull(index)?.let { shareLocalUri(it.uri) }
        }
    }

    private fun addRadioDialog() {
        val nameEdit = EditText(this).apply { hint = "Station name"; setSingleLine(true) }
        val urlEdit = EditText(this).apply {
            hint = "https://station.example/live.mp3"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(4))
            addView(nameEdit)
            addView(urlEdit)
        }
        AlertDialog.Builder(this)
            .setTitle("Add HTTPS radio station")
            .setMessage("Enter a direct MP3, AAC, or HLS (.m3u8) stream URL. Playlist links ending .pls/.m3u are not supported.")
            .setView(fields)
            .setPositiveButton("Add") { _, _ ->
                if (radioRepo.add(nameEdit.text.toString(), urlEdit.text.toString())) {
                    switchPlaylist("RADIO")
                    status("Radio station saved")
                } else status("Invalid or duplicate station. Use a direct HTTPS audio stream URL.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openSystemSettings(action: String) {
        runCatching { startActivity(Intent(action)) }
            .onFailure { status("This system settings screen is not available: ${it.message}") }
    }

    private fun chooseAudioOutput() {
        if (Build.VERSION.SDK_INT >= 34) {
            val opened = runCatching { MediaRouter2.getInstance(this).showSystemOutputSwitcher() }.getOrDefault(false)
            if (opened) return
        }
        // Android controls pairing / routing; app does not force-connect arbitrary Bluetooth devices.
        openSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
        status("Select an output using Android audio controls; Bluetooth settings opened as fallback")
    }

    private fun selectMixPreset() {
        val options = SoundPresets.names.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Sound mixer · EQ profile")
            .setSingleChoiceItems(options, -1) { dialog, which ->
                val name = options[which]
                customCommand(PlaybackService.CMD_SET_PRESET, Bundle().apply {
                    putString(PlaybackService.ARG_PRESET, name)
                }) { _, ok -> status(if (ok) "Mixer EQ: $name" else "Device equalizer unavailable") }
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun discoverMalaysiaRadio() {
        status("Searching public Malaysia internet-radio directory…")
        thread(name = "PulseMalaysiaRadioScan", isDaemon = true) {
            val result = runCatching { MalaysiaRadioDirectory().scan() }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { found ->
                    if (found.isNotEmpty() && radioRepo.replaceDiscovery(found)) {
                        switchPlaylist("MY RADIO")
                        status("Saved ${found.size} Malaysia radio directory entries. Long-press to favorite.")
                    } else {
                        status("No confirmed HTTPS Malaysian stations found. Saved stations were kept.")
                    }
                }.onFailure { error ->
                    status("Radio scan unavailable: ${error.message}. Saved radio stations remain available.")
                }
            }
        }
    }

    private fun lyricKey(id: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(id.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun lyricsForCurrent() {
        val item = controller?.currentMediaItem ?: run { status("Play a local song first"); return }
        val uri = item.localConfiguration?.uri ?: return
        if (uri.scheme != "content") {
            status("Lyrics import is available for local music, not internet radio")
            return
        }
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        runCatching { startActivityForResult(picker, REQUEST_LYRICS) }
            .onFailure { status("Cannot open LRC subtitle picker: ${it.message}") }
    }

    private fun refreshLyricsIfNeeded() {
        val item = controller?.currentMediaItem
        val id = item?.mediaId?.takeIf { it.isNotBlank() }
            ?: item?.localConfiguration?.uri?.toString()
        if (lyricsTrackId == id) return
        lyricsTrackId = id
        lyricLines = emptyList()
        if (!::lyricView.isInitialized) return
        lyricView.text = "♫ Lyrics: choose Settings → Audio & lyrics → Import .lrc"
        if (id == null) return
        val saved = lyricsPrefs.getString(lyricKey(id), null) ?: return
        parseLyricsAsync(id, Uri.parse(saved))
    }

    private fun parseLyricsAsync(songId: String, lyricUri: Uri) {
        val generation = ++lyricGeneration
        thread(name = "PulseLrcReader", isDaemon = true) {
            val result = runCatching {
                val buffer = java.io.ByteArrayOutputStream()
                contentResolver.openInputStream(lyricUri)?.use { input ->
                    val part = ByteArray(4096)
                    while (true) {
                        val n = input.read(part)
                        if (n < 0) break
                        check(buffer.size() + n <= 1_000_000) { "LRC file exceeds 1 MB" }
                        buffer.write(part, 0, n)
                    }
                } ?: error("Cannot read selected LRC file")
                TimedLyrics.parse(buffer.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF"))
            }
            runOnUiThread {
                if (generation != lyricGeneration || lyricsTrackId != songId || isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess {
                    lyricLines = it
                    status(if (it.isEmpty()) "LRC has no valid timed lines" else "Loaded ${it.size} synchronized LRC subtitles")
                }.onFailure { error ->
                    lyricLines = emptyList()
                    status("Cannot load lyrics: ${error.message}")
                }
            }
        }
    }

    private fun showLyricDialog() {
        if (lyricLines.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Synchronized song lyrics")
                .setMessage("Import a local .lrc file for the current song first. No copyrighted lyrics are fetched automatically.")
                .setPositiveButton("Import .lrc") { _, _ -> lyricsForCurrent() }
                .setNegativeButton("Close", null).show()
            return
        }
        val text = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(18), dp(16), dp(18))
            text = lyricLines.take(600).joinToString("\n\n") { it.text }
        }
        val scroll = ScrollView(this).apply { addView(text) }
        AlertDialog.Builder(this)
            .setTitle("Lyrics · synchronized line shown in mini-player")
            .setView(scroll)
            .setPositiveButton("Import another .lrc") { _, _ -> lyricsForCurrent() }
            .setNegativeButton("Close", null).show()
    }

    private fun showCustomEqualizer() {
        val values = intArrayOf(customLow, customMid, customHigh)
        val labels = arrayOf("Bass (under 250 Hz)", "Midrange (250–4000 Hz)", "Treble (over 4000 Hz)")
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(8))
        }
        labels.forEachIndexed { index, name ->
            val text = label("$name · ${values[index]} dB", 13f, COLOR_MUTED)
            layout.addView(text)
            val slider = SeekBar(this).apply {
                max = 12
                progress = values[index] + 6
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                        values[index] = progress - 6
                        text.text = "$name · ${values[index]} dB"
                    }
                })
            }
            layout.addView(slider)
        }
        AlertDialog.Builder(this)
            .setTitle("Custom EQ · ±6 dB per region")
            .setMessage("Adjust conservatively to avoid distortion. Uses device EQ, not a full parametric processor.")
            .setView(layout)
            .setPositiveButton("Apply") { _, _ ->
                customCommand(PlaybackService.CMD_SET_CUSTOM, Bundle().apply {
                    putInt(PlaybackService.ARG_CUSTOM_BASS, values[0])
                    putInt(PlaybackService.ARG_CUSTOM_MID, values[1])
                    putInt(PlaybackService.ARG_CUSTOM_TREBLE, values[2])
                }) { _, ok ->
                    if (ok) {
                        customLow = values[0]
                        customMid = values[1]
                        customHigh = values[2]
                    }
                    status(if (ok) "Custom EQ applied" else "Device equalizer unavailable; settings saved for compatible output")
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun requestSpectrum() {
        if (!powerSaving.allowSpectrum()) {
            status("Spectrum disabled in Ultra Saving. Change Power Saving mode to enable it.")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AlertDialog.Builder(this)
                .setTitle("Optional live audio visualizer")
                .setMessage("Android requires audio-capture permission for FFT visualization. PulsePlayer uses this only to display the current song spectrum, does not record sound to disk, and stops capture when closed.")
                .setPositiveButton("Allow") { _, _ ->
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_SPECTRUM_PERMISSION)
                }
                .setNegativeButton("Cancel", null).show()
        } else showSpectrum()
    }

    private fun showSpectrum() {
        if (!powerSaving.allowSpectrum()) {
            status("Spectrum disabled in Ultra Saving")
            return
        }
        customCommand(PlaybackService.CMD_STATUS) { extras, success ->
            if (!success || isFinishing || isDestroyed) return@customCommand
            val sessionId = extras.getInt(PlaybackService.ARG_AUDIO_SESSION_ID, -1)
            if (sessionId <= 0) {
                status("Start playback before opening the audio spectrum")
                return@customCommand
            }
            spectrumView?.stop()
            val view = SpectrumView(this, if (powerSaving.effectiveMode() == PowerSavingManager.Mode.ECO) 6 else 15).apply {
                setBackgroundColor(COLOR_BG)
                minimumHeight = dp(240)
            }
            if (!view.start(sessionId)) {
                status("Audio spectrum unsupported on this playback route")
                return@customCommand
            }
            spectrumView = view
            AlertDialog.Builder(this)
                .setTitle("Live music spectrum · FFT")
                .setView(view)
                .setPositiveButton("Close", null)
                .create().also { dialog ->
                    dialog.setOnDismissListener {
                        view.stop()
                        if (spectrumView === view) spectrumView = null
                    }
                    dialog.show()
                }
        }
    }

    private fun playDocument(uri: Uri) {
        val c = controller ?: run { pendingPickedUri = uri; return }
        var name = "Selected audio file"
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(0)?.ifBlank { name } ?: name
                    }
                }
        }
        val media = MediaItem.Builder().setUri(uri)
            .setMediaId(uri.toString())
            .setMediaMetadata(MediaMetadata.Builder().setTitle(name).build())
            .build()
        c.setMediaItem(media)
        c.prepare()
        c.play()
        status("Opened: $name")
    }

    private fun openFilePicker() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(picker, REQUEST_OPEN_AUDIO)
    }

    @Deprecated("Kept for standalone Activity with no AndroidX Activity dependency")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OPEN_FOLDER && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val persist = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (persist == 0) {
                status("Folder permission not granted")
                return
            }
            val saved = runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)
            if (!saved) {
                status("This file provider does not support persistent folder access")
                return
            }
            val selections = folderPrefs.getStringSet("tree_uris", emptySet()).orEmpty().toMutableSet()
            selections.add(uri.toString())
            folderPrefs.edit().putStringSet("tree_uris", selections).apply()
            switchPlaylist("FOLDERS")
            scanFolders()
        }
        if (requestCode == REQUEST_LYRICS && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val id = controller?.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
                ?: controller?.currentMediaItem?.localConfiguration?.uri?.toString()
            if (id == null) {
                status("Play a local track before attaching LRC lyrics")
                return
            }
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            lyricsPrefs.edit().putString(lyricKey(id), uri.toString()).apply()
            lyricsTrackId = id
            parseLyricsAsync(id, uri)
        }
        if (requestCode == REQUEST_OPEN_AUDIO && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.onFailure { status("File opened for this session; persistable access unavailable") }
            playDocument(uri)
        }
    }

    private fun resolvePendingAction() {
        val action = pendingShortcut ?: return
        val c = controller ?: return
        if (action == "shuffle" && songs.isEmpty() && scanning) return
        when (action) {
            "resume" -> {
                if (c.mediaItemCount > 0) {
                    c.prepare()
                    c.play()
                } else if (visibleSongs.isNotEmpty()) {
                    playSelection(0)
                } else status("No previous track. Choose a song or Open File.")
            }
            "shuffle" -> {
                if (songs.isNotEmpty()) {
                    // Shuffle all songs, regardless of the current search filter.
                    c.setMediaItems(songs.shuffled().map { it.toMediaItem() })
                    c.shuffleModeEnabled = true
                    c.prepare()
                    c.play()
                } else status("No music in the device library")
            }
            "radio" -> { switchPlaylist("RADIO", true) }
            "next" -> {
                if (c.hasNextMediaItem()) {
                    c.seekToNextMediaItem()
                    c.play()
                } else status("No next track in the queue")
            }
        }
        pendingShortcut = null
    }

    private fun publishShortcuts() {
        if (Build.VERSION.SDK_INT < 25) return
        val shortcutManager = getSystemService(ShortcutManager::class.java) ?: return
        val shortcuts = listOf(
            "resume" to "Resume playback",
            "shuffle" to "Shuffle all",
            "next" to "Next track",
            "radio" to "Internet radio"
        ).map { (action, label) ->
            val open = Intent(this, MainActivity::class.java).apply {
                this.action = Intent.ACTION_VIEW
                putExtra(EXTRA_SHORTCUT, action)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            ShortcutInfo.Builder(this, action)
                .setShortLabel(label)
                .setLongLabel(label)
                .setIcon(Icon.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(open)
                .build()
        }
        runCatching { shortcutManager.setDynamicShortcuts(shortcuts) }
            .onFailure { status("Launcher shortcuts unavailable on this device") }
    }

    private fun refreshNowPlaying() {
        val c = controller
        val media = c?.currentMediaItem
        titleView.setTextIfChanged(media?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
            ?: "Choose a track")
        artistView.setTextIfChanged(media?.mediaMetadata?.artist?.toString()?.takeIf { it.isNotBlank() }
            ?: "Local audio • ExoPlayer")
        val pauseAction = c != null && TransportPolicy.action(media != null, c.playWhenReady,
            c.playbackState == Player.STATE_IDLE, c.playbackState == Player.STATE_ENDED) == TransportPolicy.Action.PAUSE
        playButton.setTextIfChanged(if (pauseAction) "Ⅱ" else "▶")
        val description = if (pauseAction) "Pause" else "Play"
        if (!android.text.TextUtils.equals(playButton.contentDescription, description)) {
            playButton.contentDescription = description
        }
        if (playButton.isEnabled != (media != null)) playButton.isEnabled = media != null
        val mediaVisibility = if (media == null) View.GONE else View.VISIBLE
        if (seekBar.visibility != mediaVisibility) seekBar.visibility = mediaVisibility
        if (progressView.visibility != mediaVisibility) progressView.visibility = mediaVisibility
        val lyricVisibility = if (media != null && (!compactLandscape() || lyricLines.isNotEmpty())) View.VISIBLE else View.GONE
        if (lyricView.visibility != lyricVisibility) lyricView.visibility = lyricVisibility
        val duration = c?.duration ?: C.TIME_UNSET
        val current = c?.currentPosition?.coerceAtLeast(0L) ?: 0L
        if (!seeking) {
            val time = "${formatTime(current)}  /  ${formatTime(duration)}"
            progressView.setTextIfChanged(if (c?.playbackState == Player.STATE_BUFFERING) "Buffering · $time" else time)
        }
        refreshLyricsIfNeeded()
        val lyricIndex = TimedLyrics.activeIndex(lyricLines, current)
        lyricView.setTextIfChanged(if (lyricIndex >= 0) "♫ ${lyricLines[lyricIndex].text}"
            else if (lyricLines.isNotEmpty()) "♫ Lyrics begin soon…"
            else "♫ Lyrics: Settings → Audio & lyrics → Import .lrc")
        if (!seeking) {
            if (duration > 0L && duration != C.TIME_UNSET && c?.isCurrentMediaItemLive != true) {
                val max = duration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                val position = current.coerceAtMost(max.toLong()).toInt()
                if (seekBar.max != max) seekBar.max = max
                if (seekBar.progress != position) seekBar.progress = position
                if (!seekBar.isEnabled) seekBar.isEnabled = true
            } else {
                if (seekBar.progress != 0) seekBar.progress = 0
                if (seekBar.max != 100) seekBar.max = 100
                if (seekBar.isEnabled) seekBar.isEnabled = false
            }
        }
    }

    private fun TextView.setTextIfChanged(value: CharSequence) {
        if (!android.text.TextUtils.equals(text, value)) text = value
    }

    private fun formatTime(ms: Long): String {
        if (ms < 0 || ms == C.TIME_UNSET) return "--:--"
        val seconds = ms / 1000L
        return if (seconds >= 3600L) {
            String.format(Locale.US, "%d:%02d:%02d", seconds / 3600L, (seconds / 60L) % 60L, seconds % 60L)
        } else String.format(Locale.US, "%02d:%02d", seconds / 60L, seconds % 60L)
    }

    private fun status(message: String) {
        if (::statusView.isInitialized) statusView.text = message
    }

    private fun customCommand(action: String, bundle: Bundle = Bundle.EMPTY, onResult: ((Bundle, Boolean) -> Unit)? = null) {
        val c = controller ?: run { status("Playback service not connected"); return }
        val future = c.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), bundle)
        future.addListener({
            val result = runCatching { future.get() }.getOrElse {
                status("Audio command failed: ${it.message}")
                return@addListener
            }
            val success = result.resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS
            onResult?.invoke(result.extras, success)
            if (!success && onResult == null) status("Effect unavailable on current audio output")
        }, uiExecutor)
    }

    private fun fetchEffectCapabilities() {
        customCommand(PlaybackService.CMD_STATUS) { result, ok ->
            if (!ok) return@customCommand
            val eq = result.getBoolean(PlaybackService.ARG_EQ_SUPPORTED)
            val bass = result.getBoolean(PlaybackService.ARG_BASS_SUPPORTED)
            val preset = result.getString(PlaybackService.ARG_PRESET, "Auto Enhance")
            val strength = result.getInt(PlaybackService.ARG_BASS, 0)
            bassStrength = strength
            customLow = result.getInt(PlaybackService.ARG_CUSTOM_BASS, 0)
            customMid = result.getInt(PlaybackService.ARG_CUSTOM_MID, 0)
            customHigh = result.getInt(PlaybackService.ARG_CUSTOM_TREBLE, 0)
            status("Audio effects: EQ ${if (eq) "available" else "unsupported"}, Bass ${if (bass) "available" else "unsupported"} • $preset")
        }
    }

    private fun filteredStations(query: String): List<RadioRepository.Station> =
        radioRepo.stations().filter { station ->
            (source != "MY RADIO" || station.name.startsWith("MY ·")) &&
                station.name.contains(query, ignoreCase = true)
        }

    private fun openProvider(destination: String) {
        val url = when (destination) {
            "YouTube" -> "https://www.youtube.com/"
            "YouTube Music" -> "https://music.youtube.com/"
            "JOOX" -> "https://www.joox.com/"
            "Spotify" -> "https://open.spotify.com/"
            "RTM Radio Malaysia" -> "https://radio.rtm.gov.my/"
            "BFM 89.9" -> "https://www.bfm.my/"
            "ERA Malaysia" -> "https://era.je/"
            "MY FM" -> "https://my.com.my/"
            else -> return
        }
        if (destination == "YouTube Music") {
            showPicker("YouTube Music", arrayOf("Browse inside Pulse", "Official app · screen-off when supported")) {
                if (it == 0) startActivity(Intent(this, ProviderBrowserActivity::class.java)
                    .putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, destination))
                else openOfficialMusic()
            }
            return
        }
        if (destination in listOf("YouTube", "YouTube Music", "JOOX", "Spotify")) {
            val mode = powerSaving.effectiveMode()
            if (mode != PowerSavingManager.Mode.OFF) {
                status("$destination opens in its own app/browser; Pulse Player cannot control its video quality or battery usage. Power mode: ${mode.name}.")
            }
        }
        runCatching {
            if (destination in setOf("YouTube", "YouTube Music", "JOOX", "Spotify")) {
                startActivity(Intent(this, ProviderBrowserActivity::class.java).apply {
                    putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, destination)
                })
            } else {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                })
            }
        }.onFailure {
            status("Cannot open $destination: ${it.message}")
        }
    }

    private fun showPicker(title: String, options: Array<String>, selected: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(options) { dialog, which ->
                dialog.dismiss()
                selected(which)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPlaylistDialog() {
        if (page == InfinityPage.RADIO) {
            showPicker("Radio source", arrayOf("Malaysia stations", "All stations")) {
                switchPlaylist(if (it == 0) "MY RADIO" else "RADIO")
            }
        } else {
            showPicker("Music source", arrayOf("Device music", "Imported folders")) {
                switchPlaylist(if (it == 0) "DEVICE" else "FOLDERS")
            }
        }
    }

    private fun showMoreMenu() = showPicker("Settings & tools", arrayOf(
        "Playback", "Audio & lyrics", "Connections", "Power saving", "Media diagnostics", "Library layout", "App updates", "Network privacy", "Background playback help"
    )) { index ->
        when (index) {
            0 -> showMoreAction(MoreMenuContract.Action.PLAYBACK)
            1 -> showPicker("Audio & lyrics", arrayOf("Mixer / effects", "Lyrics / subtitles", "Live spectrum")) {
                showMoreAction(listOf(MoreMenuContract.Action.AUDIO, MoreMenuContract.Action.LYRICS, MoreMenuContract.Action.SPECTRUM)[it])
            }
            2 -> showMoreAction(MoreMenuContract.Action.CONNECTION)
            3 -> showMoreAction(MoreMenuContract.Action.POWER)
            4 -> showPicker("Media diagnostics", arrayOf("Live activity", "Inspect media URL")) {
                if (it == 0) PulseLiveActivityDialog.show(this)
                else showMoreAction(MoreMenuContract.Action.INSPECT)
            }
            5 -> showLibraryLayout()
            6 -> PulseUpdateManager.settings(this)
            7 -> NetworkPrivacy.settings(this)
            8 -> showBackgroundPlaybackHelp()
        }
    }

    private fun showLibraryLayout() {
        val modes = LibraryColumnPolicy.Mode.entries
        AlertDialog.Builder(this).setTitle("Song list layout")
            .setSingleChoiceItems(modes.map { it.title }.toTypedArray(), libraryMode.ordinal) { dialog, index ->
                libraryMode = modes[index]
                layoutPrefs.edit().putString("library_columns", libraryMode.name).apply()
                updateLibraryColumns()
                dialog.dismiss()
            }.setNegativeButton("Close", null).show()
    }

    private fun updateLibraryColumns() {
        if (!::trackList.isInitialized) return
        val widthDp = (trackList.width / resources.displayMetrics.density).toInt()
        val columns = LibraryColumnPolicy.columns(libraryMode, widthDp, compactLandscape(), page == InfinityPage.MUSIC)
        if (trackList.numColumns != columns) {
            val first = trackList.firstVisiblePosition.coerceAtLeast(0)
            trackList.numColumns = columns
            if (trackAdapter.count > 0) trackList.setSelection(first.coerceAtMost(trackAdapter.count - 1))
        }
    }

    private fun showMoreAction(action: MoreMenuContract.Action) {
        when (action) {
            MoreMenuContract.Action.IMPORT -> showPicker("Import music", arrayOf("Open audio file", "Import folder", "Remove saved folder permissions")) {
                when (it) { 0 -> openFilePicker(); 1 -> openFolderPicker(); 2 -> clearFolders() }
            }
            MoreMenuContract.Action.ONLINE -> showPicker("Online music · official services", arrayOf("YouTube", "YouTube Music", "JOOX", "Spotify")) {
                openProvider(arrayOf("YouTube", "YouTube Music", "JOOX", "Spotify")[it])
            }
            MoreMenuContract.Action.YOUTUBE -> showYtDownloadDialog()
            MoreMenuContract.Action.RADIO -> showPicker("Radio tools", arrayOf(
                "Discover Malaysia stations", "Add HTTPS stream",
                "RTM official radio", "BFM 89.9 official player", "ERA official player", "MY FM official player"
            )) {
                when (it) {
                    0 -> discoverMalaysiaRadio()
                    1 -> addRadioDialog()
                    2 -> openProvider("RTM Radio Malaysia")
                    3 -> openProvider("BFM 89.9")
                    4 -> openProvider("ERA Malaysia")
                    5 -> openProvider("MY FM")
                }
            }
            MoreMenuContract.Action.AUDIO -> showAudioMenu()
            MoreMenuContract.Action.LYRICS -> showPicker("Lyrics / subtitles", arrayOf("Import local .lrc for playing track", "View lyrics")) {
                when (it) { 0 -> lyricsForCurrent(); 1 -> showLyricDialog() }
            }
            MoreMenuContract.Action.SPECTRUM -> requestSpectrum()
            MoreMenuContract.Action.PLAYBACK -> showPlaybackMenu()
            MoreMenuContract.Action.CONNECTION -> showPicker("Connection options", arrayOf("Android Bluetooth settings", "Change audio output", "Android Wi-Fi settings")) {
                when (it) {
                    0 -> openSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
                    1 -> chooseAudioOutput()
                    2 -> openSystemSettings(Settings.ACTION_WIFI_SETTINGS)
                }
            }
            MoreMenuContract.Action.SHARE -> shareCurrentTrack()
            MoreMenuContract.Action.POWER -> showPowerSavingDialog()
            MoreMenuContract.Action.INSPECT -> Phase1InspectorDialog.show(this)
            MoreMenuContract.Action.STORY -> startActivity(Intent(this, StoryHubActivity::class.java))
        }
    }

    private val ytDlp by lazy { YtDlpManager(this) }

    private fun showYtDownloadDialog() {
        val formats = YtDlpManager.FORMATS.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose audio format · authorized media only")
            .setItems(formats) { dialog, which ->
                dialog.dismiss()
                showYtUrlDialog(formats[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showYtUrlDialog(format: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val urlBox = EditText(this).apply {
            hint = "https://www.youtube.com/watch?v=…"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            root.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        val thumbBox = CheckBox(this).apply {
            text = "Save cover image too (thumbnail)"
            root.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        val progressView = TextView(this).apply {
            visibility = View.GONE
            text = "Starting…"
            root.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Download $format")
            .setView(root)
            .setPositiveButton("Download") { d, _ ->
                val url = urlBox.text.toString().trim()
                if (!YtDlpManager.isSupportedUrl(url)) {
                    status("Enter a YouTube / YouTube Music link")
                    return@setPositiveButton
                }
                progressView.visibility = View.VISIBLE
                ytDlp.start(url, format, thumbBox.isChecked,
                    onProgress = { p ->
                        clock.post {
                            val speedPart = p.speed?.let { " · $it" } ?: ""
                            val etaPart = p.etaSeconds?.let {
                                " · ETA ${"%.0f".format(it / 60.0)}m${"%.0f".format(it % 60.0)}s"
                            } ?: ""
                            progressView.text = "Downloading… ${"%.0f".format(p.percent)}%$speedPart$etaPart"
                        }
                    },
                    onComplete = { files ->
                        thread {
                            files.forEach { ytDlp.importToMediaStore(it) }
                            val dirText = runCatching { ytDlp.resolveDownloadDir() }
                                .getOrNull()?.absolutePath ?: "Pulse Player downloads"
                            val playUri = runCatching {
                                files.firstOrNull()?.let {
                                    ytDlp.mediaStoreUriFor(it) ?: Uri.fromFile(it)
                                }
                            }.getOrNull()
                            clock.post {
                                AlertDialog.Builder(this)
                                    .setTitle(files.firstOrNull()?.name ?: "Downloaded")
                                    .setMessage("$dirText\n${files.size} file(s) saved. Play it now?")
                                    .setPositiveButton("Play") { dd, _ ->
                                        dd.dismiss()
                                        playUri?.let { playDocument(it) }
                                    }
                                    .setNeutralButton("OK", null)
                                    .show()
                            }
                        }
                    },
                    onError = { message ->
                        clock.post {
                            progressView.text = message
                            status(message)
                        }
                    }
                )
            }
            .setNegativeButton("Cancel", null)
            .setCancelable(false)
            .show()
    }

    private fun showBackgroundPlaybackHelp() {
        val power = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val battery = if (power.isIgnoringBatteryOptimizations(packageName)) "Battery optimization exemption: enabled"
            else "Battery optimization exemption: not enabled"
        AlertDialog.Builder(this).setTitle("Smart background playback")
            .setMessage("Local music and authorized audio keep playing via the media service when the screen locks. Video stays visible while playing; YouTube Music screen-off depends on the official provider.\n\n${battery}")
            .setPositiveButton("App battery settings") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
                    .onFailure { status("Open Android Settings → Apps → Pulse Player → Battery.") }
            }.setNegativeButton("Close", null).show()
    }

    private fun showPowerSavingDialog() {
        val modes = PowerSavingManager.Mode.values()
        val labels = arrayOf(
            "Auto Smart · adapt to battery level",
            "Eco · slower interface refresh",
            "Ultra Saving · minimal optional UI activity",
            "Off · normal performance"
        )
        AlertDialog.Builder(this)
            .setTitle("Smart Power Saving")
            .setSingleChoiceItems(labels, modes.indexOf(powerSaving.mode)) { dialog, selected ->
                powerSaving.mode = modes[selected]
                if (!powerSaving.allowSpectrum()) spectrumView?.stop()
                status("Power mode: ${powerSaving.mode.name} · effective ${powerSaving.effectiveMode().name}")
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAudioMenu() = showPicker("Pulse Smart Audio · native playback", arrayOf(
        "Choose EQ preset (Auto Enhance / Flat / others)", "Custom 3-band equalizer", "Manual bass strength", "Android system sound settings"
    )) {
        when (it) {
            0 -> selectMixPreset()
            1 -> showCustomEqualizer()
            2 -> showBassDialog()
            3 -> openSystemSettings(Settings.ACTION_SOUND_SETTINGS)
        }
    }

    private fun showBassDialog() {
        val slider = SeekBar(this).apply {
            max = 1000
            progress = bassStrength
        }
        AlertDialog.Builder(this)
            .setTitle("Bass boost · device dependent")
            .setMessage("0 = disabled. Auto Enhance disables extra bass boost; choose a manual EQ preset to use it. Keep a moderate listening level.")
            .setView(slider)
            .setPositiveButton("Apply") { _, _ ->
                val level = slider.progress
                customCommand(PlaybackService.CMD_SET_BASS, Bundle().apply {
                    putInt(PlaybackService.ARG_BASS, level)
                }) { _, success ->
                    if (success) bassStrength = level
                    status(if (success) "Bass: $level / 1000" else "BassBoost not supported on this output")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPlaybackMenu() = showPicker("Playback options", arrayOf(
        "Toggle shuffle", "Cycle repeat", "Change speed", "Sleep timer", "Seek back 10s", "Seek forward 10s", "Next playlist and play"
    )) {
        val c = controller
        when (it) {
            0 -> c?.let { player ->                player.shuffleModeEnabled = !player.shuffleModeEnabled
                status(if (player.shuffleModeEnabled) "Shuffle ON" else "Shuffle OFF")
            }
            1 -> c?.let { player ->
                player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                status("Repeat mode: ${player.repeatMode}")
            }
            2 -> c?.let { player ->
                val speeds = floatArrayOf(0.75f, 1f, 1.25f, 1.5f, 2f)
                val current = speeds.indexOfFirst { speed -> kotlin.math.abs(speed - player.playbackParameters.speed) < 0.01f }
                val next = speeds[(current + 1).coerceAtLeast(0) % speeds.size]
                player.setPlaybackParameters(PlaybackParameters(next))
                status("Speed: ${next}×")
            }
            3 -> showPicker("Stop playback after", arrayOf("Off", "15 minutes", "30 minutes", "60 minutes")) { index ->
                val minutes = intArrayOf(0, 15, 30, 60)[index]
                customCommand(PlaybackService.CMD_SET_SLEEP, Bundle().apply {
                    putInt(PlaybackService.ARG_MINUTES, minutes)
                }) { _, success ->
                    if (success) status(if (minutes == 0) "Sleep timer off" else "Sleep in ${minutes} minutes")
                }
            }
            4 -> seekRelative(-10_000L)
            5 -> seekRelative(10_000L)
            6 -> rotatePlaylist()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("infinity.page", page.name)
        outState.putString("library_query", filterView.text?.toString().orEmpty())
        outState.putString("infinity.music", musicSource)
        outState.putString("infinity.radio", radioSource)
        super.onSaveInstanceState(outState)
    }

    private fun selectPage(target: InfinityPage, incoming: Float = 0f, sourceOverride: String? = null) {
        val changed = page != target
        if (target == InfinityPage.MUSIC || target == InfinityPage.RADIO) {
            source = sourceOverride ?: if (target == InfinityPage.MUSIC) musicSource else radioSource
            if (target == InfinityPage.MUSIC) musicSource = source else radioSource = source
            filterLibrary()
        }
        page = target
        updateLibraryColumns()
        PulseActivityLog.record(PulseActivityLog.page(target), PulseEvent.ACTIVE)
        if (::contextualTools.isInitialized) {
            contextualTools.text = if (target == InfinityPage.RADIO) "Stations / add" else "Streaming"
        }
        val active = panels.getValue(target)
        panels.values.distinct().forEach {
            it.animate().cancel()
            it.translationX = 0f
            it.visibility = if (it === active) View.VISIBLE else View.GONE
        }
        swipeHost.activate(target, active)
        pageIndicator.text = "${target.title} · ${target.ordinal + 1}/5 · Swipe ← / →"
        pageTabs.forEach { (key, tab) ->
            tab.isSelected = key == target
            tab.setTextColor(if (key == target) COLOR_ACCENT else Color.WHITE)
            tab.contentDescription = if (key == target) "${key.title}, selected" else key.title
        }
        if (changed && incoming != 0f) {
            active.translationX = incoming
            active.animate().translationX(0f).setDuration(180L).start()
        }
    }

    private val youtubeDiscovery by lazy { YouTubeDiscoveryStore(this) }

    private fun showYouTubeSearch(initial: String = "") {
        val p = YouTubeDiscoveryPolicy
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val input = EditText(this).apply {
            hint = "Search videos or music"
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(p.QUERY_LIMIT))
            setText(initial)
        }
        body.addView(input)
        fun choice(label: String, options: List<String>): android.widget.Spinner {
            body.addView(TextView(this).apply { text = label })
            return android.widget.Spinner(this).apply {
                adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_item, options).also {
                    it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                minimumHeight = dp(48)
                body.addView(this)
            }
        }
        val language = choice("Language hint", p.languages)
        val content = choice("Content hint", p.content)
        val recency = choice("Date / popularity hint", p.recency)
        val duration = choice("Duration hint", p.duration)
        val quality = choice("Quality hint", p.quality)
        val captions = choice("Subtitles hint", p.captions)
        body.addView(TextView(this).apply {
            text = "Hints refine keywords. Use YouTube Filters on results for exact date, duration, type and other supported filters."
        })
        val scroll = ScrollView(this).apply { addView(body) }
        val dialog = AlertDialog.Builder(this).setTitle("Smart YouTube search").setView(scroll)
            .setPositiveButton("Search", null).setNeutralButton("Save preset", null)
            .setNegativeButton("Cancel", null).create()
        dialog.setOnShowListener {
            fun query(): String = p.compose(input.text.toString(), language.selectedItem.toString(),
                content.selectedItem.toString(), recency.selectedItem.toString(), duration.selectedItem.toString(),
                quality.selectedItem.toString(), captions.selectedItem.toString())
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val q = query()
                if (q.isEmpty()) input.error = "Enter a search term"
                else { dialog.dismiss(); openYouTubeShortcut(q) }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val q = query()
                if (q.isEmpty()) input.error = "Enter a search term"
                else {
                    youtubeDiscovery.saveFavorite(q)
                    Toast.makeText(this, "Search preset saved", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun openYouTubeShortcut(query: String) {
        val clean = YouTubeDiscoveryPolicy.clean(query)
        if (clean.isEmpty()) return
        startActivity(Intent(this, ProviderBrowserActivity::class.java).apply {
            putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, "YouTube")
            putExtra(ProviderBrowserActivity.EXTRA_SEARCH, clean)
        })
    }

    private fun showYouTubeRecentSearch() {
        val items = youtubeDiscovery.searches()
        if (items.isEmpty()) {
            Toast.makeText(this, "No recent searches", Toast.LENGTH_SHORT).show()
            return
        }
        showPicker("Recent searches", items.toTypedArray()) { index -> openYouTubeShortcut(items[index]) }
    }

    private fun showYouTubeRecentVideos() {
        val items = youtubeDiscovery.opened()
        if (items.isEmpty()) {
            Toast.makeText(this, "No recently opened videos", Toast.LENGTH_SHORT).show()
            return
        }
        showPicker("Recently opened videos", items.map { it.title.ifBlank { "Video " + it.id } }.toTypedArray()) { index ->
            startActivity(Intent(this, ProviderBrowserActivity::class.java).apply {
                putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, "YouTube")
                putExtra(ProviderBrowserActivity.EXTRA_VIDEO_ID, items[index].id)
            })
        }
    }

    private fun showYouTubeFavorites() {
        val items = youtubeDiscovery.favorites()
        if (items.isEmpty()) {
            showYouTubeSearch()
            return
        }
        showPicker("Saved search presets", items.toTypedArray()) { index ->
            val q = items[index]
            AlertDialog.Builder(this).setTitle(q)
                .setItems(arrayOf("Search now", "Edit / save a new preset", "Remove preset")) { _, action ->
                    when (action) {
                        0 -> openYouTubeShortcut(q)
                        1 -> showYouTubeSearch(q)
                        2 -> youtubeDiscovery.removeFavorite(q)
                        else -> Unit
                    }
                }.setNegativeButton("Close", null).show()
        }
    }

    private fun showYouTubeHistorySettings() {
        val enabled = youtubeDiscovery.enabled()
        AlertDialog.Builder(this).setTitle("YouTube history")
            .setItems(arrayOf(if (enabled) "Pause history" else "Enable history", "Clear search and opened history",
                "Delete a recent search", "Delete an opened video")) { _, action ->
                when (action) {
                    0 -> youtubeDiscovery.setEnabled(!enabled)
                    1 -> AlertDialog.Builder(this).setTitle("Clear local YouTube history?")
                    .setMessage("Saved search presets will be kept. This does not clear your YouTube account history.")
                    .setPositiveButton("Clear") { _, _ -> youtubeDiscovery.clearHistory() }
                    .setNegativeButton("Cancel", null).show()
                    2 -> {
                        val items = youtubeDiscovery.searches()
                        if (items.isNotEmpty()) showPicker("Delete search", items.toTypedArray()) { index ->
                            youtubeDiscovery.removeSearch(items[index])
                        } else Toast.makeText(this, "No recent searches", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        val items = youtubeDiscovery.opened()
                        if (items.isNotEmpty()) showPicker("Delete opened video",
                            items.map { it.title.ifBlank { "Video " + it.id } }.toTypedArray()) { index ->
                            youtubeDiscovery.removeOpened(items[index].id)
                        } else Toast.makeText(this, "No recently opened videos", Toast.LENGTH_SHORT).show()
                    }
                    else -> Unit
                }
            }.setNegativeButton("Close", null).show()
    }

    private fun showStreaming() = StreamingDirectoryDialog.show(this, StreamingDirectory.musicCategories)

    private fun openOfficialLink(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
            .onFailure { status("No supported browser or app") }
    }

    private fun compactLandscape(): Boolean = AdaptiveUiPolicy.compact(
        resources.configuration.screenWidthDp, resources.configuration.screenHeightDp, isTelevisionUi())

    private fun openOfficialMusic() {
        val uri = Uri.parse("https://music.youtube.com/")
        val intent = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.youtube.music")
            .addCategory(Intent.CATEGORY_BROWSABLE)
        runCatching { startActivity(intent) }.onFailure { openOfficialLink(uri.toString()) }
        status("Screen-off playback depends on YouTube Music account and provider support.")
    }

    private fun showYouTubeGroup(group: YouTubeShortcutCatalog.Group) {
        val items = YouTubeShortcutCatalog.items.filter { it.group == group }
        showPicker(group.title, items.map { it.label }.toTypedArray()) { index ->
            openYouTubeShortcut(items[index].query)
        }
    }

    /** Offline vector-style thumbnail: no bitmap decoding or network on the UI thread. */
    private fun cinematicCard(name: String, action: () -> Unit): Button {
        val key = name.lowercase(Locale.ROOT)
        val (glyph, tint) = when {
            "drama" in key || "story" in key -> "▶" to 0xFF713C85.toInt()
            "youtube" in key -> "▶" to 0xFF923044.toInt()
            "novel" in key -> "▤" to 0xFF76572D.toInt()
            "radio" in key -> "◉" to 0xFF22665D.toInt()
            "movie" in key || "cinema" in key || "video" in key -> "▣" to 0xFF344D91.toInt()
            "music" in key || "audio" in key -> "♫" to 0xFF17677B.toInt()
            else -> "◆" to 0xFF344F70.toInt()
        }
        return button(name, action).apply {
            textSize = 13f
            maxLines = 2
            gravity = android.view.Gravity.CENTER
            val artwork = object : android.graphics.drawable.Drawable() {
                private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                override fun draw(canvas: android.graphics.Canvas) {
                    val b = bounds
                    paint.color = 0xFFBCEFFF.toInt()
                    paint.textSize = b.height() * .78f
                    paint.textAlign = android.graphics.Paint.Align.CENTER
                    canvas.drawText(glyph, b.exactCenterX(), b.exactCenterY() - (paint.ascent() + paint.descent()) / 2f, paint)
                }
                override fun setAlpha(alpha: Int) { paint.alpha = alpha }
                override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
                @Deprecated("Deprecated in Android")
                override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
            }
            artwork.setBounds(0, 0, dp(42), dp(if (compactLandscape()) 28 else 46))
            setCompoundDrawables(null, artwork, null, null)
            compoundDrawablePadding = dp(3)
            val gradient = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(tint, 0xFF101827.toInt())).apply { cornerRadius = dp(12).toFloat() }
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x4475E2C0), gradient, null)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            contentDescription = name
        }
    }

    private fun makeInfinityPanel(title: String, subtitle: String, actions: List<Pair<String, () -> Unit>>): View {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(12), dp(6), dp(12)) }
        content.addView(label(title, 22f, COLOR_ACCENT, true))
        content.addView(label(subtitle, 14f, COLOR_MUTED), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        val columns = AdaptiveUiPolicy.columns(resources.configuration.screenWidthDp, compactLandscape())
        actions.chunked(columns).forEach { items ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEachIndexed { index, (name, action) ->
                row.addView(cinematicCard(name, action),
                    LinearLayout.LayoutParams(0, dp(if (compactLandscape()) 76 else 112), 1f).apply { if (index > 0) marginStart = dp(6) })
            }
            repeat(columns - items.size) { row.addView(View(this), LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) }) }
            content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        return ScrollView(this).apply { isFillViewport = true; addView(content) }
    }

    private fun buildUi() {
        val compact = compactLandscape()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BG)
        }
        val shell = LinearLayout(this).apply {
            orientation = if (compact) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BG)
            setPadding(dp(if (compact) 6 else 12), dp(if (compact) 3 else 8), dp(if (compact) 6 else 12), dp(if (compact) 3 else 8))
        }
        shell.addView(root, if (compact) LinearLayout.LayoutParams(0, -1, 1f) else LinearLayout.LayoutParams(-1, -1))
        val rail = if (compact) LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), 0, 0, 0)
            shell.addView(this, LinearLayout.LayoutParams(dp(AdaptiveUiPolicy.railWidth(resources.configuration.screenWidthDp)), -1))
        } else root
        if (Build.VERSION.SDK_INT >= 30) {
            shell.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val h = dp(if (compact) 6 else 12)
                val v = dp(if (compact) 3 else 8)
                view.setPadding(h + bars.left, v + bars.top, h + bars.right, v + bars.bottom)
                insets
            }
        }
        setContentView(shell)

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val brand = label(if (compact) "♫ PULSE" else "♫  PULSE PLAYER", if (compact) 15f else 18f, COLOR_ACCENT, true)
        toolbar.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
        })
        toolbar.addView(button("⚙ Settings") { showMoreMenu() }, LinearLayout.LayoutParams(dp(100), dp(48)))
        root.addView(toolbar)
        pageIndicator = label("Music · 1/5 · Swipe ← / →", 12f, COLOR_ACCENT, true)
        if (compact) toolbar.addView(pageIndicator, 1, LinearLayout.LayoutParams(0, -2, 1f))
        else root.addView(pageIndicator, LinearLayout.LayoutParams(-1, -2))
        swipeHost = InfinitySwipeHost(this) { step, incoming ->
            selectPage(page.advance(step), incoming)
        }
        root.addView(swipeHost, LinearLayout.LayoutParams(-1, 0, 1f))
        val mediaPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        swipeHost.addView(mediaPage, android.widget.FrameLayout.LayoutParams(-1, -1))
        panels[InfinityPage.MUSIC] = mediaPage
        panels[InfinityPage.RADIO] = mediaPage

        // Adaptive two-row navigation: prevent the old duplicate radio shortcut and
        // preserve legible touch targets on narrow portrait displays.
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val primaryTabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sourceButton = button("DEVICE ▾") { showPlaylistDialog() }
        primaryTabs.addView(sourceButton, if (compact) LinearLayout.LayoutParams(dp(92), dp(48)) else LinearLayout.LayoutParams(0, dp(48), 1f))
        contextualTools = button("Streaming") {
            if (page == InfinityPage.RADIO) showMoreAction(MoreMenuContract.Action.RADIO) else showStreaming()
        }
        primaryTabs.addView(contextualTools, (if (compact) LinearLayout.LayoutParams(dp(96), dp(48)) else LinearLayout.LayoutParams(0, dp(48), 1f)).apply { leftMargin = dp(4) })
        tabs.addView(primaryTabs)
        mediaPage.addView(tabs)

        sourceView = label("DEVICE · 0 items", 12f, COLOR_ACCENT, true)
        mediaPage.addView(sourceView, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        filterView = EditText(this).apply {
            hint = "Search MP3 / artist / folder / station"
            setHintTextColor(0xFF8296A7L.toInt())
            setTextColor(Color.WHITE)
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = panelBackground()
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filterLibrary()
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        if (compact) {
            filterView.hint = "Search media"
            primaryTabs.addView(filterView, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(4) })
        } else mediaPage.addView(filterView, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(7) })
        libraryView = label("Music library", 12f, COLOR_MUTED)
        mediaPage.addView(libraryView, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        if (compact) libraryView.visibility = View.GONE
        trackAdapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, arrayListOf<String>()) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                view.setTextColor(Color.WHITE)
                view.textSize = 13.5f
                view.setPadding(dp(8), dp(7), dp(8), dp(7))
                view.minHeight = dp(52)
                view.maxLines = 2
                view.ellipsize = android.text.TextUtils.TruncateAt.END
                return view
            }
        }
        trackList = GridView(this).apply {
            adapter = trackAdapter
            numColumns = 1
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(4)
            verticalSpacing = dp(2)
            setBackgroundColor(Color.TRANSPARENT)
            isFastScrollEnabled = true
            isVerticalScrollBarEnabled = true
            isSmoothScrollbarEnabled = true
            setOnItemClickListener { _, _, position, _ -> playSelection(position) }
            setOnItemLongClickListener { _, _, position, _ ->
                onTrackLongPress(position)
                true
            }
        }
        trackList.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) updateLibraryColumns()
        }
        // One adapter, one scroll surface and the original queue indexes in both layouts.
        mediaPage.addView(trackList, LinearLayout.LayoutParams(-1, 0, 1f))

        fun panel(key: InfinityPage, view: View) {
            panels[key] = view
            view.visibility = View.GONE
            swipeHost.addView(view, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        panel(InfinityPage.VIDEO, makeInfinityPanel("Video", "Movies, local video and episodes", listOf(
            "Cinema / Movies" to { startActivity(Intent(this, CinemaActivity::class.java)) },
            "Local video / authorized URL" to { startActivity(Intent(this, LocalVideoActivity::class.java)) },
            "ShortTV / Drama" to { startActivity(Intent(this, StoryHubActivity::class.java)) },
            "RTM Klik / live TV" to { openOfficialLink("https://rtmklik.rtm.gov.my/") }
        )))
        panel(InfinityPage.YOUTUBE, makeInfinityPanel("YouTube", "Quick search · results from YouTube", listOf<Pair<String, () -> Unit>>(
            "YouTube Home" to { openProvider("YouTube") },
            "YouTube Music" to { openProvider("YouTube Music") },
            "Music · official screen-off" to { openOfficialMusic() },
            "Smart search" to { showYouTubeSearch() },
            "Recent searches" to { showYouTubeRecentSearch() },
            "Recently opened" to { showYouTubeRecentVideos() },
            "Saved presets" to { showYouTubeFavorites() },
            "History controls" to { showYouTubeHistorySettings() }
        ) + YouTubeShortcutCatalog.Group.entries.map { group ->
            group.title to { showYouTubeGroup(group) }
        }))
        panel(InfinityPage.LIBRARY, makeInfinityPanel("Library", "Your files, folders and stories", listOf(
            "Open audio file" to { openFilePicker() },
            "Import audio folder" to { openFolderPicker() },
            "Browse imported folders" to { switchPlaylist("FOLDERS") },
            "Novels / Stories" to { startActivity(Intent(this, StoryHubActivity::class.java)) },
            "Authorized audio downloads" to { showYtDownloadDialog() },
            "Remove folder access" to { clearFolders() },
            "Share playing track" to { shareCurrentTrack() }
        )))
        statusView = label("Connecting…", 11f, COLOR_MUTED)
        statusView.maxLines = 2
        if (compact) statusView.maxLines = 1
        rail.addView(statusView, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(if (compact) 1 else 4) })
        lyricView = label("♫ Lyrics: Settings → Audio & lyrics → Import .lrc", 12f, COLOR_ACCENT)
        lyricView.isSingleLine = true
        lyricView.ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
        lyricView.isSelected = true
        lyricView.setOnClickListener { showLyricDialog() }
        rail.addView(lyricView, LinearLayout.LayoutParams(-1, dp(if (compact) 18 else 28)))
        if (compact) lyricView.visibility = View.GONE
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(if (compact) 4 else 10), dp(if (compact) 3 else 8), dp(if (compact) 4 else 10), dp(if (compact) 3 else 6))
            background = panelBackground()
        }
        rail.addView(dock)
        // Persistent bottom destinations. Keep the existing music player and mini-player intact.
        val bottomNavigation = LinearLayout(this).apply {
            orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            contentDescription = "Pulse Player navigation"
        }
        InfinityPage.entries.chunked(if (compact) 2 else 5).forEach { keys ->
            val row = if (compact) LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; bottomNavigation.addView(this) } else bottomNavigation
            keys.forEach { key ->
            val tab = button(key.title) { selectPage(key) }.apply {
                isFocusable = true
                textSize = 12f
            }
            pageTabs[key] = tab
            row.addView(tab, LinearLayout.LayoutParams(0, dp(if (compact) 48 else if (isTelevisionUi()) 60 else 50), 1f).apply {
                marginStart = dp(2); marginEnd = dp(2)
            })
            }
        }
        if (compact) rail.addView(ScrollView(this).apply { isFillViewport = false; addView(bottomNavigation) }, LinearLayout.LayoutParams(-1, 0, 1f))
        else root.addView(bottomNavigation)
        val titleInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleView = label("Choose a track", 15f, Color.WHITE, true).apply {
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        artistView = label("Swipe ←/→ track · drag timeline to seek", 11f, COLOR_MUTED).apply {
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        titleInfo.addView(titleView)
        titleInfo.addView(artistView)
        titleInfo.contentDescription = "Mini player: swipe left for next track, swipe right for previous"
        val gesture = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent): Boolean = true
            override fun onSingleTapUp(event: MotionEvent): Boolean {
                showPlaybackMenu()
                return true
            }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null) return false
                val action = MiniPlayerGestures.classify(
                    deltaX = e2.x - e1.x,
                    deltaY = e2.y - e1.y,
                    velocityX = velocityX,
                    minDistancePx = dp(55).toFloat()
                )
                val c = controller ?: return false
                when (action) {
                    MiniPlayerGestures.Action.NEXT_TRACK -> {
                        if (c.hasNextMediaItem()) { c.seekToNextMediaItem(); c.play() }
                        else status("Last song in queue")
                    }
                    MiniPlayerGestures.Action.PREVIOUS_TRACK -> {
                        if (c.hasPreviousMediaItem()) { c.seekToPreviousMediaItem(); c.play() }
                        else status("First song in queue")
                    }
                    MiniPlayerGestures.Action.IGNORE -> return false
                }
                return true
            }
        })
        titleInfo.setOnTouchListener { _, event -> gesture.onTouchEvent(event) }
        titleInfo.isClickable = true

        val mini = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        mini.addView(titleInfo, LinearLayout.LayoutParams(0, -2, 1f))
        mini.addView(button("◀◀") { controller?.let { c ->
            if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem()
        } }, LinearLayout.LayoutParams(dp(48), dp(44)))
        playButton = button("▶") {
            controller?.let { c ->
                when (TransportPolicy.action(c.currentMediaItem != null, c.playWhenReady,
                    c.playbackState == Player.STATE_IDLE, c.playbackState == Player.STATE_ENDED)) {
                    TransportPolicy.Action.NONE -> Unit
                    TransportPolicy.Action.PAUSE -> c.pause()
                    TransportPolicy.Action.PREPARE -> { c.prepare(); c.play() }
                    TransportPolicy.Action.REPLAY -> { c.seekToDefaultPosition(); c.play() }
                    TransportPolicy.Action.PLAY -> c.play()
                }
            }
        }.apply { contentDescription = "Play"; isEnabled = false }
        mini.addView(playButton, LinearLayout.LayoutParams(dp(48), dp(44)))
        mini.addView(button("▶▶") { controller?.let { c ->
            if (c.hasNextMediaItem()) c.seekToNextMediaItem()
        } }, LinearLayout.LayoutParams(dp(48), dp(44)))
        if (compact) {
            mini.removeView(titleInfo)
            dock.addView(titleInfo, LinearLayout.LayoutParams(-1, -2))
            mini.gravity = android.view.Gravity.CENTER
        }
        dock.addView(mini)

        seekBar = SeekBar(this).apply {
            isEnabled = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar) { seeking = true }
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) progressView.text = "${formatTime(progress.toLong())} / ${formatTime(controller?.duration ?: C.TIME_UNSET)}"
                }
                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    controller?.seekTo(seekBar.progress.toLong())
                    seeking = false
                }
            })
        }
        dock.addView(seekBar, LinearLayout.LayoutParams(-1, dp(30)))
        progressView = label("00:00 / --:--", 11f, COLOR_MUTED).apply {
            gravity = android.view.Gravity.END
        }
        dock.addView(progressView)
        selectPage(page)
    }

    private fun seekRelative(delta: Long) {
        controller?.let {
            val desired = (it.currentPosition + delta).coerceAtLeast(0L)
            val duration = it.duration
            it.seekTo(if (duration > 0 && duration != C.TIME_UNSET) desired.coerceAtMost(duration) else desired)
        }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(), 1f)
    }

    private fun panelBackground() = GradientDrawable().apply {
        setColor(COLOR_PANEL)
        cornerRadius = dp(14).toFloat()
        setStroke(dp(1), 0xFF2B3947L.toInt())
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        setAllCaps(false)
        textSize = 13f
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(0xFF2A3849L.toInt())
            cornerRadius = dp(9).toFloat()
        }
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(2), 0, dp(2), 0)
        setOnClickListener { onClick() }
    }

    private fun buttonRow(vararg buttons: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        buttons.forEachIndexed { index, button ->
            addView(button, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                if (index != 0) leftMargin = dp(4)
                topMargin = dp(6)
            })
        }
    }

    private fun showCinemaCategories() {
        val categories = PulseCatalogNavigation.visibleCategories()
            .filterNot { it.sourceCode.equals("Nollywood", ignoreCase = true) }
        val labels = categories.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Pulse Cinema · Categories")
            .setItems(labels) { _, index ->
                val chosen = categories[index]
                if (chosen.sourceCode == "ShortTV_Discover" || chosen.sourceCode == "Novel") {
                    startActivity(Intent(this, StoryHubActivity::class.java))
                } else {
                    AlertDialog.Builder(this)
                        .setTitle(chosen.label)
                        .setMessage("Online catalog is not connected to an authorized provider yet. Your existing music and local stories remain available.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun isTelevisionUi(): Boolean =
        (getSystemService(UI_MODE_SERVICE) as android.app.UiModeManager)
            .currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
