package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** User-visible local diagnostic feed. Refresh only while the dialog is open. */
internal object PulseLiveActivityDialog {
    fun show(activity: Activity) {
        val store = PulseActivityLog.store
        val dp = activity.resources.displayMetrics.density
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), 0)
        }
        val summary = TextView(activity).apply { textSize = 13f }
        val feed = TextView(activity).apply { textSize = 13f; setTextIsSelectable(false) }
        root.addView(summary)
        root.addView(ScrollView(activity).apply { addView(feed) },
            LinearLayout.LayoutParams(-1, (240 * dp).toInt()))
        val handler = Handler(Looper.getMainLooper())
        val dialog = AlertDialog.Builder(activity).setTitle("Live activity · Pulse only")
            .setView(root).setPositiveButton("Close", null)
            .setNegativeButton("Clear", null).setNeutralButton("Pause capture", null).create()
        fun render() {
            val entries = store.snapshot()
            val title = (if (store.enabled()) "Capture ON" else "Capture PAUSED") +
                " · " + entries.size + "/100 events\nLocal RAM only. No URLs, traffic or credentials."
            if (summary.text.toString() != title) summary.text = title
            val lines = entries.asReversed().joinToString("\n") { entry ->
                val age = ((System.nanoTime() / 1_000_000L - entry.atMs) / 1000).coerceAtLeast(0)
                "${age}s · ${entry.component.name.replace('_', ' ')} · ${entry.event.name.replace('_', ' ')}"
            }.ifEmpty { "No activity recorded." }
            if (feed.text.toString() != lines) feed.text = lines
        }
        val refresh = object : Runnable {
            override fun run() {
                if (!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return
                render()
                handler.postDelayed(this, 1000L)
            }
        }
        dialog.setOnShowListener {
            val toggle = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            fun updateToggle() { toggle.text = if (store.enabled()) "Pause capture" else "Resume capture" }
            updateToggle()
            toggle.setOnClickListener { store.setEnabled(!store.enabled()); updateToggle(); render() }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { store.clear(); render() }
            handler.post(refresh)
        }
        dialog.setOnDismissListener { handler.removeCallbacks(refresh) }
        dialog.show()
    }
}
