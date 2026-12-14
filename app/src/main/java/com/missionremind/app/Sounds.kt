package com.missionremind.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool

/** Original music and stings (generated for this app, see tools/make_audio.py). */
object Sounds {
    val POP = R.raw.sfx_pop
    val PASS = R.raw.sting_pass
    val FAIL = R.raw.sting_fail
    val ALERT = R.raw.sting_alert

    private var pool: SoundPool? = null
    private val ids = HashMap<Int, Int>()
    private var music: MediaPlayer? = null

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun musicOn(c: Context) = prefs(c).getBoolean("music", true)
    fun setMusic(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("music", on).apply()
        if (on) startMusic(c) else pauseMusic()
    }

    /** Clicks, stings, music and the splash chime follow the app's own Sound button (at the media volume). */
    fun allowed(c: Context): Boolean = musicOn(c)

    private var wanted = false

    @Synchronized
    private fun pool(c: Context): SoundPool = pool ?: SoundPool.Builder().setMaxStreams(4)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build().also { p ->
            pool = p
            p.setOnLoadCompleteListener { sp, id, status -> if (status == 0 && pendingPlay == id) { sp.play(id, 1f, 1f, 1, 0, 1f); pendingPlay = -1 } }
            listOf(POP, PASS, FAIL, ALERT).forEach { res -> ids[res] = p.load(c.applicationContext, res, 1) }
        }

    @Volatile private var pendingPlay = -1

    fun sfx(c: Context, res: Int) {
        if (!allowed(c)) return
        val p = pool(c)
        val id = ids[res] ?: return
        val stream = p.play(id, 1f, 1f, 1, 0, 1f)
        if (stream == 0) pendingPlay = id // not loaded yet: play as soon as it is
        // duck the music under a sting
        if (res != POP) music?.let { m -> runCatching { m.setVolume(0.08f, 0.08f) }; handler.postDelayed({ runCatching { m.setVolume(VOL, VOL) } }, 2600) }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private const val VOL = 0.32f

    fun startMusic(c: Context) {
        wanted = true
        if (music != null) return
        music = runCatching {
            MediaPlayer.create(c.applicationContext, R.raw.music_menu)?.apply {
                isLooping = true
                setVolume(VOL, VOL)
                start()
            }
        }.getOrNull()
    }

    /** Leaving the app: stop and don't bring it back on a ringer change. */
    fun pauseMusic() { wanted = false; stopMusic() }

    fun stopMusic() {
        runCatching { music?.stop() }
        music?.release()
        music = null
    }
}
