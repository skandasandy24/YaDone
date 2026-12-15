package com.yadone.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil

/** Leave on time: how long the trip takes from where you are, kept fresh until it's time to go. */
object Leave {
    /** Minutes from one point to another. Blocking network call: run off the main thread. */
    fun minutes(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double, by: Travel): Int {
        val p = Route.fetch(fromLat, fromLng, toLat, toLng)
        // no road route: guess the road is 1.4 times the straight line
        val m = p.meters ?: (Geo.distanceM(fromLat, fromLng, toLat, toLng) * 1.4)
        val drive = p.seconds ?: (m / 8.3) // about 30 km/h
        val sec = when (by) {
            Travel.WALK -> m / 1.3
            Travel.BIKE -> drive * 1.4
            Travel.CAR -> drive * 1.7
        }
        return ceil(sec / 60).toInt().coerceAtLeast(1)
    }

    /**
     * Works out the trip again from where the phone is now and moves the alarm. Without a location the last
     * estimate stays. [onEnd] always runs, at the latest after 25 seconds.
     */
    fun refresh(c: Context, id: Long, onEnd: () -> Unit = {}) {
        val app = c.applicationContext
        val ended = AtomicBoolean(false)
        fun end() { if (ended.compareAndSet(false, true)) onEnd() }
        Handler(Looper.getMainLooper()).postDelayed({ end() }, 25_000)
        fun replan(min: Int?) {
            val r = ReminderStore.get(app, id)
            if (r != null && r.isLeave && r.enabled && r.status == Status.PENDING) {
                val n = if (min != null && min != r.travelMin) r.copy(travelMin = min).also { ReminderStore.save(app, it) } else r
                Scheduler.schedule(app, n, keepWaiting = true)
            }
            end()
        }
        if (!Geo.hasFine(app)) { replan(null); return }
        Geo.current(app) { l ->
            val r = ReminderStore.get(app, id)
            if (l == null || r == null || !r.isLeave || !r.hasPlace) { replan(null); return@current }
            val arrival = r.nextAt()
            // already there, and it's nearly time: nothing to leave for
            if (arrival != null && arrival != r.leftFor && !r.isDone && arrival - System.currentTimeMillis() < 30 * 60_000L &&
                Geo.distanceM(l.latitude, l.longitude, r.lat!!, r.lng!!) <= r.radiusM) {
                Missions.complete(app, id); RingService.arrived(app, r); end(); return@current
            }
            Thread { replan(runCatching { minutes(l.latitude, l.longitude, r.lat!!, r.lng!!, r.travel) }.getOrNull()) }.start()
        }
    }
}
