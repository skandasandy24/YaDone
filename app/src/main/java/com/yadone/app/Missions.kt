package com.yadone.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Task outcomes: what DONE / SKIP do to a task, plus the counters shown top right. */
object Missions {
    fun complete(c: Context, id: Long) {
        val r = ReminderStore.get(c, id) ?: return
        if (id == ReminderStore.TEST_ID) return
        val now = System.currentTimeMillis()
        val n = if (r.repeat == Repeat.NONE) r.copy(status = Status.DONE, doneAt = now, enabled = false)
        else r.copy(doneAt = now)
        ReminderStore.save(c, n)
        if (r.repeat == Repeat.NONE) Scheduler.cancel(c, id)
        Geo.sync(c)
    }

    fun fail(c: Context, id: Long) {
        val r = ReminderStore.get(c, id) ?: return
        if (id == ReminderStore.TEST_ID) return
        if (r.repeat == Repeat.NONE) {
            ReminderStore.save(c, r.copy(status = Status.FAILED, enabled = false))
            Scheduler.cancel(c, id)
        }
        Geo.sync(c)
    }

    /** Put a finished or failed task back on the list. */
    fun reopen(c: Context, r: Reminder) {
        val n = r.copy(status = Status.PENDING, doneAt = 0L, enabled = true)
        ReminderStore.save(c, n)
        Scheduler.schedule(c, n)
        Geo.sync(c)
    }

    data class Counts(val done: Int, val left: Int, val overdue: Int)

    fun counts(list: List<Reminder>, now: Long = System.currentTimeMillis()) = Counts(
        done = list.count { it.isDone },
        left = list.count { !it.isDone && !it.isFailed },
        overdue = list.count { !it.isDone && it.isOverdue(now) },
    )
}

/** "Remind me when I get there": Android geofences around each place task. */
object Geo {
    private const val TAG = "Geo"

    fun hasFine(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasBackground(c: Context) =
        c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 77, Intent(c, GeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
    )

    /** Re-register a geofence for every pending task that rings on arrival. */
    @SuppressLint("MissingPermission")
    fun sync(c: Context) {
        val client = LocationServices.getGeofencingClient(c)
        client.removeGeofences(pending(c))
        if (!hasFine(c) || !hasBackground(c)) return
        val fences = ReminderStore.all(c)
            .filter { it.usesPlace && !it.isDone && !it.isFailed && it.status == Status.PENDING }
            .take(90) // Android allows 100 per app
            .map {
                Geofence.Builder()
                    .setRequestId(it.id.toString())
                    .setCircularRegion(it.lat!!, it.lng!!, it.radiusM.toFloat().coerceAtLeast(50f))
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                    .setNotificationResponsiveness(30_000)
                    .build()
            }
        if (fences.isEmpty()) return
        val req = GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build()
        client.addGeofences(req, pending(c))
            .addOnSuccessListener { Log.i(TAG, "registered ${fences.size} geofences") }
            .addOnFailureListener { Log.w(TAG, "geofences failed", it) }
    }

    /** Where the phone is now (last fix if fresh, else one new fix). */
    @SuppressLint("MissingPermission")
    fun current(c: Context, onFix: (Location?) -> Unit) {
        if (!hasFine(c)) { onFix(null); return }
        val f = LocationServices.getFusedLocationProviderClient(c)
        f.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc -> if (loc != null) onFix(loc) else f.lastLocation.addOnSuccessListener(onFix) }
            .addOnFailureListener { onFix(null) }
    }

    fun distanceM(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(aLat, aLng, bLat, bLng, out)
        return out[0]
    }

    /** Radius choices for "counts as there", 50 m to 5 km. */
    val RADII = listOf(50, 75, 100, 150, 200, 300, 400, 500, 750, 1000, 1500, 2000, 3000, 4000, 5000)
    fun radiusLabel(m: Int): String = if (m < 1000) "$m m" else if (m % 1000 == 0) "${m / 1000} km" else "%.1f km".format(m / 1000f)

    fun distanceLabel(m: Float): String = if (m < 1000) "${m.toInt()} m" else "%.2f km".format(m / 1000f)

    data class Place(val name: String, val address: String, val lat: Double, val lng: Double)

    /** Place search through the phone's own geocoder, biased to near [near]. */
    fun search(c: Context, query: String, near: Location?, onResult: (List<Place>) -> Unit) {
        val g = Geocoder(c, Locale.getDefault())
        val cb = { list: List<android.location.Address> ->
            onResult(list.map { a ->
                val name = a.featureName?.takeIf { it.isNotBlank() && !it.matches(Regex("[0-9-]+")) } ?: query
                Place(name, (0..a.maxAddressLineIndex).joinToString(", ") { a.getAddressLine(it) }, a.latitude, a.longitude)
            }.sortedBy { p -> near?.let { distanceM(it.latitude, it.longitude, p.lat, p.lng) } ?: 0f })
        }
        try {
            if (near != null) {
                val d = 0.6 // about 60 km box around the user first
                g.getFromLocationName(query, 8, near.latitude - d, near.longitude - d, near.latitude + d, near.longitude + d,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<android.location.Address>) {
                            if (addresses.isNotEmpty()) cb(addresses)
                            else g.getFromLocationName(query, 8, object : Geocoder.GeocodeListener {
                                override fun onGeocode(a: MutableList<android.location.Address>) = cb(a)
                                override fun onError(e: String?) = cb(emptyList())
                            })
                        }
                        override fun onError(e: String?) = cb(emptyList())
                    })
            } else {
                g.getFromLocationName(query, 8, object : Geocoder.GeocodeListener {
                    override fun onGeocode(a: MutableList<android.location.Address>) = cb(a)
                    override fun onError(e: String?) = cb(emptyList())
                })
            }
        } catch (e: Exception) { cb(emptyList()) }
    }

    /** A readable name for a point picked on the map. */
    fun nameOf(c: Context, lat: Double, lng: Double, onName: (String) -> Unit) {
        try {
            Geocoder(c, Locale.getDefault()).getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                override fun onGeocode(a: MutableList<android.location.Address>) {
                    val x = a.firstOrNull()
                    onName(listOfNotNull(x?.featureName?.takeIf { !it.matches(Regex("[0-9-+A-Z]{4,}")) }, x?.subLocality ?: x?.locality)
                        .distinct().joinToString(", ").ifBlank { "Dropped pin" })
                }
                override fun onError(e: String?) = onName("Dropped pin")
            })
        } catch (e: Exception) { onName("Dropped pin") }
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val ev = GeofencingEvent.fromIntent(i) ?: return
        if (ev.hasError() || ev.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val id = ev.triggeringGeofences?.firstOrNull()?.requestId?.toLongOrNull() ?: return
        val r = ReminderStore.get(c, id) ?: return
        if (r.isDone || r.isFailed || r.trigger == Trigger.TIME) return
        // Arriving completes the task (When I get there / Time or arrival).
        Missions.complete(c, id)
        RingService.arrived(c, r)
    }
}

/** Places saved for quick picking: Home, Office, Gym... */
object SavedPlaces {
    /** A place of your own on the map (Office, Barber...), drawn as an icon with its name. */
    data class P(val name: String, val lat: Double, val lng: Double,
                 val icon: String = CatIcons.pick(name), val color: Long = 0xFF4DA3FF) {
        fun iconVec() = CatIcons.byKey[icon] ?: CatIcons.byKey.getValue("map")
    }

    val flow = MutableStateFlow<List<P>>(emptyList())
    private var loaded = false
    private fun file(c: Context) = File(c.filesDir, "places.json")

    @Synchronized
    fun all(c: Context): List<P> {
        if (!loaded) {
            flow.value = runCatching {
                val a = JSONArray(file(c).readText())
                (0 until a.length()).map { a.getJSONObject(it).let { o ->
                    val n = o.getString("n")
                    P(n, o.getDouble("la"), o.getDouble("lo"), o.optString("i").ifBlank { CatIcons.pick(n) }, o.optLong("c", 0xFF4DA3FF))
                } }
            }.getOrDefault(emptyList())
            loaded = true
        }
        return flow.value
    }

    @Synchronized
    fun add(c: Context, p: P) = write(c, all(c).filter { it.name != p.name } + p)

    /** Replace [old] (or add when null), keeping its spot in the list. */
    @Synchronized
    fun update(c: Context, old: P?, p: P) {
        val cur = all(c).filter { it.name != p.name || it.name == old?.name }
        val i = cur.indexOfFirst { it.name == old?.name }
        write(c, if (i >= 0) cur.toMutableList().also { it[i] = p } else cur + p)
    }

    @Synchronized
    fun remove(c: Context, name: String) = write(c, all(c).filter { it.name != name })

    private fun write(c: Context, list: List<P>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("n", it.name).put("la", it.lat).put("lo", it.lng).put("i", it.icon).put("c", it.color)) }
        file(c).writeText(a.toString())
        flow.value = list
    }
}
