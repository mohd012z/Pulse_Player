package com.pulseplayer.app

import android.graphics.drawable.GradientDrawable

/** Built-in offline page backgrounds: no large image decode or network work. */
internal object PulseWallpaper {
    fun background(page: InfinityPage): GradientDrawable {
        val tint = when (page) {
            InfinityPage.MUSIC -> 0xFF174859.toInt()
            InfinityPage.RADIO -> 0xFF1C5146.toInt()
            InfinityPage.VIDEO -> 0xFF343B70.toInt()
            InfinityPage.YOUTUBE -> 0xFF542D46.toInt()
            InfinityPage.LIBRARY -> 0xFF344A5D.toInt()
        }
        return GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(tint, 0xFF111827.toInt(), 0xFF10141F.toInt()))
    }
}
