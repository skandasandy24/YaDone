package com.yadone.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalGroceryStore
import androidx.compose.material.icons.filled.LocalMall
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

/**
 * Small gray icons for real-world places from OpenStreetMap (the "poi" layer of the
 * map tiles): restaurants, cafés, fast food, petrol bunks, supermarkets, malls and
 * clothing stores. Kept gray and small so the user's own tasks and places stand out.
 */
object Pois {
    private const val LAYER = "poi-icons"

    /** OSM subclass -> icon. */
    private val kinds: List<Pair<String, ImageVector>> = listOf(
        "restaurant" to Icons.Filled.Restaurant,
        "cafe" to Icons.Filled.LocalCafe,
        "fast_food" to Icons.Filled.Fastfood,
        "fuel" to Icons.Filled.LocalGasStation,
        "supermarket" to Icons.Filled.LocalGroceryStore,
        "mall" to Icons.Filled.LocalMall,
        "clothes" to Icons.Filled.Checkroom,
    )

    private fun imageName(kind: String) = "poi-$kind"

    fun install(c: Context, map: MapLibreMap) {
        val style = map.style ?: return
        if (style.getLayer(LAYER) != null) return
        val px = (22 * c.resources.displayMetrics.density).toInt()
        kinds.forEach { (kind, icon) -> style.addImage(imageName(kind), badge(icon, px)) }

        val subclass = Expression.get("subclass")
        val layer = SymbolLayer(LAYER, "omt").withSourceLayer("poi").apply {
            minZoom = 15f
            setFilter(Expression.match(subclass, Expression.literal(false),
                *kinds.map { Expression.stop(it.first, true) }.toTypedArray()))
            setProperties(
                PropertyFactory.iconImage(Expression.match(subclass, Expression.literal(""),
                    *kinds.map { Expression.stop(it.first, imageName(it.first)) }.toTypedArray())),
                PropertyFactory.iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(),
                    Expression.stop(15, 0.8f), Expression.stop(18, 1.1f))),
                PropertyFactory.iconOpacity(0.9f),
                PropertyFactory.iconAllowOverlap(false),
                PropertyFactory.iconPadding(3f),
            )
        }
        style.addLayer(layer)
    }

    /** Gray rounded square with a light-gray glyph, like the task icons but quiet. */
    private fun badge(icon: ImageVector, px: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = px * 0.26f
        val box = RectF(1f, 1f, px - 1f, px - 1f)
        p.color = 0xFF5E6378.toInt(); cv.drawRoundRect(box, r, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = px * 0.06f; p.color = 0xFF8C91A6.toInt()
        cv.drawRoundRect(box, r, r, p)

        val glyph = Path()
        fun walk(g: VectorGroup) {
            g.forEach { n ->
                when (n) {
                    is VectorPath -> glyph.addPath(PathParser().addPathNodes(n.pathData).toPath().asAndroidPath())
                    is VectorGroup -> walk(n)
                }
            }
        }
        walk(icon.root)
        val inner = px * 0.62f
        val s = inner / icon.viewportWidth
        glyph.transform(Matrix().apply { setScale(s, s); postTranslate((px - inner) / 2f, (px - inner) / 2f) })
        p.style = Paint.Style.FILL; p.color = 0xFFE4E6EE.toInt()
        cv.drawPath(glyph, p)
        return bmp
    }
}
