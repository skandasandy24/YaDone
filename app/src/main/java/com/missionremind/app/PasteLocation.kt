package com.missionremind.app

import android.content.Context
import android.location.Location
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * Turns whatever the user pastes into a spot on the map:
 *  - a Google Maps link (long, or short maps.app.goo.gl: the redirect is followed to read the pin),
 *  - coordinates ("16.5259, 80.7792" or 16°31'33.4"N 80°46'45.2"E),
 *  - an address or shop name (looked up with the phone's geocoder).
 */
object PasteLocation {
    sealed class Result {
        data class Found(val place: Geo.Place) : Result()
        data class Choices(val places: List<Geo.Place>) : Result()
        data class Nothing(val why: String) : Result()
    }

    private val main by lazy { Handler(Looper.getMainLooper()) }

    fun resolve(c: Context, raw: String, near: Location?, onResult: (Result) -> Unit) {
        val text = raw.trim()
        val done: (Result) -> Unit = { r -> main.post { onResult(r) } }
        if (text.isBlank()) { done(Result.Nothing("Paste a link, coordinates or an address first.")); return }

        coords(text)?.let { (la, lo) -> named(c, la, lo, null, done); return }

        val url = Regex("""https?://\S+""").find(text)?.value
        if (url != null) {
            // text shared from Google Maps is often "Name\nAddress\nlink": keep the first line as a name hint
            val hint = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() && !it.startsWith("http") }
            Thread {
                val full = runCatching { follow(url) }.getOrDefault(url)
                val d = decode(decode(full))
                val name = Regex("""/place/([^/@?]+)""").find(d)?.groupValues?.get(1)?.replace('+', ' ')?.trim() ?: hint
                val pin = Regex("""!3d(-?\d+\.\d+)!4d(-?\d+\.\d+)""").find(d)
                    ?: Regex("""[?&](?:q|query|ll|destination|daddr|center)=(-?\d+\.\d+)\s*,\s*(-?\d+\.\d+)""").find(d)
                    ?: Regex("""@(-?\d+\.\d+),(-?\d+\.\d+)""").find(d)
                if (pin != null) {
                    named(c, pin.groupValues[1].toDouble(), pin.groupValues[2].toDouble(), name, done)
                } else {
                    val q = Regex("""[?&](?:q|query)=([^&]+)""").find(d)?.groupValues?.get(1)?.replace('+', ' ') ?: name
                    if (q.isNullOrBlank()) done(Result.Nothing("Couldn't read a location from that link."))
                    else lookUp(c, q, near, done)
                }
            }.start()
            return
        }
        lookUp(c, text, near, done)
    }

    /** "16.5259, 80.7792", "16.5259 80.7792" or 16°31'33.4"N 80°46'45.2"E */
    fun coords(t: String): Pair<Double, Double>? {
        Regex("""^\(?\s*(-?\d{1,2}(?:\.\d+)?)\s*[,\s]\s*(-?\d{1,3}(?:\.\d+)?)\s*\)?$""").find(t)?.let {
            val la = it.groupValues[1].toDouble(); val lo = it.groupValues[2].toDouble()
            if (la in -90.0..90.0 && lo in -180.0..180.0) return la to lo
        }
        Regex("""(\d{1,2})°\s*(\d{1,2})['′]\s*([\d.]+)["″]?\s*([NS])[\s,]+(\d{1,3})°\s*(\d{1,2})['′]\s*([\d.]+)["″]?\s*([EW])""",
            RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val g = m.groupValues
            var la = g[1].toDouble() + g[2].toDouble() / 60 + g[3].toDouble() / 3600
            var lo = g[5].toDouble() + g[6].toDouble() / 60 + g[7].toDouble() / 3600
            if (g[4].equals("S", true)) la = -la
            if (g[8].equals("W", true)) lo = -lo
            return la to lo
        }
        return null
    }

    private fun named(c: Context, la: Double, lo: Double, name: String?, done: (Result) -> Unit) {
        if (!name.isNullOrBlank()) { done(Result.Found(Geo.Place(name, "", la, lo))); return }
        Geo.nameOf(c, la, lo) { n -> done(Result.Found(Geo.Place(n, "", la, lo))) }
    }

    private fun lookUp(c: Context, q: String, near: Location?, done: (Result) -> Unit) {
        Geo.search(c, q, near) { list ->
            done(when (list.size) {
                0 -> Result.Nothing("No place found for \"$q\". Try a Google Maps link or coordinates.")
                1 -> Result.Found(list[0])
                else -> Result.Choices(list.take(5))
            })
        }
    }

    /** Follows redirects by hand (short links bounce through a few hosts) and returns the last URL. */
    private fun follow(start: String): String {
        var u = start
        repeat(6) {
            val con = (URL(u).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 6000; readTimeout = 6000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
            }
            try {
                val code = con.responseCode
                val loc = con.getHeaderField("Location")
                if (code in 300..399 && loc != null) u = URL(URL(u), loc).toString() else return u
            } finally { con.disconnect() }
        }
        return u
    }

    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}
