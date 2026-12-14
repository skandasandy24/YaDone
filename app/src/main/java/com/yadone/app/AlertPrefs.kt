package com.yadone.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Alert settings from the App window. */
object AlertPrefs {
    private fun prefs(c: Context) = c.getSharedPreferences("yadone_alerts", Context.MODE_PRIVATE)

    /** Ring through silent and vibrate mode (plays on the alarm sound channel). Off: silent mode keeps alerts quiet. */
    var bypassSilent by mutableStateOf(false)
        private set

    fun load(c: Context) { bypassSilent = prefs(c).getBoolean("bypass_silent", false) }

    fun setBypassSilent(c: Context, on: Boolean) {
        bypassSilent = on
        prefs(c).edit().putBoolean("bypass_silent", on).apply()
    }
}
