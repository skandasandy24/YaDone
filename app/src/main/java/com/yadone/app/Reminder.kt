package com.yadone.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Repeat(val label: String) {
    NONE("Once"), DAILY("Every day"), WEEKDAYS("Mon to Fri"), WEEKLY("Every week")
}

/** What sets the task off: the clock, arriving at its place, or whichever comes first. */
/**
 * Every task rings at its time. For a task with a place, this decides how it gets marked completed:
 * TIME = just ring (you tap Done), ARRIVE = done when you reach the place, BOTH = done at its time or on arrival, whichever first.
 */
enum class Trigger(val label: String, val help: String) {
    TIME("Just ring", "Rings at its time. You say whether it got done."),
    ARRIVE("When I get there", "Rings at its time. From then on, being at the place marks it done by itself. Going there earlier doesn't count."),
    BOTH("Time or arrival", "Done at whichever comes first: reaching the place (no ring), or its time (it rings and counts as done)."),
}

enum class Status { PENDING, DONE, FAILED }

/** What sort of task it is. */
enum class TaskKind(val label: String, val help: String) {
    NORMAL("Normal", "Rings at its time. No place needed."),
    CHECKLIST("Checklist", "A list of small things to tick off, like shopping. Done when everything is ticked."),
    PLACE("Location", "One place to go to. It can finish by itself when you get there."),
    MULTI("Multi-location", "Several places to visit. Each one is ticked off when you get there, and the task is done after the last one."),
    LEAVE("Leave on time", "Set when you must be there. It rings when it's time to leave, worked out from where you are."),
}

/** One line of a checklist; doneAt is when it was ticked (0 = not yet). */
data class CheckItem(val text: String, val doneAt: Long = 0L) {
    val ticked: Boolean get() = doneAt > 0
}

/** How you travel, for Leave on time. Roads are planned without live traffic, so road times get some slack. */
enum class Travel(val label: String, val by: String) { WALK("Walk", "on foot"), BIKE("Bike", "by bike"), CAR("Car", "by car") }

/** One place on a multi-location task; doneAt is when you got there (0 = not yet). */
data class Stop(val name: String, val lat: Double, val lng: Double, val doneAt: Long = 0L) {
    val visited: Boolean get() = doneAt > 0
}

/** Built-in list sections; people can type their own too. */
val SECTIONS = listOf("MAIN", "OPTIONAL")

data class Reminder(
    val id: Long,
    val callerName: String = "Reminder",
    val message: String = "",
    val hour: Int = 9,
    val minute: Int = 0,
    val date: LocalDate = LocalDate.now(),
    val repeat: Repeat = Repeat.NONE,
    val retries: Int = 2,
    val retryGapMin: Int = 5,
    val enabled: Boolean = true,
    val photo: String? = null,
    /** Alert tone key (see AlertSounds). */
    val sound: String = AlertSounds.DEFAULT,
    // ---- mission fields ----
    val section: String = "OPTIONAL",
    /** The user's category id (null = none). */
    val catId: String? = null,
    // ---- who gave the task (a character); 0 / blank = my own task ----
    val giverId: Long = 0L,
    val giverName: String = "",
    val giverColor: Long = 0xFFFF4F9A,
    val urgent: Boolean = false,
    val trigger: Trigger = Trigger.TIME,
    val placeName: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val radiusM: Int = 200,
    val status: Status = Status.PENDING,
    /** When it was last marked done (repeating tasks stay pending and use this for "done today"). */
    val doneAt: Long = 0L,
    /** The task's own icon (a CatIcons key) and colour; null = taken from its category or place. */
    val icon: String? = null,
    val iconColor: Long? = null,
    val kind: TaskKind = TaskKind.NORMAL,
    /** Multi-location only. placeName/lat/lng above always point at the next stop to visit (see [withStops]). */
    val stops: List<Stop> = emptyList(),
    /** Checklist only. */
    val items: List<CheckItem> = emptyList(),
    // ---- Leave on time: date/hour/minute is when you must BE there ----
    val travel: Travel = Travel.BIKE,
    val readyMin: Int = 5,
    /** Last travel estimate, in minutes. */
    val travelMin: Int = 0,
    /** The arrival time (epoch ms) it has already rung for, so one trip rings once. */
    val leftFor: Long = 0L,
    // ---- repeating tasks: one "round" per day they ring on ----
    /** When this round was given up on (Skip, or "No" at the check-in). One-off tasks use it only to sort Completed. */
    val skippedAt: Long = 0L,
    /** When the current time / repeat was chosen: rounds from before that never existed, so they can't be late. */
    val since: Long = 0L,
    /** When it last rang at its own time (0 = not known), to notice a ring missed while the phone was off. */
    val rangAt: Long = 0L,
) {
    val isChecklist: Boolean get() = kind == TaskKind.CHECKLIST && items.isNotEmpty()
    val itemsDone: Int get() = items.count { it.ticked }
    val isLeave: Boolean get() = kind == TaskKind.LEAVE

    /** When to set off to arrive at [arrival]. */
    fun leaveAt(arrival: Long): Long = arrival - (travelMin + readyMin) * 60_000L

    /**
     * Being at the place only counts from the task's own time (today's, for repeating tasks): being home in the morning
     * must not complete "Go home at 4:30 PM". Leave on time counts from when it's time to leave; Time or arrival any time.
     */
    fun arrivalCounts(now: ZonedDateTime = ZonedDateTime.now()): Boolean {
        if (isClosed) return false
        val ms = now.toInstant().toEpochMilli()
        val day = roundOf(now)
        if (repeat != Repeat.NONE && closedOn(day)) return false // this round is already over
        if (isLeave) {
            if (recentTrip(ms) && dayOf(leftFor) == day) return true
            val arrival = nextAt(now) ?: return true
            return ms >= leaveAt(arrival)
        }
        if (repeat == Repeat.NONE) return trigger == Trigger.BOTH || ms >= dueOn(date)
        if (!ringsOn(day)) return false
        return trigger == Trigger.BOTH || (ms >= dueOn(day) && dueOn(day) >= since)
    }

    /** Whether a repeating task has a round on [day]. */
    fun ringsOn(day: LocalDate): Boolean = when (repeat) {
        Repeat.DAILY -> true
        Repeat.WEEKDAYS -> day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY
        Repeat.WEEKLY -> day.dayOfWeek == date.dayOfWeek
        Repeat.NONE -> false
    }

    /** The task's time on [day], in epoch ms. */
    fun dueOn(day: LocalDate): Long = ZonedDateTime.of(day, LocalTime.of(hour, minute), ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    private fun recentTrip(ms: Long) = leftFor != 0L && kotlin.math.abs(ms - leftFor) < 12 * 3_600_000L

    fun doneOn(day: LocalDate): Boolean = doneAt > 0 && dayOf(doneAt) == day &&
        // finishing on arrival can't have happened before the task's own time that day
        (trigger != Trigger.ARRIVE || isLeave || doneAt >= dueOn(day))
    fun skippedOn(day: LocalDate): Boolean = skippedAt > 0 && dayOf(skippedAt) == day
    fun closedOn(day: LocalDate): Boolean = doneOn(day) || skippedOn(day)

    /**
     * Which day's round something that happens at [now] belongs to: normally today's. Finishing an 11:30 PM task at
     * 12:10 AM still belongs to last night (up to 6 hours after its time), and a trip belongs to the day you arrive.
     */
    fun roundOf(now: ZonedDateTime = ZonedDateTime.now()): LocalDate {
        if (repeat == Repeat.NONE) return date
        val ms = now.toInstant().toEpochMilli()
        val today = now.toLocalDate()
        if (isLeave) {
            if (recentTrip(ms) && !closedOn(dayOf(leftFor))) return dayOf(leftFor)
            return nextAt(now)?.let { dayOf(it) } ?: today
        }
        val y = today.minusDays(1)
        val last = dueOn(y)
        return if (ringsOn(y) && !closedOn(y) && last >= since && ms < dueOn(today) && ms - last <= 6 * 3_600_000L) y else today
    }

    /** [ms] as the time stamp for the round on [day], so it counts for that day and not for the one it's written on. */
    private fun stampFor(day: LocalDate, ms: Long): Long {
        val start = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return ms.coerceIn(start + 1, end - 1)
    }

    /** This round finished at [at] (repeating tasks). */
    fun roundDone(at: Long): Reminder = stampFor(roundOf(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())), at).let { s ->
        if (s < doneAt) this else freshStops().copy(doneAt = s, skippedAt = if (skippedAt > 0 && dayOf(skippedAt) == dayOf(s)) 0L else skippedAt)
    }

    /** This round given up on at [at] (repeating tasks). */
    fun roundSkipped(at: Long): Reminder = stampFor(roundOf(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())), at).let { s ->
        if (s < skippedAt) this else freshStops().copy(skippedAt = s, doneAt = if (doneAt > 0 && dayOf(doneAt) == dayOf(s)) 0L else doneAt)
    }

    /** Whether the round that was on at [at] is already finished or skipped. */
    fun settledAt(at: Long): Boolean = if (repeat == Repeat.NONE) status != Status.PENDING else {
        val day = dayOf(at)
        // the question about last night's round may come after midnight
        val y = day.minusDays(1)
        closedOn(day) || (ringsOn(y) && closedOn(y) && at < dueOn(day) && at - dueOn(y) in 0..6 * 3_600_000L)
    }

    /** The ring this missed while the phone was off or the clock jumped (within a day), or null. */
    fun missedRing(now: Long): Long? {
        if (status != Status.PENDING || isLeave) return null
        val due = if (repeat == Repeat.NONE) dueOn(date).takeIf { enabled }
            // rangAt 0: never seen ringing by this version, so don't guess
            else dayOf(now).takeIf { ringsOn(it) && !closedOn(it) && rangAt > 0 }?.let { dueOn(it) }?.takeIf { it > rangAt && it >= since }
        return due?.takeIf { it <= now && now - it < 24 * 3_600_000L }
    }

    /** True when this rings at the same times as [o]. */
    fun sameTimes(o: Reminder) = hour == o.hour && minute == o.minute && repeat == o.repeat && date == o.date && isLeave == o.isLeave

    /** After an edit: a changed time starts afresh (today's round isn't done, and couldn't have been late). */
    fun retimed(old: Reminder?): Reminder = when {
        old == null -> copy(since = System.currentTimeMillis())
        sameTimes(old) -> this
        else -> copy(doneAt = 0L, skippedAt = 0L, rangAt = 0L, since = System.currentTimeMillis())
    }

    val isMulti: Boolean get() = kind == TaskKind.MULTI && stops.isNotEmpty()
    val stopsDone: Int get() = stops.count { it.visited }

    /** Sets the stops and points the task's place at the next one still to visit. */
    fun withStops(list: List<Stop>): Reminder {
        val next = list.firstOrNull { !it.visited } ?: list.lastOrNull()
        return copy(stops = list, placeName = next?.name, lat = next?.lat, lng = next?.lng)
    }

    /** All stops back to "not visited yet", all checklist items unticked. */
    fun freshStops(): Reminder = when (kind) {
        TaskKind.MULTI -> withStops(stops.map { it.copy(doneAt = 0L) })
        TaskKind.CHECKLIST -> copy(items = items.map { it.copy(doneAt = 0L) })
        else -> this
    }

    /** Drops whatever doesn't belong to the chosen kind (e.g. the place of a task switched back to Normal). */
    fun tidied(): Reminder = when (kind) {
        TaskKind.NORMAL -> copy(placeName = null, lat = null, lng = null, stops = emptyList(), items = emptyList(), trigger = Trigger.TIME)
        TaskKind.CHECKLIST -> (if (items.all { it.ticked }) freshStops() else this)
            .copy(placeName = null, lat = null, lng = null, stops = emptyList(), trigger = Trigger.TIME)
        TaskKind.PLACE -> copy(stops = emptyList(), items = emptyList())
        TaskKind.MULTI -> (if (stops.all { it.visited }) freshStops() else withStops(stops)).copy(items = emptyList(), trigger = Trigger.ARRIVE)
        TaskKind.LEAVE -> copy(stops = emptyList(), items = emptyList(), trigger = Trigger.ARRIVE, leftFor = 0L)
    }

    val title: String get() = callerName
    val cat: Category get() = CategoryStore.find(catId)
    val hasCat: Boolean get() = catId != null && cat.id.isNotEmpty()
    val isMine: Boolean get() = giverName.isBlank()
    val giverLabel: String get() = if (isMine) "Me" else giverName
    val giverInitials: String get() {
        val w = giverName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when { w.isEmpty() -> "ME"; w.size == 1 -> w[0].take(2).uppercase()
            else -> (w[0].take(1) + w[1].take(1)).uppercase() }
    }
    val hasPlace: Boolean get() = lat != null && lng != null
    val usesTime: Boolean get() = true
    val usesPlace: Boolean get() = trigger != Trigger.TIME && hasPlace

    /** Finished for the purposes of the list and counters (a repeating task: finished for today). */
    val isDone: Boolean get() = status == Status.DONE || (repeat != Repeat.NONE && doneOn(LocalDate.now()))
    /** Failed or skipped (a repeating task: for today). */
    val isFailed: Boolean get() = status == Status.FAILED || (repeat != Repeat.NONE && !isDone && skippedOn(LocalDate.now()))
    val isClosed: Boolean get() = isDone || isFailed

    /** Its time has passed without being done: a one-off's own time, or today's round of a repeating task. */
    fun isOverdue(now: Long = System.currentTimeMillis()): Boolean {
        if (status != Status.PENDING) return false
        if (repeat == Repeat.NONE) return dueOn(date) < now
        val today = dayOf(now)
        val due = dueOn(today)
        return ringsOn(today) && !closedOn(today) && due >= since && due < now
    }

    /** Two-letter badge like a contact's initials. */
    val initials: String get() {
        val w = callerName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it[0].isLetterOrDigit() }
        return when {
            w.isEmpty() -> "?"
            w.size == 1 -> w[0].take(2).uppercase()
            else -> (w[0].take(1) + w[1].take(1)).uppercase()
        }
    }

    /** Epoch millis of the next time this is due after [from] (rounds already done or skipped don't count), or null if never again. */
    fun nextAt(from: ZonedDateTime = ZonedDateTime.now()): Long? {
        val t = LocalTime.of(hour, minute)
        if (repeat == Repeat.NONE) {
            val at = ZonedDateTime.of(date, t, from.zone)
            return if (at.isAfter(from)) at.toInstant().toEpochMilli() else null
        }
        val start = from.toLocalDate()
        for (i in 0..8) {
            val day = start.plusDays(i.toLong())
            val at = ZonedDateTime.of(day, t, from.zone)
            if (!at.isAfter(from)) continue
            if (ringsOn(day) && !closedOn(day)) return at.toInstant().toEpochMilli()
        }
        return null
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("callerName", callerName).put("message", message)
        .put("hour", hour).put("minute", minute).put("date", date.toString())
        .put("repeat", repeat.name)
        .put("retries", retries).put("retryGapMin", retryGapMin).put("enabled", enabled)
        .put("photo", photo ?: "").put("sound", sound)
        .put("section", section).put("catId", catId ?: "").put("giverId", giverId).put("giverName", giverName)
        .put("giverColor", giverColor).put("urgent", urgent).put("trigger", trigger.name)
        .put("placeName", placeName ?: "").put("radiusM", radiusM).put("status", status.name).put("doneAt", doneAt)
        .put("icon", icon ?: "").apply { if (iconColor != null) put("iconColor", iconColor) }
        .apply { if (lat != null && lng != null) { put("lat", lat); put("lng", lng) } }
        .put("kind", kind.name)
        .put("items", JSONArray().also { a -> items.forEach { a.put(JSONObject().put("t", it.text).put("doneAt", it.doneAt)) } })
        .put("travel", travel.name).put("readyMin", readyMin).put("travelMin", travelMin).put("leftFor", leftFor)
        .put("skippedAt", skippedAt).put("since", since).put("rangAt", rangAt)
        .put("stops", JSONArray().also { a -> stops.forEach { s ->
            a.put(JSONObject().put("name", s.name).put("lat", s.lat).put("lng", s.lng).put("doneAt", s.doneAt)) } })

    companion object {
        fun fromJson(o: JSONObject) = Reminder(
            id = o.getLong("id"),
            callerName = o.optString("callerName", "Reminder"),
            message = o.optString("message", ""),
            hour = o.optInt("hour", 9),
            minute = o.optInt("minute", 0),
            date = runCatching { LocalDate.parse(o.optString("date")) }.getOrDefault(LocalDate.now()),
            repeat = runCatching { Repeat.valueOf(o.optString("repeat")) }.getOrDefault(Repeat.NONE),
            retries = o.optInt("retries", 2),
            retryGapMin = o.optInt("retryGapMin", 5),
            enabled = o.optBoolean("enabled", true),
            photo = o.optString("photo").ifBlank { null },
            sound = o.optString("sound", AlertSounds.DEFAULT).ifBlank { AlertSounds.DEFAULT },
            section = o.optString("section", "MAIN").ifBlank { "MAIN" },
            catId = o.optString("catId").ifBlank { null },
            giverId = o.optLong("giverId", 0L),
            giverName = o.optString("giverName", ""),
            giverColor = o.optLong("giverColor", 0xFFFF4F9A),
            urgent = o.optBoolean("urgent", false),
            trigger = runCatching { Trigger.valueOf(o.optString("trigger")) }.getOrDefault(Trigger.TIME),
            placeName = o.optString("placeName").ifBlank { null },
            lat = if (o.has("lat")) o.optDouble("lat") else null,
            lng = if (o.has("lng")) o.optDouble("lng") else null,
            radiusM = o.optInt("radiusM", 200),
            status = runCatching { Status.valueOf(o.optString("status")) }.getOrDefault(Status.PENDING),
            doneAt = o.optLong("doneAt", 0L),
            icon = o.optString("icon").ifBlank { null },
            iconColor = if (o.has("iconColor")) o.optLong("iconColor") else null,
            // tasks saved before kinds existed: a place means Location, otherwise Normal
            kind = runCatching { TaskKind.valueOf(o.optString("kind")) }
                .getOrDefault(if (o.has("lat")) TaskKind.PLACE else TaskKind.NORMAL),
            items = o.optJSONArray("items")?.let { a ->
                (0 until a.length()).map { i -> a.getJSONObject(i).let { CheckItem(it.optString("t"), it.optLong("doneAt", 0L)) } }
            } ?: emptyList(),
            travel = runCatching { Travel.valueOf(o.optString("travel")) }.getOrDefault(Travel.BIKE),
            readyMin = o.optInt("readyMin", 5),
            travelMin = o.optInt("travelMin", 0),
            leftFor = o.optLong("leftFor", 0L),
            skippedAt = o.optLong("skippedAt", 0L),
            since = o.optLong("since", o.getLong("id")), // a task's id is the moment it was made
            rangAt = o.optLong("rangAt", 0L),
            stops = o.optJSONArray("stops")?.let { a ->
                (0 until a.length()).map { i -> a.getJSONObject(i).let { s ->
                    Stop(s.optString("name"), s.getDouble("lat"), s.getDouble("lng"), s.optLong("doneAt", 0L)) } }
            } ?: emptyList(),
        )
    }
}

object ReminderStore {
    const val TEST_ID = 1L

    private val state = MutableStateFlow<List<Reminder>>(emptyList())
    private var loaded = false

    private fun file(c: Context) = File(c.filesDir, "reminders.json")
    private fun testFile(c: Context) = File(c.filesDir, "test_reminder.json")

    private fun read(c: Context): List<Reminder> = try {
        val a = JSONArray(file(c).readText())
        (0 until a.length()).map { Reminder.fromJson(a.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized
    fun flow(c: Context): StateFlow<List<Reminder>> {
        if (!loaded) { state.value = read(c.applicationContext); loaded = true }
        return state
    }

    @Synchronized
    fun all(c: Context): List<Reminder> = flow(c).value

    @Synchronized
    fun get(c: Context, id: Long): Reminder? =
        if (id == TEST_ID) runCatching { Reminder.fromJson(JSONObject(testFile(c).readText())) }.getOrNull()
        else all(c).find { it.id == id }

    @Synchronized
    fun save(c: Context, r: Reminder) {
        val list = all(c).filter { it.id != r.id } + r
        write(c, list)
    }

    @Synchronized
    fun delete(c: Context, id: Long) {
        all(c).find { it.id == id }?.let { r ->
            r.photo?.let { File(it).delete() }
        }
        write(c, all(c).filter { it.id != id })
    }

    @Synchronized
    fun setTest(c: Context, r: Reminder) {
        testFile(c).writeText(r.copy(id = TEST_ID).toJson().toString())
    }

    private fun write(c: Context, list: List<Reminder>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        val f = file(c)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(f)
        state.value = list
        Widgets.refresh(c)
    }
}
