package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

internal object PublicCatalogDialog {
    fun choose(activity: Activity, sources: List<PublicCatalogPolicy.Source>, initialQuery: String = "") {
        AlertDialog.Builder(activity).setTitle("Search public metadata")
            .setItems(sources.map { it.title }.toTypedArray()) { _, index -> show(activity, sources[index], initialQuery) }
            .setNegativeButton("Close", null).show()
    }
    private fun show(activity: Activity, source: PublicCatalogPolicy.Source, initialQuery: String) {
        val input = EditText(activity).apply { hint = "Title or artist"; setSingleLine(true); setText(initialQuery.take(100)) }
        val info = TextView(activity).apply {
            text = "Search sends your query to " + if (source == PublicCatalogPolicy.Source.SERIES)
                "TVmaze (CC BY-SA). Metadata only." else "Apple iTunes (Malaysia). Metadata only."
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, 0); addView(info); addView(input)
        }
        val executor = Executors.newSingleThreadExecutor()
        val dialog = AlertDialog.Builder(activity).setTitle(source.title).setView(body)
            .setPositiveButton("Search", null).setNegativeButton("Close", null).create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                val query = PublicCatalogPolicy.query(input.text.toString())
                if (query == null) { input.error = "Enter 2–100 characters"; return@setOnClickListener }
                button.isEnabled = false
                info.text = "Searching…"
                executor.execute {
                    val result = runCatching { PublicCatalogClient.search(source, query) }
                    activity.runOnUiThread {
                        if (!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        button.isEnabled = true
                        result.onSuccess { items ->
                            if (items.isEmpty()) { info.text = "No matching records."; return@onSuccess }
                            dialog.dismiss()
                            AlertDialog.Builder(activity).setTitle("Metadata results")
                                .setItems(items.map { "${it.title}\n${it.detail} · ${it.source}" }.toTypedArray()) { _, index ->
                                    EntertainmentRouter.external(activity, items[index].link)
                                }.setNegativeButton("Close", null).show()
                        }.onFailure { info.text = "Search unavailable. Try again later." }
                    }
                }
            }
        }
        dialog.setOnDismissListener { executor.shutdownNow() }
        dialog.show()
    }
}
