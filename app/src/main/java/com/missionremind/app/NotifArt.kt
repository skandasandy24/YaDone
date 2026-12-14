package com.missionremind.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat

/** Square badge bitmap (category colour, white border, initials) for notifications. */
object NotifArt {
    fun badge(c: Context, r: Reminder, px: Int = 160): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = (if (r.urgent) Ui.Gold else androidx.compose.ui.graphics.Color(r.giverColor)).toArgb()
        cv.drawRect(0f, 0f, px.toFloat(), px.toFloat(), p)
        p.style = Paint.Style.STROKE; p.strokeWidth = px * 0.05f; p.color = 0xFFFFD0E4.toInt()
        cv.drawRect(p.strokeWidth / 2, p.strokeWidth / 2, px - p.strokeWidth / 2, px - p.strokeWidth / 2, p)
        p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt()
        p.typeface = ResourcesCompat.getFont(c, R.font.barlow_condensed_bold) ?: Typeface.DEFAULT_BOLD
        p.textSize = px * 0.5f; p.textAlign = Paint.Align.CENTER
        val y = px / 2f - (p.descent() + p.ascent()) / 2
        cv.drawText(r.giverInitials, px / 2f, y, p)
        return b
    }
}
