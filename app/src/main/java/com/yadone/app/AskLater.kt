package com.yadone.app

import android.content.Context

/** "Time needed": when each task's check-in is due (task id -> time in ms), and the time last picked for it. */
object AskLater {
    private fun prefs(c: Context) = c.getSharedPreferences("yadone_ask", Context.MODE_PRIVATE)

    fun set(c: Context, id: Long, at: Long) = prefs(c).edit().putLong(id.toString(), at).apply()
    fun clear(c: Context, id: Long) = prefs(c).edit().remove(id.toString()).apply()

    /** The pending check-in time, or null when none is waiting. */
    fun get(c: Context, id: Long): Long? =
        prefs(c).getLong(id.toString(), 0L).takeIf { it > System.currentTimeMillis() }

    /** The time last picked for this task as (unit index, amount); 15 minutes the first time. */
    fun lastPick(c: Context, id: Long): Pair<Int, Int> =
        prefs(c).getString("d_$id", null)?.split(":")?.let { (u, a) -> u.toInt() to a.toInt() } ?: (1 to 15)

    fun savePick(c: Context, id: Long, unit: Int, amount: Int) = prefs(c).edit().putString("d_$id", "$unit:$amount").apply()

    fun label(at: Long): String =
        java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(at))
}
