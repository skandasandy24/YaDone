package com.yadone.app

import android.location.Location
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalGroceryStore
import androidx.compose.material.icons.filled.LocalMall
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** The kinds of real-world places shown as gray icons on the map and listed under Spots. [key] is the OSM subclass. */
enum class SpotKind(val key: String, val label: String, val one: String, val icon: ImageVector, val osm: String) {
    RESTAURANT("restaurant", "Restaurants", "restaurant", Icons.Filled.Restaurant, "\"amenity\"=\"restaurant\""),
    CAFE("cafe", "Cafés", "café", Icons.Filled.LocalCafe, "\"amenity\"=\"cafe\""),
    FAST_FOOD("fast_food", "Fast food", "fast food place", Icons.Filled.Fastfood, "\"amenity\"=\"fast_food\""),
    FUEL("fuel", "Petrol bunks", "petrol bunk", Icons.Filled.LocalGasStation, "\"amenity\"=\"fuel\""),
    SUPERMARKET("supermarket", "Supermarkets", "supermarket", Icons.Filled.LocalGroceryStore, "\"shop\"=\"supermarket\""),
    MALL("mall", "Malls", "mall", Icons.Filled.LocalMall, "\"shop\"=\"mall\""),
    CLOTHES("clothes", "Clothing stores", "clothing store", Icons.Filled.Checkroom, "\"shop\"=\"clothes\""),
}

data class Spot(val name: String, val street: String, val lat: Double, val lng: Double, val meters: Float)

/**
 * Finds spots around you from the same OpenStreetMap tiles the map draws (OpenFreeMap, zoom 14), so the
 * list matches the gray icons. Tiles are kept on the phone for a day and shared by every kind.
 */
object Spots {
    val RADII_KM = listOf(3, 5, 10, 15)
    private const val Z = 14
    private const val TILEJSON = "https://tiles.openfreemap.org/planet"
    private const val UA = "YaDone/0.1 (personal reminder app)"
    private class Poi(val kind: String, val name: String, val lat: Double, val lng: Double)
    private val mem = java.util.concurrent.ConcurrentHashMap<String, List<Poi>>()
    @Volatile private var template: String? = null

    suspend fun near(c: android.content.Context, kind: SpotKind, lat: Double, lng: Double, km: Int,
                     progress: (Float) -> Unit = {}): List<Spot> = withContext(Dispatchers.IO) {
        val tpl = template ?: fetchTemplate().also { template = it }
        val n = 1 shl Z
        val dLat = km / 111.32
        val dLng = km / (111.32 * Math.cos(Math.toRadians(lat)))
        val x0 = tileX(lng - dLng, n); val x1 = tileX(lng + dLng, n)
        val y0 = tileY(lat + dLat, n); val y1 = tileY(lat - dLat, n)
        val tiles = (x0..x1).flatMap { x -> (y0..y1).map { y -> x to y } }
        val done = java.util.concurrent.atomic.AtomicInteger()
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        val pois = kotlinx.coroutines.coroutineScope {
            tiles.map { (x, y) ->
                async {
                    gate.acquire()
                    try { tile(c, tpl, x, y) } finally {
                        gate.release(); progress(done.incrementAndGet().toFloat() / tiles.size)
                    }
                }
            }.awaitAll().flatten()
        }
        pois.asSequence().filter { it.kind == kind.key }
            .map { Spot(it.name.ifBlank { "Unnamed ${kind.one}" }, "", it.lat, it.lng, Geo.distanceM(lat, lng, it.lat, it.lng)) }
            .filter { it.meters <= km * 1000f }
            .distinctBy { "${it.name}|${"%.4f".format(it.lat)}|${"%.4f".format(it.lng)}" }
            .sortedBy { it.meters }.toList()
    }

    private fun tileX(lng: Double, n: Int) = ((lng + 180) / 360 * n).toInt().coerceIn(0, n - 1)
    private fun tileY(lat: Double, n: Int): Int {
        val r = Math.toRadians(lat)
        return ((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * n).toInt().coerceIn(0, n - 1)
    }

    private fun get(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000; readTimeout = 20_000; setRequestProperty("User-Agent", UA)
        }
        if (conn.responseCode == 204 || conn.responseCode == 404) return ByteArray(0)
        if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
        val bytes = conn.inputStream.use { it.readBytes() }
        return if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte())
            java.util.zip.GZIPInputStream(bytes.inputStream()).use { it.readBytes() } else bytes
    }

    private fun fetchTemplate(): String =
        JSONObject(String(get(TILEJSON))).getJSONArray("tiles").getString(0)

    private fun tile(c: android.content.Context, tpl: String, x: Int, y: Int): List<Poi> {
        val key = "$x/$y"
        mem[key]?.let { return it }
        val dir = java.io.File(c.cacheDir, "spots").apply { mkdirs() }
        val f = java.io.File(dir, "${Z}_${x}_$y.pbf")
        val bytes = if (f.exists() && System.currentTimeMillis() - f.lastModified() < 24 * 3600_000L) f.readBytes()
            else get(tpl.replace("{z}", "$Z").replace("{x}", "$x").replace("{y}", "$y")).also { runCatching { f.writeBytes(it) } }
        val list = if (bytes.isEmpty()) emptyList() else Mvt.pois(bytes, x, y, Z, SpotKind.entries.map { it.key }.toSet())
            .map { Poi(it.kind, it.name, it.lat, it.lng) }
        mem[key] = list
        return list
    }
}

/** Just enough of a Mapbox Vector Tile reader to pull named points out of the "poi" layer. */
private object Mvt {
    class P(val kind: String, val name: String, val lat: Double, val lng: Double)

    private class Buf(val b: ByteArray, var pos: Int, val end: Int) {
        fun more() = pos < end
        fun varint(): Long {
            var r = 0L; var shift = 0
            while (true) { val x = b[pos++].toInt() and 0xff; r = r or ((x and 0x7f).toLong() shl shift); if (x < 0x80) return r; shift += 7 }
        }
        fun sub(): Buf { val len = varint().toInt(); val s = Buf(b, pos, pos + len); pos += len; return s }
        fun str(): String { val len = varint().toInt(); val s = String(b, pos, len, Charsets.UTF_8); pos += len; return s }
        fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> pos += 8; 2 -> pos += varint().toInt(); 5 -> pos += 4; else -> error("wire $wire") } }
        fun packed(): IntArray { val s = sub(); val out = ArrayList<Int>(); while (s.more()) out += s.varint().toInt(); return out.toIntArray() }
    }

    fun pois(bytes: ByteArray, tx: Int, ty: Int, z: Int, kinds: Set<String>): List<P> {
        val tile = Buf(bytes, 0, bytes.size)
        while (tile.more()) {
            val tag = tile.varint().toInt()
            if (tag shr 3 == 3 && tag and 7 == 2) { val layer = tile.sub(); readLayer(layer, tx, ty, z, kinds)?.let { return it } }
            else tile.skip(tag and 7)
        }
        return emptyList()
    }

    private fun readLayer(l: Buf, tx: Int, ty: Int, z: Int, kinds: Set<String>): List<P>? {
        var name = ""; var extent = 4096
        val keys = ArrayList<String>(); val values = ArrayList<String>(); val feats = ArrayList<Buf>()
        while (l.more()) {
            val tag = l.varint().toInt()
            when (tag shr 3) {
                1 -> name = l.str()
                2 -> feats += l.sub()
                3 -> keys += l.str()
                4 -> { val v = l.sub(); var s = ""
                       while (v.more()) { val t = v.varint().toInt(); if (t shr 3 == 1) s = v.str() else { v.skip(t and 7) } }
                       values += s }
                5 -> extent = l.varint().toInt()
                else -> l.skip(tag and 7)
            }
        }
        if (name != "poi") return null
        val kSub = keys.indexOf("subclass"); val kName = keys.indexOf("name")
        val kEn = keys.indexOf("name_en"); val kLatin = keys.indexOf("name:latin")
        val n = (1 shl z).toDouble()
        val out = ArrayList<P>()
        for (f in feats) {
            var tags = IntArray(0); var geom = IntArray(0)
            while (f.more()) { val t = f.varint().toInt(); when (t shr 3) { 2 -> tags = f.packed(); 4 -> geom = f.packed(); else -> f.skip(t and 7) } }
            var sub = ""; var nm = ""; var en = ""; var latin = ""
            var i = 0
            while (i + 1 < tags.size) {
                val k = tags[i]; val v = values.getOrElse(tags[i + 1]) { "" }
                when (k) { kSub -> sub = v; kName -> nm = v; kEn -> en = v; kLatin -> latin = v }
                i += 2
            }
            if (sub !in kinds || geom.size < 3) continue
            val px = zig(geom[1]).toDouble(); val py = zig(geom[2]).toDouble()
            val wx = (tx + px / extent) / n; val wy = (ty + py / extent) / n
            val lng = wx * 360 - 180
            val lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * wy))))
            out += P(sub, en.ifBlank { latin }.ifBlank { nm }, lat, lng)
        }
        return out
    }

    private fun zig(v: Int) = (v ushr 1) xor -(v and 1)
}

/** Gray tile matching the map's icons. */
@Composable
fun SpotIcon(icon: ImageVector, size: Int = 34) {
    val shape = RoundedCornerShape((size * 0.26f).dp)
    Box(
        Modifier.size(size.dp).background(Color(0xFF5E6378), shape).border(1.5.dp, Color(0xFF8C91A6), shape),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color(0xFFE4E6EE), modifier = Modifier.size((size * 0.6f).dp)) }
}

/** Spots: pick a kind, then a spot near you within 3/5/10/15 km; tapping one offers to set it as your waypoint. */
@Composable
fun SpotsScreen(me: Location?, onClose: () -> Unit, onPick: (Spot) -> Unit) {
    var kind by remember { mutableStateOf<SpotKind?>(null) }
    var km by remember { mutableIntStateOf(3) }
    var ask by remember { mutableStateOf<Spot?>(null) }
    BackHandler { if (kind != null) kind = null else onClose() }

    Box(Modifier.fillMaxSize().background(Color(0xFF121430))) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(8.dp)
                .background(Color(0xF01D1F35), RoundedCornerShape(3.dp))
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).bouncyClick(RoundedCornerShape(50), pressed = 0.9f) { if (kind != null) kind = null else onClose() },
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(6.dp))
                kind?.let { SpotIcon(it.icon, 30); Spacer(Modifier.width(10.dp)) }
                Text((kind?.label ?: "Spots").uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 34.sp,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val k = kind
            if (k == null) {
                Text("Places near you", color = Ui.Muted, fontSize = 15.sp, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp))
                LazyColumn(Modifier.weight(1f)) {
                    items(SpotKind.entries) { s ->
                        Row(
                            Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(3.dp), pressed = 0.97f) { kind = s }
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpotIcon(s.icon, 38)
                            Spacer(Modifier.width(16.dp))
                            Text(s.label, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Ui.Muted)
                        }
                        HorizontalDivider(Modifier.padding(start = 72.dp, end = 14.dp), color = Color(0x22FFFFFF))
                    }
                }
            } else {
                // radius
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spots.RADII_KM.forEach { r ->
                        val on = r == km
                        Box(
                            Modifier.weight(1f).bouncyClick(RoundedCornerShape(50), pressed = 0.92f) { km = r }
                                .background(if (on) Ui.Pink else Color(0xFF2A2D4A), RoundedCornerShape(50)).padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) { Text("$r km", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                SpotList(k, km, me, Modifier.weight(1f)) { ask = it }
            }
        }
        ask?.let { s ->
            WaypointAsk(s, onYes = { ask = null; onPick(s) }, onNo = { ask = null })
        }
    }
}

@Composable
private fun SpotList(kind: SpotKind, km: Int, me: Location?, modifier: Modifier, onTap: (Spot) -> Unit) {
    var spots by remember(kind, km) { mutableStateOf<List<Spot>?>(null) }
    var failed by remember(kind, km) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var pct by remember(kind, km) { mutableStateOf(0f) }
    val c = androidx.compose.ui.platform.LocalContext.current
    val here = me?.let { it.latitude to it.longitude }
    LaunchedEffect(kind, km, here != null, retry) {
        val h = here ?: return@LaunchedEffect
        failed = false; spots = null
        spots = try { Spots.near(c, kind, h.first, h.second, km) { pct = it } } catch (e: Exception) { failed = true; null }
    }
    Box(modifier.fillMaxWidth()) {
        val list = spots
        when {
            here == null -> Note("Finding you...")
            failed -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Couldn't load ${kind.label.lowercase()}. Check your internet.", color = Ui.Muted, fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                Text("TRY AGAIN", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ui.Pink,
                    modifier = Modifier.bouncyClick(RoundedCornerShape(50)) { retry++ }.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            list == null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Ui.Pink)
                Spacer(Modifier.height(10.dp))
                Text("Searching $km km... ${(pct * 100).toInt()}%", color = Ui.Muted, fontSize = 15.sp)
            }
            list.isEmpty() -> Note("No ${kind.label.lowercase()} within $km km.")
            else -> Column {
                Text("${list.size} within $km km", color = Ui.Muted, fontSize = 15.sp, modifier = Modifier.padding(start = 18.dp, top = 4.dp, bottom = 4.dp))
                LazyColumn {
                    items(list) { s ->
                        Row(
                            Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(3.dp), pressed = 0.97f) { onTap(s) }
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpotIcon(kind.icon, 34)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (s.street.isNotBlank()) Text(s.street, color = Ui.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(Geo.distanceLabel(s.meters), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ui.Pink)
                        }
                        HorizontalDivider(Modifier.padding(start = 66.dp, end = 14.dp), color = Color(0x22FFFFFF))
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(text, color = Ui.Muted, fontSize = 17.sp) }
}

@Composable
private fun WaypointAsk(s: Spot, onYes: () -> Unit, onNo: () -> Unit) {
    Dialog(onDismissRequest = onNo) {
        Column(Modifier.fillMaxWidth().background(Color(0xFF1D1F35)).border(0.dp, Color.Transparent)) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(Ui.Pink))
            Column(Modifier.padding(22.dp)) {
                Text("SET WAYPOINT?", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(s.name, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(listOf(Geo.distanceLabel(s.meters) + " away", s.street).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Ui.Muted, fontSize = 15.sp)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f).bouncyClick(RoundedCornerShape(50), onClick = onNo)
                        .border(2.dp, Ui.Pink, RoundedCornerShape(50)).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text("NO", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Ui.Pink)
                    }
                    Box(Modifier.weight(1f).bouncyClick(RoundedCornerShape(50), onClick = onYes)
                        .background(Ui.Pink, RoundedCornerShape(50)).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text("YES", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White)
                    }
                }
            }
        }
    }
}
