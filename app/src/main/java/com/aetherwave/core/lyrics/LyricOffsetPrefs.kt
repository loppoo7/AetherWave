package com.aetherwave.core.lyrics

import android.content.Context

/** The lyric timing adjustment for each song, in milliseconds. Saved per song, limited to ±5 seconds. */
object LyricOffsetPrefs {
    private const val NAME = "aetherwave_lyrics"
    private const val LIMIT_MS = 5_000L

    fun get(context: Context, trackId: String?): Long {
        if (trackId == null) return 0L
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getLong("offset_$trackId", 0L)
    }

    fun set(context: Context, trackId: String?, offsetMs: Long) {
        if (trackId == null) return
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putLong("offset_$trackId", offsetMs.coerceIn(-LIMIT_MS, LIMIT_MS))
            .apply()
    }
}
