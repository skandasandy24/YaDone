package com.missionremind.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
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
    TIME("Just ring", "Rings at its time. You tap Done yourself."),
    ARRIVE("When I get there", "Rings at its time, and is marked done by itself when you reach the place."),
    BOTH("Time or arrival", "Done at whichever comes first: reaching the place (no ring), or its time (it rings and counts as done)."),
}

enum class Status { PENDING, DONE, FAILED }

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
) {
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

    fun doneToday(now: LocalDate = LocalDate.now()): Boolean =
        doneAt > 0 && java.time.Instant.ofEpochMilli(doneAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == now

    /** Finished for the purposes of the list and counters. */
    val isDone: Boolean get() = status == Status.DONE || (repeat != Repeat.NONE && doneToday())
    val isFailed: Boolean get() = status == Status.FAILED

    /** A one-off timed task whose time has passed without being done. */
    fun isOverdue(now: Long = System.currentTimeMillis()): Boolean {
        if (status != Status.PENDING || repeat != Repeat.NONE || !usesTime) return false
        val at = ZonedDateTime.of(date, LocalTime.of(hour, minute), java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return at < now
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

    /** Epoch millis of the next time this reminder should ring after [from], or null if never again. */
    fun nextAt(from: ZonedDateTime = ZonedDateTime.now()): Long? {
        val t = LocalTime.of(hour, minute)
        if (repeat == Repeat.NONE) {
            val at = ZonedDateTime.of(date, t, from.zone)
            return if (at.isAfter(from)) at.toInstant().toEpochMilli() else null
        }
        val start = from.toLocalDate()
        for (i in 0..7) {
            val day = start.plusDays(i.toLong())
            val at = ZonedDateTime.of(day, t, from.zone)
            if (!at.isAfter(from)) continue
            val ok = when (repeat) {
                Repeat.DAILY -> true
                Repeat.WEEKDAYS -> day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY
                Repeat.WEEKLY -> day.dayOfWeek == date.dayOfWeek
                Repeat.NONE -> false
            }
            if (ok) return at.toInstant().toEpochMilli()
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
    }
}
