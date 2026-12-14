package com.yadone.app

import android.content.Context

/** When each task's "ask me later" check-in is due (task id -> time in ms), so the map card can show it. */
object AskLater {
    private fun prefs(c: Context) = c.getSharedPreferences("yadone_ask", Context.MODE_PRIVATE)

    fun set(c: Context, id: Long, at: Long) = prefs(c).edit().putLong(id.toString(), at).apply()
    fun clear(c: Context, id: Long) = prefs(c).edit().remove(id.toString()).apply()

    /** The pending check-in time, or null when none is waiting. */
    fun get(c: Context, id: Long): Long? =
        prefs(c).getLong(id.toString(), 0L).takeIf { it > System.currentTimeMillis() }

    fun label(at: Long): String =
        java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(at))
}
