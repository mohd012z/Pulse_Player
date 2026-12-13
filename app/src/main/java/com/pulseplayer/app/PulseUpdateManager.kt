package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.widget.Toast
import org.json.JSONArray
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.util.concurrent.atomic.AtomicBoolean

/** Public preview release discovery only. No installer privileges, credentials or silent downloads. */
internal object PulseUpdateManager {
    private val checking = AtomicBoolean(false)
    private fun prefs(activity: Activity) = activity.getSharedPreferences("pulse_updates", Context.MODE_PRIVATE)
    @Suppress("DEPRECATION")
    private fun installed(activity: Activity): Long {
        val info = activity.packageManager.getPackageInfo(activity.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }
    fun settings(activity: Activity) {
        val enabled = prefs(activity).getBoolean("automatic", true)
        AlertDialog.Builder(activity).setTitle("App updates · Preview channel")
            .setItems(arrayOf("Check now", "Automatic check: " + if (enabled) "ON" else "OFF", "Open GitHub Releases")) { _, index ->
                when (index) {
                    0 -> check(activity, true)
                    1 -> {
                        prefs(activity).edit().putBoolean("automatic", !enabled).apply()
                        settings(activity)
                    }
                    2 -> EntertainmentRouter.external(activity, "https://github.com/" + PulseUpdatePolicy.REPO + "/releases")
                }
            }.setNegativeButton("Close", null).show()
    }
    fun autoCheck(activity: Activity) {
        val prefs = prefs(activity)
        if (prefs.getBoolean("automatic", true) &&
            PulseUpdatePolicy.due(System.currentTimeMillis(), prefs.getLong("last_attempt", 0L))) check(activity, false)
    }
    private fun check(activity: Activity, manual: Boolean) {
        if (!checking.compareAndSet(false, true)) {
            if (manual) Toast.makeText(activity, "Update check already running", Toast.LENGTH_SHORT).show()
            return
        }
        prefs(activity).edit().putLong("last_attempt", System.currentTimeMillis()).apply()
        val installed = installed(activity)
        kotlin.concurrent.thread(name = "pulse-release-check") {
            val result = runCatching { findRelease(installed) }
            checking.set(false)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                result.onSuccess { tag ->
                    if (tag == null) {
                        if (manual) Toast.makeText(activity, "No newer preview release", Toast.LENGTH_SHORT).show()
                    } else if (manual || activity.hasWindowFocus()) {
                        AlertDialog.Builder(activity).setTitle("Pulse Player update available")
                            .setMessage("Preview build " + PulseUpdatePolicy.version(tag) + " is available. Open the signed APK release page. Android verifies update compatibility and asks for installation approval.")
                            .setPositiveButton("View release") { _, _ -> PulseUpdatePolicy.page(tag)?.let { EntertainmentRouter.external(activity, it) } }
                            .setNegativeButton("Later", null).show()
                    }
                }.onFailure { if (manual) Toast.makeText(activity, "Update check unavailable. Try again later.", Toast.LENGTH_LONG).show() }
            }
        }
    }
    private fun findRelease(installed: Long): String? {
        val connection = URL("https://api.github.com/repos/" + PulseUpdatePolicy.REPO + "/releases?per_page=30")
            .openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "PulsePlayer-Update")
            if (connection.responseCode != 200) error("Release API unavailable")
            val output = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(output.size() + n <= 2 * 1024 * 1024)
                    output.write(buffer, 0, n)
                }
            }
            val releases = JSONArray(output.toString("UTF-8"))
            val tags = mutableListOf<String>()
            for (i in 0 until releases.length()) {
                val r = releases.optJSONObject(i) ?: continue
                if (r.optBoolean("draft", true) || !r.optBoolean("prerelease", false)) continue
                val tag = r.optString("tag_name")
                if (PulseUpdatePolicy.version(tag) == null) continue
                val assets = r.optJSONArray("assets") ?: continue
                if ((0 until assets.length()).any { j ->
                    val asset = assets.optJSONObject(j)
                    asset?.optString("name") == PulseUpdatePolicy.ASSET && asset.optLong("size") > 0
                }) tags.add(tag)
            }
            return PulseUpdatePolicy.newer(tags, installed)
        } finally { connection.disconnect() }
    }
}
