package com.missionremind.app

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Opening screen (2.0 s): a phone pops in and buzzes, shrinks into a dot, the dot loops once
 * anticlockwise with a little trail, then grows into the YaDone tick, which lands with a stamp and
 * the "done" sting before the app fades in.
 */
@Composable
fun Splash(onFinished: () -> Unit) {
    val c = LocalContext.current
    val pop = remember { Animatable(0f) }
    val buzz = remember { Animatable(0f) }      // 0..1 over the buzz
    val shrink = remember { Animatable(0f) }    // 0 = phone, 1 = dot
    val orbit = remember { Animatable(0f) }     // 0..1 around the loop
    val grow = remember { Animatable(0f) }      // 0 = dot, 1 = tick outline
    val swap = remember { Animatable(0f) }      // drawn outline -> full tick art (glow and drop shadow)
    val stamp = remember { Animatable(1f) }     // the tick's landing bounce
    val fade = remember { Animatable(1f) }

    // 2.0 s in total: 40 + 180 + 280 + 260 + 500 + 300 + 200 + 20 + 220 ms
    LaunchedEffect(Unit) {
        delay(40)
        launch { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)) }
        delay(180)
        buzz.animateTo(1f, tween(280, easing = LinearEasing))
        shrink.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        orbit.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
        grow.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        launch { swap.animateTo(1f, tween(110)) }
        playDone(c)
        stamp.snapTo(1.12f)
        stamp.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
        delay(20)
        fade.animateTo(0f, tween(220))
        onFinished()
    }

    // buzz: quick side-to-side shake, like a phone on vibrate
    val b = buzz.value
    val shake = if (b > 0f && b < 1f) sin(b * 2 * PI * 7).toFloat() * (1f - b) else 0f
    val bump = 1f + 0.06f * sin(PI * grow.value).toFloat()    // a little swell as the tick forms

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
        Image(painterResource(R.drawable.splash_bg), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.align(Alignment.Center).size(225.dp).graphicsLayer {
            val k = pop.value * bump * stamp.value
            scaleX = k; scaleY = k; alpha = pop.value.coerceIn(0f, 1f)
            translationX = shake * 9.dp.toPx(); rotationZ = shake * 4f
        }) {
            if (swap.value < 1f) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - swap.value }) {
                drawIntro(shrink.value, orbit.value, grow.value)
            }
            Image(painterResource(R.drawable.splash_tick), "YaDone", modifier = Modifier.fillMaxSize().graphicsLayer { alpha = swap.value })
        }
    }
}

private const val DOT_R = 0.045f      // dot radius, fraction of the box
private const val LOOP_R = 0.2f       // radius of the dot's loop

/** Where the dot is on its loop at [o] (0..1): out from the centre, once round anticlockwise, back to the centre. */
private fun loopOffset(o: Float): Offset {
    if (o <= 0f || o >= 1f) return Offset.Zero
    val r = LOOP_R * sin(PI * o).toFloat()                          // spirals out, then back in
    val a = (PI / 2 + 2 * PI * o).toFloat()                         // starts heading up; angle grows = anticlockwise on screen
    return Offset(r * cos(a), -r * sin(a))
}

/**
 * The drawn shape for each step: phone -> dot (each outline point pulled in to a small circle),
 * the dot on its loop with a fading trail, then dot -> tick (matching outline points, see tools/make_brand.py).
 */
private fun DrawScope.drawIntro(shrink: Float, orbit: Float, grow: Float) {
    val w = size.width
    val s = SplashShapes
    val n = s.PHONE_X.size
    fun dotX(i: Int): Float { val dx = s.PHONE_X[i] - 0.5f; val dy = s.PHONE_Y[i] - 0.5f; return 0.5f + DOT_R * dx / kotlin.math.hypot(dx, dy) }
    fun dotY(i: Int): Float { val dx = s.PHONE_X[i] - 0.5f; val dy = s.PHONE_Y[i] - 0.5f; return 0.5f + DOT_R * dy / kotlin.math.hypot(dx, dy) }

    fun shape(off: Offset): Path {
        val path = Path()
        for (i in 0 until n) {
            val x: Float; val y: Float
            if (grow > 0f) {
                x = dotX(i) + (s.TICK_X[i] - dotX(i)) * grow; y = dotY(i) + (s.TICK_Y[i] - dotY(i)) * grow
            } else {
                x = s.PHONE_X[i] + (dotX(i) - s.PHONE_X[i]) * shrink + off.x
                y = s.PHONE_Y[i] + (dotY(i) - s.PHONE_Y[i]) * shrink + off.y
            }
            if (i == 0) path.moveTo(x * w, y * w) else path.lineTo(x * w, y * w)
        }
        path.close()
        return path
    }

    // trail: a few fading dots just behind the moving one
    if (orbit > 0f && orbit < 1f) for (j in 6 downTo 1) {
        val o = (orbit - j * 0.035f).coerceAtLeast(0f)
        val p = loopOffset(o)
        drawCircle(Color.White.copy(alpha = 0.32f * (1f - j / 7f)), DOT_R * w * (1f - j * 0.08f), Offset((0.5f + p.x) * w, (0.5f + p.y) * w))
    }
    val path = shape(if (grow > 0f) Offset.Zero else loopOffset(orbit))
    drawPath(path, Color.White.copy(alpha = 0.12f), style = Stroke(w * 0.07f, join = StrokeJoin.Round))
    drawPath(path, Color.White.copy(alpha = 0.22f), style = Stroke(w * 0.035f, join = StrokeJoin.Round))
    drawPath(path, Color.White)

    // the phone's screen and earpiece shrink away as it turns into the dot
    val k = (1f - shrink * 1.8f).coerceIn(0f, 1f)
    if (k > 0f) {
        val cx = 0.5f * w; val cy = 0.5f * w
        val sw = (s.PHONE_W - 0.05f) * w * k; val sh = (s.PHONE_H - 0.15f) * w * k
        drawRoundRect(Color(0xFF3B2690), Offset(cx - sw / 2, cy - sh / 2 + 0.005f * w), Size(sw, sh),
            CornerRadius(0.03f * w * k), alpha = k)
        val ew = 0.07f * w * k; val eh = 0.012f * w
        drawRoundRect(Color(0xFF3B2690), Offset(cx - ew / 2, cy - s.PHONE_H * w / 2 * (0.4f + 0.6f * k) + 0.03f * w), Size(ew, eh),
            CornerRadius(eh / 2), alpha = k)
    }
}

/** The "mission passed" sting as the tick lands (only when the app's sound is on). */
private fun playDone(c: Context) {
    if (!Sounds.allowed(c)) return
    runCatching {
        MediaPlayer.create(c, R.raw.sting_pass)?.apply {
            setVolume(0.55f, 0.55f)
            setOnCompletionListener { it.release() }
            start()
        }
    }
}
