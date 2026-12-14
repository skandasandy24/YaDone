package com.missionremind.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

/** The alert tones a task can ring with: the user's own ringtone set, in res/raw/tone_*.ogg. */
object AlertSounds {
    data class Tone(val key: String, val name: String, val res: Int)

    val ALL = listOf(
        Tone("chimes", "Wind Chimes", R.raw.tone_chimes),
        Tone("dreamy", "Dreamy", R.raw.tone_dreamy),
        Tone("beeps", "Beeps", R.raw.tone_beeps),
        Tone("retro", "Retro", R.raw.tone_retro),
        Tone("beam", "Beam Me Up", R.raw.tone_beam),
        Tone("bugging", "Bugging", R.raw.tone_bugging),
        Tone("echo", "Echo", R.raw.tone_echo),
        Tone("samba", "Samba Nights", R.raw.tone_samba),
        Tone("raindrops", "Digital Raindrops", R.raw.tone_raindrops),
        Tone("eerie", "Eerie", R.raw.tone_eerie),
    )
    const val DEFAULT = "chimes"

    /** Unknown keys (tones from older versions) fall back to the default. */
    fun get(key: String?): Tone = ALL.find { it.key == key } ?: ALL.first()
    fun uri(c: Context, key: String?): Uri = Uri.parse("android.resource://${c.packageName}/${get(key).res}")

    private var preview: MediaPlayer? = null

    /** The tone playing in the picker right now, or null. */
    val playing = MutableStateFlow<String?>(null)

    /** Plays a tone in the picker (twice through, so you hear how it repeats); another tone or stop ends it. */
    fun preview(c: Context, key: String) {
        stopPreview()
        preview = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(c, uri(c, key))
                var passes = 1
                setOnCompletionListener { mp -> if (passes-- > 0) mp.start() else stopPreview() }
                prepare(); start()
            }
        }.getOrNull()
        playing.value = if (preview != null) key else null
    }

    fun toggle(c: Context, key: String) = if (playing.value == key) stopPreview() else preview(c, key)

    fun stopPreview() {
        runCatching { preview?.stop() }
        preview?.release()
        preview = null
        playing.value = null
    }
}
