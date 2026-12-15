package com.yadone.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar

/**
 * Day or night look for the whole app. Auto: day from 6 am to 4:59 pm, night from 5 pm.
 * The user can pin it to Day or Night in the App window. Reading [day] in a composable
 * recomposes it when the look changes.
 */
object DayNight {
    const val AUTO = 0
    const val DAY = 1
    const val NIGHT = 2

    private const val PREFS = "yadone_theme"
    private const val KEY = "mode"

    var mode by mutableIntStateOf(AUTO)
        private set
    private var clockDay by mutableStateOf(isDayHour())

    val day: Boolean get() = when (mode) { DAY -> true; NIGHT -> false; else -> clockDay }

    fun load(c: Context) {
        mode = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AUTO)
        tick()
    }

    fun set(c: Context, m: Int) {
        mode = m
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, m).apply()
        Widgets.refresh(c)
    }

    /** Re-reads the clock; called every half minute while the app is open. */
    fun tick() { clockDay = isDayHour() }

    private fun isDayHour() = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 6..16
}
