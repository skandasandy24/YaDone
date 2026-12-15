package com.yadone.app

import android.content.Context
import android.graphics.Color as AColor
import org.json.JSONObject
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.net.HttpURLConnection
import java.net.URL

/**
 * Waypoint: a GPS-style route line from you to the active place task, drawn on the map.
 * Road routes come from public OSRM servers (OpenStreetMap data); if none can be reached,
 * a straight line is drawn and the map keeps retrying.
 */
object Route {
    private const val SRC = "waypoint-route"

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun activeId(c: Context): Long? = prefs(c).getLong("waypoint", -1L).takeIf { it != -1L }
    fun setActive(c: Context, id: Long?) = prefs(c).edit().putLong("waypoint", id ?: -1L).apply()

    /** Set by Set destination on the alert screen: the map opens on this task with the route drawn. */
    val focus = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)

    data class Path(val points: List<Pair<Double, Double>>, val meters: Double?, val road: Boolean, val seconds: Double? = null)

    /** Free OSRM servers on OpenStreetMap data, tried in order: the demo server is busy at times. */
    private val SERVERS = listOf(
        "https://router.project-osrm.org/route/v1/driving",
        "https://routing.openstreetmap.de/routed-car/route/v1/driving",
    )

    /** Blocking network call: run off the main thread. Points are (lat, lng). Straight line only if every server fails. */
    fun fetch(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Path {
        for (base in SERVERS) {
            runCatching { road(base, fromLat, fromLng, toLat, toLng) }
                .onSuccess { return it }
                .onFailure { android.util.Log.w("YaDoneRoute", "road route from $base failed", it) }
        }
        return Path(listOf(fromLat to fromLng, toLat to toLng), null, false)
    }

    private fun road(base: String, fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Path {
        val url = URL("$base/$fromLng,$fromLat;$toLng,$toLat?overview=full&geometries=geojson")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 8000
            setRequestProperty("User-Agent", "YaDone/0.1 (personal reminder app)")
        }
        if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
        val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        if (o.optString("code") != "Ok") error("router said ${o.optString("code")}")
        val r = o.getJSONArray("routes").getJSONObject(0)
        val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
        val pts = (0 until coords.length()).map { i -> coords.getJSONArray(i).let { it.getDouble(1) to it.getDouble(0) } }
        if (pts.size < 2) error("empty route")
        // join the road route to your exact spot and the exact pin
        return Path(listOf(fromLat to fromLng) + pts + listOf(toLat to toLng), r.optDouble("distance"), true, r.optDouble("duration"))
    }

    /** Adds the route source and its two line layers (white casing + pink line) under the buildings. */
    fun install(map: MapLibreMap) {
        val style = map.style ?: return
        if (style.getSource(SRC) != null) return
        style.addSource(GeoJsonSource(SRC, FeatureCollection.fromFeatures(emptyList<Feature>())))
        val width = Expression.interpolate(Expression.exponential(1.5f), Expression.zoom(),
            Expression.stop(10, 3f), Expression.stop(15, 7f), Expression.stop(18, 16f))
        val casing = LineLayer("$SRC-casing", SRC).withProperties(
            PropertyFactory.lineColor(AColor.WHITE),
            PropertyFactory.lineWidth(Expression.product(width, Expression.literal(1.6f))),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.9f),
        )
        val line = LineLayer("$SRC-line", SRC).withProperties(
            PropertyFactory.lineColor(AColor.parseColor("#FF4F9A")),
            PropertyFactory.lineWidth(width),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
        if (style.getLayer("buildings-flat") != null) {
            style.addLayerBelow(casing, "buildings-flat"); style.addLayerBelow(line, "buildings-flat")
        } else { style.addLayer(casing); style.addLayer(line) }
    }

    /** Flat buildings in 2D (stable at every zoom); 3D blocks only while the map is tilted. */
    fun set3d(map: MapLibreMap, on: Boolean) {
        val st = map.style ?: return
        st.getLayer("buildings")?.setProperties(PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE))
        st.getLayer("buildings-flat")?.setProperties(PropertyFactory.visibility(if (on) Property.NONE else Property.VISIBLE))
    }

    fun show(map: MapLibreMap, path: Path?) {
        val src = map.style?.getSourceAs<GeoJsonSource>(SRC) ?: return
        if (path == null || path.points.size < 2) { src.setGeoJson(FeatureCollection.fromFeatures(emptyList<Feature>())); return }
        src.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(path.points.map { Point.fromLngLat(it.second, it.first) })))
    }
}
