package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent

internal object StreamingDirectoryDialog {
    fun show(activity: Activity, categories: List<StreamingDirectory.Category>) {
        if (categories.isEmpty()) return
        if (categories.size == 1) { showCategory(activity, categories.single()); return }
        if (categories == StreamingDirectory.videoCategories) {
            AlertDialog.Builder(activity).setTitle("Streaming services")
                .setItems(categories.map { it.title }.toTypedArray()) { _, index -> showCategory(activity, categories[index]) }
                .setNegativeButton("Close", null).show()
            return
        }
        AlertDialog.Builder(activity).setTitle("Streaming services")
            .setItems((listOf("Search songs / albums") + categories.map { it.title }).toTypedArray()) { _, index ->
                if (index == 0) PublicCatalogDialog.choose(activity,
                    listOf(PublicCatalogPolicy.Source.SONGS, PublicCatalogPolicy.Source.ALBUMS))
                else showCategory(activity, categories[index - 1])
            }.setNegativeButton("Close", null).show()
    }
    fun showCategory(activity: Activity, category: StreamingDirectory.Category) {
        val entries = StreamingDirectory.forCategory(category)
        AlertDialog.Builder(activity).setTitle(category.title + " · provider access varies")
            .setItems(entries.map { it.name }.toTypedArray()) { _, index ->
                val entry = entries[index]
                val provider = entry.browserProvider
                if (provider != null) {
                    activity.startActivity(Intent(activity, ProviderBrowserActivity::class.java)
                        .putExtra(ProviderBrowserActivity.EXTRA_PROVIDER, provider))
                } else EntertainmentRouter.external(activity, entry.url)
            }.setNegativeButton("Close", null).show()
    }
}
