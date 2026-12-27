package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.widget.FrameLayout
import android.widget.Toast
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** First-party navigation shell. Providers may require an external browser for sign-in/playback. */
class ProviderBrowserActivity : Activity() {
    companion object {
        const val EXTRA_PROVIDER = "provider"
        const val EXTRA_SEARCH = "youtube_search"
        const val EXTRA_VIDEO_ID = "youtube_video_id"
        const val EXTRA_CHANNEL = "public_youtube_channel"
        private val providers = mapOf(
            "WikiFlix" to "https://wikiflix.toolforge.org/",
            "Spotify" to "https://open.spotify.com/",
            "JOOX" to "https://www.joox.com/",
            "YouTube" to "https://www.youtube.com/",
            "YouTube Music" to "https://music.youtube.com/",
            "YouTube Shorts" to "https://www.youtube.com/shorts",
            "Short Drama" to "https://www.youtube.com/results?search_query=short+drama"
        )
    }

    private lateinit var browser: WebView
    private lateinit var status: TextView
    private lateinit var shell: FrameLayout
    private lateinit var page: LinearLayout
    private var fullView: View? = null
    private var fullCallback: WebChromeClient.CustomViewCallback? = null
    private var savedUiFlags = 0
    private var home = ""
    private val youtubeDiscovery by lazy { YouTubeDiscoveryStore(this) }
    private var diagnosticComponent = PulseComponent.YOUTUBE
    @Volatile private var privacyFilterEnabled = true
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()

    private fun showStatus(message: String) {
        status.text = message
        status.visibility = View.VISIBLE
    }
    private fun exitFullscreen() {
        val view = fullView ?: return
        fullView = null
        shell.removeView(view)
        page.visibility = View.VISIBLE
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = savedUiFlags
        val callback = fullCallback
        fullCallback = null
        callback?.onCustomViewHidden()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val provider = intent.getStringExtra(EXTRA_PROVIDER).orEmpty()
        home = providers[provider] ?: run { finish(); return }
        diagnosticComponent = when (provider) {
            "WikiFlix" -> PulseComponent.WIKIFLIX
            "YouTube Music" -> PulseComponent.YOUTUBE_MUSIC
            "Spotify" -> PulseComponent.SPOTIFY
            "JOOX" -> PulseComponent.JOOX
            else -> PulseComponent.YOUTUBE
        }
        PulseActivityLog.record(diagnosticComponent, PulseEvent.OPENED)
        if (provider == "YouTube") {
            val channel = intent.getStringExtra(EXTRA_CHANNEL)
            if (channel != null && EntertainmentCatalog.youtubeChannels.contains(channel)) home = channel
            val query = intent.getStringExtra(EXTRA_SEARCH)?.trim()?.take(160).orEmpty()
            if (query.isNotEmpty()) {
                home = Uri.parse("https://www.youtube.com/results").buildUpon()
                    .appendQueryParameter("search_query", query).build().toString()
                if (savedInstanceState == null) youtubeDiscovery.recordSearch(query)
            } else {
                val id = intent.getStringExtra(EXTRA_VIDEO_ID).orEmpty()
                if (YouTubeDiscoveryPolicy.validVideoId(id)) {
                    home = Uri.parse("https://www.youtube.com/watch").buildUpon()
                        .appendQueryParameter("v", id).build().toString()
                }
            }
        }
        window.statusBarColor = Color.rgb(16, 20, 31)
        window.navigationBarColor = Color.rgb(16, 20, 31)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(16, 20, 31))
            setPadding(0, 0, 0, 0)
        }
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
            insets
        }
        page = root
        shell = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        shell.addView(root, FrameLayout.LayoutParams(-1, -1))
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun compactButton(label: String, description: String, click: () -> Unit) = Button(this).apply {
            text = label
            contentDescription = description
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 17f
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(0, 0, 0, 0)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF263746.toInt()); cornerRadius = dp(8).toFloat()
            }
            setOnClickListener { click() }
        }
        header.addView(compactButton("‹", "Back") { onBackPressed() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(TextView(this).apply {
            text = provider
            setTextColor(0xFF75E2C0.toInt())
            textSize = 14f
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(compactButton("⋮", "Browser tools") { showTools(provider) }, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(header)
        status = TextView(this).apply {
            setTextColor(Color.LTGRAY)
            textSize = 12f
            setPadding(dp(8), dp(4), dp(8), dp(4))
            visibility = View.GONE
        }
        root.addView(status)
        browser = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    if (fullView != null) { callback.onCustomViewHidden(); return }
                    savedUiFlags = window.decorView.systemUiVisibility
                    fullView = view
                    fullCallback = callback
                    page.visibility = View.GONE
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    shell.addView(view, FrameLayout.LayoutParams(-1, -1))
                    window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                }
                override fun onHideCustomView() { exitFullscreen() }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    PulseActivityLog.record(diagnosticComponent, PulseEvent.PAGE_LOADING)
                }
                override fun onPageFinished(view: WebView, url: String?) {
                    PulseActivityLog.record(diagnosticComponent, PulseEvent.PAGE_FINISHED)
                    if (isYouTubeProvider(provider) && view.url == url) {
                        youtubeDiscovery.observePage(url, view.title.orEmpty())
                    }
                }
                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (isYouTubeProvider(provider) && !isReload) youtubeDiscovery.observePage(url)
                }
                override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
                    handler.cancel()
                    PulseActivityLog.record(diagnosticComponent, PulseEvent.TLS_REJECTED)
                    showStatus("Secure connection rejected by Android.")
                }
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (BrowserPolicy.blockTracker(request.url.host.orEmpty(), request.isForMainFrame, privacyFilterEnabled)) {
                        return WebResourceResponse("text/plain", "UTF-8",
                            java.io.ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    if (!BrowserPolicy.allowWebNavigation(uri.scheme, uri.host)) {
                        showStatus("Only HTTPS navigation is supported.")
                        return true
                    }
                    return false
                }
                override fun onReceivedError(view: WebView, request: WebResourceRequest,
                    error: android.webkit.WebResourceError) {
                    if (request.isForMainFrame) {
                        PulseActivityLog.record(diagnosticComponent, PulseEvent.PAGE_ERROR)
                        showStatus("Page unavailable. Open browser tools → External.")
                    }
                }
            }
        }
        root.addView(browser, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(shell)
        if (savedInstanceState == null || browser.restoreState(savedInstanceState) == null) browser.loadUrl(home)
    }

    private fun isYouTubeProvider(provider: String): Boolean =
        provider in setOf("YouTube", "YouTube Music", "YouTube Shorts", "Short Drama")

    private fun showTools(provider: String) {
        val actions = mutableListOf<Pair<String, () -> Unit>>(
            "Home" to { browser.loadUrl(home) },
            "Reload" to { status.visibility = View.GONE; browser.reload() },
            "Live activity" to { PulseLiveActivityDialog.show(this) },
            ("Privacy: " + if (privacyFilterEnabled) "ON" else "OFF") to {
                privacyFilterEnabled = !privacyFilterEnabled
                showStatus("Privacy preference changed; reload to apply.")
            },
            "External app / browser" to {
                val uri = Uri.parse(browser.url ?: home)
                if (provider == "Spotify") openSpotify(uri) else openExternal(uri)
            }
        )
        if (provider == "YouTube Music") actions.add(0, "Official app · screen-off when supported" to {
            val uri = Uri.parse(home)
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.youtube.music")) }
                .onFailure { openExternal(uri) }
        })
        if (browser.canGoForward()) actions.add(0, "Forward" to { browser.goForward() })
        AlertDialog.Builder(this).setTitle("Browser tools").setItems(actions.map { it.first }.toTypedArray()) { _, index ->
            actions[index].second()
        }.setNegativeButton("Close", null).show()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        PulseActivityLog.record(diagnosticComponent, PulseEvent.ROTATION)
        // Preserve the live Chromium instance and its HTML media state.
        if (::browser.isInitialized) browser.requestLayout()
        if (::shell.isInitialized) {
            shell.requestLayout()
            shell.requestApplyInsets()
        }
        if (fullView != null) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::browser.isInitialized) browser.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    private fun openSpotify(uri: Uri) {
        val safe = if (BrowserPolicy.allowSpotifyHandoff(uri.scheme, uri.host)) uri else Uri.parse(home)
        val app = Intent(Intent.ACTION_VIEW, safe).apply {
            setPackage("com.spotify.music")
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        runCatching { startActivity(app) }.onFailure { openExternal(safe) }
    }

    private fun openExternal(uri: Uri) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        }.onFailure { showStatus("No browser available for this link.") }
    }

    @Deprecated("Use OnBackPressedDispatcher in a future AndroidX migration")
    override fun onBackPressed() {
        if (fullView != null) exitFullscreen()
        else if (::browser.isInitialized && browser.canGoBack()) browser.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        PulseActivityLog.record(diagnosticComponent, PulseEvent.CLOSED)
        exitFullscreen()
        if (::browser.isInitialized) {
            (browser.parent as? ViewGroup)?.removeView(browser)
            browser.stopLoading()
            browser.destroy()
        }
        super.onDestroy()
    }
}

