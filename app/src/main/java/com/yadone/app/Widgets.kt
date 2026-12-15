package com.yadone.app

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** What a widget asks the app to show when it opens. */
object Open {
    const val WHAT = "open"
    const val ID = "openId"
    const val TASK = "task"     // that task's card
    const val WHO = "who"       // that character's tasks
    const val NEW = "new"       // a new task
    const val GIVER = "giver"   // a new character

    data class Req(val what: String, val id: Long)
    val flow = MutableStateFlow<Req?>(null)

    fun intent(c: Context, what: String, id: Long = 0L): Intent = Intent(c, MainActivity::class.java)
        .setAction("com.yadone.app.OPEN.$what.$id").putExtra(WHAT, what).putExtra(ID, id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

private val clockFmt = DateTimeFormatter.ofPattern("h:mm a")

/** "Today 4:30 PM", "Tomorrow 8:00 AM", "Fri 8:00 AM" or "18 Jan 8:00 AM". */
fun whenText(ms: Long, today: LocalDate = LocalDate.now()): String {
    val at = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val d = at.toLocalDate()
    val day = when {
        d == today -> "Today"
        d == today.plusDays(1) -> "Tomorrow"
        d == today.minusDays(1) -> "Yesterday"
        d.isAfter(today) && d.isBefore(today.plusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEE"))
        else -> d.format(DateTimeFormatter.ofPattern("d MMM"))
    }
    return "$day ${at.format(clockFmt)}"
}

/** The three home-screen widgets: next task, today's tasks, characters. */
object Widgets {
    private const val TAG = "Widgets"
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private var waiting: ScheduledFuture<*>? = null

    /** Redraws every widget on the home screen; several calls in a row become one. */
    @Synchronized
    fun refresh(c: Context) {
        val app = c.applicationContext ?: return
        waiting?.cancel(false)
        waiting = worker.schedule({ runCatching { draw(app) }.onFailure { Log.w(TAG, "couldn't redraw", it) } }, 120, TimeUnit.MILLISECONDS)
    }

    /** Asks the home screen to add a widget. False when the launcher can't. */
    fun pin(c: Context, widget: Class<out AppWidgetProvider>): Boolean {
        val m = AppWidgetManager.getInstance(c)
        return m.isRequestPinAppWidgetSupported && m.requestPinAppWidget(ComponentName(c, widget), null, null)
    }

    private fun draw(c: Context) {
        DayNight.load(c)
        CategoryStore.all(c); SavedPlaces.all(c)
        val list = ReminderStore.all(c)
        val now = System.currentTimeMillis()
        armTick(c, list, now)
        val m = AppWidgetManager.getInstance(c)
        fun ids(k: Class<*>) = m.getAppWidgetIds(ComponentName(c, k))
        val art = Art(c)
        ids(UpcomingWidget::class.java).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, upcoming(c, art, list, now)) }
        ids(TodayWidget::class.java).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, today(c, art, list, now)) }
        ids(CharactersWidget::class.java).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, characters(c, art, list)) }
    }

    /** Next moment something on a widget changes by itself: day/night look, midnight, a task's time. */
    private fun armTick(c: Context, list: List<Reminder>, now: Long) {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        fun at(d: LocalDate, h: Int) = d.atTime(LocalTime.of(h, 0)).atZone(zone).toInstant().toEpochMilli()
        val times = listOf(at(today, 6), at(today, 17), at(today.plusDays(1), 0)) +
            list.filter { it.status == Status.PENDING }.flatMap { r ->
                val n = r.nextAt()
                listOfNotNull(n, n?.takeIf { r.isLeave }?.let { r.leaveAt(it) })
            }
        val next = (times.filter { it > now }.minOrNull() ?: return) + 1_500
        val pi = PendingIntent.getBroadcast(c, 90, Intent(c, WidgetTick::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am = c.getSystemService(AlarmManager::class.java)
        // no wake-up: nobody sees a widget while the screen is off
        if (Scheduler.canExact(c)) am.setExact(AlarmManager.RTC, next, pi) else am.set(AlarmManager.RTC, next, pi)
    }

    /* ---- Upcoming task ---- */

    private fun upcoming(c: Context, art: Art, list: List<Reminder>, now: Long): RemoteViews {
        // a trip counts from when you have to leave, everything else from its time
        val next = list.filter { it.status == Status.PENDING }
            .mapNotNull { r -> r.nextAt()?.let { r to (if (r.isLeave) r.leaveAt(it) else it) } }.minByOrNull { it.second }
        val late = list.filter { it.isOverdue(now) }.sortedBy { if (it.repeat == Repeat.NONE) it.dueOn(it.date) else it.dueOn(LocalDate.now()) }
        val r = next?.first ?: late.firstOrNull()
        fun view(tall: Boolean): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.w_upcoming)
            ground(v)
            v.setTextColor(R.id.w_title, Ui.Text.toArgb())
            v.setTextColor(R.id.w_sub, Ui.Muted.toArgb())
            v.setTextColor(R.id.w_label, Ui.Pink.toArgb())
            v.setViewVisibility(R.id.w_sub, if (tall) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.w_late, View.GONE)
            if (r == null) {
                v.setImageViewBitmap(R.id.w_icon, art.tile(CatIcons.byKey.getValue("flag"), Ui.Pink))
                v.setTextViewText(R.id.w_label, "NEXT TASK")
                v.setTextViewText(R.id.w_title, "NOTHING COMING UP")
                v.setTextViewText(R.id.w_sub, "Tap to add a task.")
                v.setOnClickPendingIntent(android.R.id.background, go(c, 1, Open.NEW))
                return v
            }
            val look = taskLookOf(r, SavedPlaces.flow.value)
            v.setImageViewBitmap(R.id.w_icon, art.tile(look.first, look.second))
            v.setTextViewText(R.id.w_title, r.title.uppercase())
            v.setTextViewText(R.id.w_label, when {
                next == null -> "LATE"
                !r.isLeave -> whenText(next.second).uppercase()
                next.second <= now -> "LEAVE NOW"
                else -> "LEAVE " + whenText(next.second).uppercase()
            })
            if (next == null) v.setTextColor(R.id.w_label, Ui.Red.toArgb())
            v.setTextViewText(R.id.w_sub, about(r).ifBlank { r.message.lineSequence().firstOrNull().orEmpty() }.ifBlank { "My own task" })
            v.setOnClickPendingIntent(android.R.id.background, go(c, 1, Open.TASK, r.id))
            val others = late.filter { it.id != r.id }
            if (others.isNotEmpty()) {
                v.setViewVisibility(R.id.w_late, View.VISIBLE)
                v.setTextViewText(R.id.w_late, "${others.size} LATE")
                v.setTextColor(R.id.w_late, Ui.Red.toArgb())
                v.setOnClickPendingIntent(R.id.w_late, go(c, 2, Open.WHO, others.first().giverId))
            }
            return v
        }
        return RemoteViews(mapOf(SizeF(100f, 40f) to view(false), SizeF(100f, 74f) to view(true)))
    }

    /* ---- Today's tasks ---- */

    /** Today's list: one-offs for today, earlier ones still open (or finished today), and repeating tasks that ring today. */
    fun todays(list: List<Reminder>, now: Long = System.currentTimeMillis()): List<Reminder> {
        val today = LocalDate.now()
        fun due(r: Reminder) = r.dueOn(if (r.repeat == Repeat.NONE) r.date else today)
        return list.filter { r ->
            if (r.repeat == Repeat.NONE) r.date == today || (r.date.isBefore(today) && (!r.isClosed || r.doneOn(today)))
            else r.isClosed || (r.ringsOn(today) && r.dueOn(today) >= r.since)
        }.sortedWith(compareBy<Reminder> { it.isClosed }.thenBy { due(it) }.thenBy { it.title.lowercase() })
    }

    private fun today(c: Context, art: Art, list: List<Reminder>, now: Long): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_today)
        ground(v)
        val rows = todays(list, now)
        v.setTextColor(R.id.w_title, Ui.Text.toArgb())
        v.setTextColor(R.id.w_sub, Ui.Muted.toArgb())
        v.setTextViewText(R.id.w_sub, LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM")) +
            if (rows.isEmpty()) "" else "  ·  ${rows.count { it.isDone }} of ${rows.size} done")
        v.setImageViewBitmap(R.id.w_add, art.plus())
        v.setOnClickPendingIntent(R.id.w_add, go(c, 3, Open.NEW))
        v.setOnClickPendingIntent(R.id.w_head, go(c, 4, Open.WHO, 0L))
        v.setTextColor(R.id.w_empty, Ui.Muted.toArgb())
        v.setEmptyView(R.id.w_list, R.id.w_empty)
        v.setPendingIntentTemplate(R.id.w_list, tapTemplate(c, 5))
        val b = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(2)
        var n = 0
        rows.forEach { r ->
            if (n++ >= MAX_ROWS) return@forEach
            b.addItem(r.id, taskRow(c, art, r, now))
            if (r.isChecklist && !r.isClosed) r.items.forEachIndexed { i, item ->
                if (n++ < MAX_ROWS) b.addItem(r.id * 100 + i + 1, checkRow(c, art, r, i, item))
            }
        }
        v.setRemoteAdapter(R.id.w_list, b.build())
        return v
    }
    private const val MAX_ROWS = 60

    private fun taskRow(c: Context, art: Art, r: Reminder, now: Long): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_row)
        val look = taskLookOf(r, SavedPlaces.flow.value)
        val closed = r.isClosed
        v.setImageViewBitmap(R.id.w_icon, art.tile(look.first, look.second))
        v.setInt(R.id.w_icon, "setImageAlpha", if (closed) 110 else 255)
        v.setTextViewText(R.id.w_title, r.title)
        v.setTextColor(R.id.w_title, (if (closed) Ui.Muted else Ui.Text).toArgb())
        val ask = AskLater.get(c, r.id)
        val time = LocalTime.of(r.hour, r.minute).format(clockFmt)
        val trip = if (r.isLeave && !closed && r.travelMin > 0) r.nextAt()?.let { "leave " + AskLater.label(r.leaveAt(it)) } else null
        v.setTextViewText(R.id.w_sub, if (ask != null && !closed) "In progress  ·  check-in at ${AskLater.label(ask)}" else listOfNotNull(
            (if (r.repeat == Repeat.NONE && r.date.isBefore(LocalDate.now())) r.date.format(DateTimeFormatter.ofPattern("d MMM ")) else "") +
                (if (r.isLeave) "By $time" else time),
            trip, about(r).ifBlank { null }).joinToString("  ·  "))
        v.setTextColor(R.id.w_sub, Ui.Muted.toArgb())
        val (mark, color) = when {
            r.isDone -> "DONE" to Ui.Green
            r.isFailed -> (if (r.repeat == Repeat.NONE) "FAILED" else "SKIPPED") to Ui.Red
            r.isOverdue(now) -> "LATE" to Ui.Red
            else -> "" to Ui.Muted
        }
        v.setTextViewText(R.id.w_mark, mark)
        v.setTextColor(R.id.w_mark, color.toArgb())
        v.setViewVisibility(R.id.w_mark, if (mark.isEmpty()) View.GONE else View.VISIBLE)
        v.setOnClickFillInIntent(R.id.w_row, Intent().putExtra(Open.WHAT, Open.TASK).putExtra(Open.ID, r.id))
        return v
    }

    private fun checkRow(c: Context, art: Art, r: Reminder, i: Int, item: CheckItem): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_check)
        v.setImageViewBitmap(R.id.w_icon, art.box(item.ticked))
        v.setTextViewText(R.id.w_title, item.text)
        v.setTextColor(R.id.w_title, (if (item.ticked) Ui.Muted else Ui.Text).toArgb())
        v.setContentDescription(R.id.w_row, (if (item.ticked) "Untick " else "Tick ") + item.text)
        v.setOnClickFillInIntent(R.id.w_row, Intent().putExtra(Open.WHAT, WidgetTapActivity.TICK).putExtra(Open.ID, r.id)
            .putExtra("i", i).putExtra("text", item.text).putExtra("was", item.ticked))
        return v
    }

    /** "Big Bazaar · From Mom", "1 of 4 ticked": what else there is to know in a few words. */
    private fun about(r: Reminder): String = listOfNotNull(
        when {
            r.isChecklist -> "${r.itemsDone} of ${r.items.size} ticked".takeIf { !r.isClosed }
            r.isMulti -> "${r.stopsDone} of ${r.stops.size} places".takeIf { !r.isClosed }
            else -> r.placeName
        },
        if (r.isMine) null else "From ${r.giverName}",
    ).joinToString("  ·  ")

    /* ---- Characters ---- */

    private fun characters(c: Context, art: Art, list: List<Reminder>): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_chars)
        ground(v)
        v.setPendingIntentTemplate(R.id.w_grid, tapTemplate(c, 6))
        val open = list.filter { !it.isClosed }.groupingBy { it.giverId }.eachCount()
        val b = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
        fun cell(id: Long, name: String, initials: String, color: Long) {
            val n = open[id] ?: 0
            val x = RemoteViews(c.packageName, R.layout.w_char)
            x.setImageViewBitmap(R.id.w_icon, art.badge(initials, color, n > 0))
            x.setTextViewText(R.id.w_title, name)
            x.setTextColor(R.id.w_title, Ui.Text.toArgb())
            x.setTextViewText(R.id.w_sub, if (n == 0) "no tasks" else "$n open")
            x.setTextColor(R.id.w_sub, (if (n == 0) Ui.Muted else Ui.Pink).toArgb())
            x.setOnClickFillInIntent(R.id.w_row, Intent().putExtra(Open.WHAT, Open.WHO).putExtra(Open.ID, id))
            b.addItem(id, x)
        }
        cell(0L, "Me", "ME", 0xFFFF4F9A)
        GiverStore.all(c).forEach { cell(it.id, it.name, it.initials, it.color) }
        v.setRemoteAdapter(R.id.w_grid, b.build())
        v.setInt(R.id.w_add_char, "setBackgroundResource", if (DayNight.day) R.drawable.w_btn_day else R.drawable.w_btn_night)
        v.setTextColor(R.id.w_add_char, Ui.Text.toArgb())
        v.setOnClickPendingIntent(R.id.w_add_char, go(c, 7, Open.GIVER))
        v.setOnClickPendingIntent(R.id.w_add, go(c, 8, Open.NEW))
        return v
    }

    /* ---- shared ---- */

    private fun ground(v: RemoteViews) =
        v.setInt(android.R.id.background, "setBackgroundResource", if (DayNight.day) R.drawable.w_bg_day else R.drawable.w_bg_night)

    private fun go(c: Context, code: Int, what: String, id: Long = 0L): PendingIntent = PendingIntent.getActivity(
        c, 9000 + code, Open.intent(c, what, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** One intent for every row; each row fills in which task, character or tick it is. */
    private fun tapTemplate(c: Context, code: Int): PendingIntent = PendingIntent.getActivity(
        c, 9000 + code, Intent(c, WidgetTapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)

    /** The app's icon tiles and badges as bitmaps (a widget can't draw by itself). The same picture is drawn once. */
    private class Art(val c: Context) {
        private val px = (44 * c.resources.displayMetrics.density).toInt().coerceIn(88, 176)
        private val made = HashMap<String, Bitmap>()
        private val ink = 0xFF15172A.toInt()

        private fun make(key: String, draw: (Canvas, Paint, Float) -> Unit) = made.getOrPut(key) {
            Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG), px.toFloat()) }
        }

        /** Rounded square in [color] with its rim and a white icon, like TaskIcon. */
        fun tile(icon: ImageVector, color: Color) = make("t${icon.name}${color.toArgb()}") { cv, p, s ->
            val e = s * 0.04f; val r = s * 0.26f
            p.color = color.toArgb(); cv.drawRoundRect(e, e, s - e, s - e, r, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.055f; p.color = Ui.rim(color).toArgb()
            cv.drawRoundRect(e, e, s - e, s - e, r, r, p)
            glyph(cv, icon, s * 0.58f, s, 0xFFFFFFFF.toInt())
        }

        private fun glyph(cv: Canvas, icon: ImageVector, size: Float, s: Float, color: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            cv.save()
            cv.translate((s - size) / 2, (s - size) / 2)
            cv.scale(size / icon.viewportWidth, size / icon.viewportHeight)
            fun walk(g: VectorGroup) {
                for (n in g) when (n) {
                    is VectorGroup -> walk(n)
                    is VectorPath -> {
                        p.color = color
                        p.alpha = (n.fillAlpha * 255).toInt()
                        cv.drawPath(PathParser().addPathNodes(n.pathData).toPath().also { it.fillType = n.pathFillType }.asAndroidPath(), p)
                    }
                }
            }
            walk(icon.root)
            cv.restore()
        }

        /** A character's round badge; dimmed when they have nothing open, like on the app's left bar. */
        fun badge(text: String, color: Long, active: Boolean) = make("b$text$color$active") { cv, p, s ->
            val fill = if (active) Color(color) else lerp(Color(color), Ui.Chip, 0.62f)
            val w = s * 0.06f
            p.color = fill.toArgb(); cv.drawCircle(s / 2, s / 2, s / 2 - w, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = Ui.rim(fill).toArgb()
            cv.drawCircle(s / 2, s / 2, s / 2 - w, p)
            p.style = Paint.Style.FILL
            p.color = if (active) ink else if (DayNight.day) 0xFF5B6480.toInt() else 0xFFB4B7D6.toInt()
            p.typeface = ResourcesCompat.getFont(c, R.font.barlow_condensed_bold) ?: Typeface.DEFAULT_BOLD
            p.textSize = s * 0.44f; p.textAlign = Paint.Align.CENTER
            cv.drawText(text, s / 2, s / 2 - (p.descent() + p.ascent()) / 2, p)
        }

        fun plus() = make("plus") { cv, p, s ->
            p.color = Ui.Pink.toArgb(); cv.drawCircle(s / 2, s / 2, s * 0.42f, p)
            p.color = 0xFFFFFFFF.toInt(); p.strokeWidth = s * 0.085f; p.strokeCap = Paint.Cap.ROUND
            cv.drawLine(s * 0.31f, s / 2, s * 0.69f, s / 2, p); cv.drawLine(s / 2, s * 0.31f, s / 2, s * 0.69f, p)
        }

        fun box(on: Boolean) = make("box$on") { cv, p, s ->
            val e = s * 0.1f; val r = s * 0.2f
            p.color = (if (on) Ui.Green else Ui.Muted).toArgb(); p.strokeWidth = s * 0.09f
            p.style = if (on) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
            cv.drawRoundRect(e, e, s - e, s - e, r, r, p)
            if (on) {
                p.style = Paint.Style.STROKE; p.color = 0xFFFFFFFF.toInt(); p.strokeWidth = s * 0.11f; p.strokeCap = Paint.Cap.ROUND
                cv.drawLine(s * 0.28f, s * 0.52f, s * 0.44f, s * 0.68f, p); cv.drawLine(s * 0.44f, s * 0.68f, s * 0.73f, s * 0.34f, p)
            }
        }
    }
}

open class YaDoneWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = Widgets.refresh(c)
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = Widgets.refresh(c)
}
class UpcomingWidget : YaDoneWidget()
class TodayWidget : YaDoneWidget()
class CharactersWidget : YaDoneWidget()

/** Time moved on (a task came due, the look changes, a new day): redraw. */
class WidgetTick : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val p = c.getSharedPreferences("yadone_widgets", Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        // a new day opens the repeating tasks again: watch their places
        if (p.getString("day", null) != today) { p.edit().putString("day", today).apply(); Geo.sync(c) }
        Widgets.refresh(c)
    }
}

/** Takes a tap on a widget row and passes it on: opens the app there, or ticks a checklist item without opening anything. */
class WidgetTapActivity : Activity() {
    companion object { const val TICK = "tick" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val what = intent.getStringExtra(Open.WHAT)
        val id = intent.getLongExtra(Open.ID, 0L)
        when (what) {
            null -> {}
            TICK -> tick(id, intent.getIntExtra("i", -1), intent.getStringExtra("text"), intent.getBooleanExtra("was", false))
            else -> startActivity(Open.intent(this, what, id))
        }
        finish()
    }

    private fun tick(id: Long, i: Int, text: String?, was: Boolean) {
        val r = ReminderStore.get(this, id)
        val item = r?.items?.getOrNull(i)
        // the list changed since the widget was drawn: show the new one instead of ticking the wrong thing
        if (r == null || r.isClosed || item == null || item.text != text || item.ticked != was) { Widgets.refresh(this); return }
        if (Missions.tick(this, id, i)) {
            Missions.complete(this, id)
            Sounds.sfx(this, Sounds.PASS)
            Toast.makeText(this, "TASK COMPLETE: ${r.title}", Toast.LENGTH_SHORT).show()
        }
    }
}
