package com.pulseplayer.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Only explicit curated public routes; external providers control access and playback. */
internal object EntertainmentRouter {
    fun open(activity: Activity, entry: EntertainmentCatalog.Entry) {
        if (entry !in EntertainmentCatalog.entries) return
        when (entry.route) {
            EntertainmentCatalog.Route.YOUTUBE_CHANNEL, EntertainmentCatalog.Route.YOUTUBE_SEARCH -> {
                val extra = if (entry.route == EntertainmentCatalog.Route.YOUTUBE_CHANNEL)
                    ProviderBrowserActivity.EXTRA_CHANNEL else ProviderBrowserActivity.EXTRA_SEARCH
                activity.startActivity(Intent(activity, ProviderBrowserActivity::class.java)
                    .putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, "YouTube").putExtra(extra, entry.target))
            }
            EntertainmentCatalog.Route.EXTERNAL -> external(activity, entry.target)
        }
    }
    fun external(activity: Activity, url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) return
        PulseActivityLog.record(PulseComponent.EXTERNAL_APP, PulseEvent.HANDOFF_REQUESTED)
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
            .onFailure {
                PulseActivityLog.record(PulseComponent.EXTERNAL_APP, PulseEvent.HANDOFF_FAILED)
                Toast.makeText(activity, "No supported app or browser", Toast.LENGTH_SHORT).show()
            }
    }
}
