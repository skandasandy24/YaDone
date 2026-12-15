package com.yadone.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Instant
import java.time.ZoneId

object Scheduler {
    private const val SLOT_SNOOZE = 9

    private fun alarmIntent(c: Context, id: Long, attempt: Int, slot: Int, primary: Boolean, arrival: Long = 0L): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java)
            .putExtra("id", id).putExtra("attempt", attempt).putExtra("primary", primary).putExtra("arrival", arrival)
        val code = (id % 1_000_000).toInt() * 10 + slot
        return PendingIntent.getBroadcast(
            c, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun canExact(c: Context): Boolean =
        c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun at(c: Context, id: Long, attempt: Int, slot: Int, whenMs: Long, primary: Boolean) =
        setAlarm(c, alarmIntent(c, id, attempt, slot, primary), whenMs)

    /** "Time needed": the check-in alarm that asks whether the task got done. Own action, so it never clashes with rings. */
    private fun askIntent(c: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        c, (id % 1_000_000).toInt() * 10, Intent(c, AlarmReceiver::class.java).setAction(ACTION_ASK).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    const val ACTION_ASK = "com.yadone.app.ASK"

    fun askIn(c: Context, id: Long, delayMs: Long) {
        dropLater(c, id) // you've started: no more snooze or repeat alerts for it
        askAt(c, id, System.currentTimeMillis() + delayMs)
    }

    fun askAt(c: Context, id: Long, at: Long) {
        AskLater.set(c, id, at)
        setAlarm(c, askIntent(c, id), at)
    }

    fun cancelAsk(c: Context, id: Long) {
        c.getSystemService(AlarmManager::class.java).cancel(askIntent(c, id))
        AskLater.clear(c, id)
    }

    const val ACTION_LEAVE = "com.yadone.app.LEAVE"

    private fun leaveIntent(c: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        c, (id % 1_000_000).toInt() * 10, Intent(c, AlarmReceiver::class.java).setAction(ACTION_LEAVE).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** The arrival time this Leave on time task still has to ring for, or null. */
    fun nextTrip(r: Reminder): Long? {
        val a = r.nextAt() ?: return null
        if (a != r.leftFor) return a
        return if (r.repeat == Repeat.NONE) null else r.nextAt(Instant.ofEpochMilli(a).atZone(ZoneId.systemDefault()))
    }

    /**
     * Leave on time: ring at (arrival - travel - getting ready) as estimated now, and look at the trip again halfway
     * there, then halfway again, so the estimate is fresh when it matters. If a check fails, the ring still stands.
     */
    private fun scheduleLeave(c: Context, r: Reminder) {
        val arrival = nextTrip(r) ?: return
        val now = System.currentTimeMillis()
        val leave = maxOf(r.leaveAt(arrival), now + 3_000)
        setAlarm(c, alarmIntent(c, r.id, 0, 0, true, arrival), leave)
        if (leave - now > 2 * 60_000L) {
            val am = c.getSystemService(AlarmManager::class.java)
            val check = now + (leave - now) / 2
            if (canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, check, leaveIntent(c, r.id))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, check, leaveIntent(c, r.id))
        }
    }

    private fun setAlarm(c: Context, pi: PendingIntent, whenMs: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        if (canExact(c)) {
            val show = PendingIntent.getActivity(
                c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(whenMs, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
        }
    }

    /**
     * Schedule the next regular ring of [r], replacing any pending one. Snoozes, repeat alerts and check-ins still
     * waiting are dropped too, unless [keepWaiting] (its time didn't change).
     */
    fun schedule(c: Context, r: Reminder, keepWaiting: Boolean = false) {
        if (keepWaiting) {
            val am = c.getSystemService(AlarmManager::class.java)
            am.cancel(alarmIntent(c, r.id, 0, 0, false)); am.cancel(leaveIntent(c, r.id))
        } else cancel(c, r.id)
        if (!r.enabled || !r.usesTime || r.status != Status.PENDING) return
        if (r.isLeave) { scheduleLeave(c, r); return }
        val next = r.nextAt() ?: return
        at(c, r.id, 0, 0, next, primary = true)
    }

    fun retry(c: Context, id: Long, attempt: Int, whenMs: Long) = later(c, id, attempt, attempt.coerceIn(1, 8), whenMs)

    fun snooze(c: Context, id: Long, minutes: Int) =
        later(c, id, 0, SLOT_SNOOZE, System.currentTimeMillis() + minutes * 60_000L)

    /** A snooze or a repeat alert. Only one waits at a time, and it's written down so a restart of the phone can't lose it. */
    private fun later(c: Context, id: Long, attempt: Int, slot: Int, whenMs: Long) {
        dropLater(c, id)
        AskLater.setRing(c, id, whenMs, attempt)
        at(c, id, attempt, slot, whenMs, primary = false)
    }

    private fun dropLater(c: Context, id: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        for (slot in 1..9) am.cancel(alarmIntent(c, id, 0, slot, false))
        AskLater.clearRing(c, id)
    }

    /** Another task is ringing right now: try this alarm again when that's over. */
    fun postpone(c: Context, id: Long, attempt: Int, primary: Boolean, arrival: Long) {
        val slot = if (primary) 0 else SLOT_SNOOZE
        setAlarm(c, alarmIntent(c, id, attempt, slot, primary, arrival), System.currentTimeMillis() + BUSY_WAIT_MS)
    }
    const val BUSY_WAIT_MS = 50_000L

    fun testIn(c: Context, seconds: Int) =
        at(c, ReminderStore.TEST_ID, 0, 0, System.currentTimeMillis() + seconds * 1000L, primary = false)

    fun cancel(c: Context, id: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(alarmIntent(c, id, 0, 0, false))
        am.cancel(leaveIntent(c, id))
        dropLater(c, id)
        cancelAsk(c, id)
    }

    /**
     * Sets every alarm again (restart, app update, clock change). Anything that should have rung in the meantime
     * rings now; snoozes, repeat alerts and check-ins carry on where they were.
     */
    fun rescheduleAll(c: Context) {
        val now = System.currentTimeMillis()
        ReminderStore.all(c).forEach { r ->
            schedule(c, r, keepWaiting = true)
            if (r.isClosed) return@forEach
            val missed = r.missedRing(now)
            if (missed != null) { at(c, r.id, 0, 0, now + 5_000, primary = true); return@forEach }
            AskLater.ring(c, r.id)?.let { (t, attempt) ->
                at(c, r.id, attempt, if (attempt == 0) SLOT_SNOOZE else attempt.coerceIn(1, 8), maxOf(t, now + 5_000), primary = false)
            }
            AskLater.raw(c, r.id)?.let { t -> setAlarm(c, askIntent(c, r.id), maxOf(t, now + 5_000)) }
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1)
        val test = id == ReminderStore.TEST_ID
        if (i.action == Scheduler.ACTION_LEAVE) {
            val wait = goAsync()
            Leave.refresh(c, id) { wait.finish() }
            return
        }
        val r = ReminderStore.get(c, id) ?: return
        if (i.action == Scheduler.ACTION_ASK) {
            // check-in time: ask whether it got done (unless it already finished another way)
            if (r.status != Status.PENDING || (!test && r.isClosed)) { AskLater.clear(c, id); return }
            if (RingService.busy(id)) { Scheduler.askAt(c, id, System.currentTimeMillis() + Scheduler.BUSY_WAIT_MS); return }
            AskLater.clear(c, id)
            RingService.ask(c, r)
            return
        }
        val attempt = i.getIntExtra("attempt", 0)
        val primary = i.getBooleanExtra("primary", false)
        val arrival = i.getLongExtra("arrival", 0L)
        if (!test && (r.status != Status.PENDING || (!primary && r.isClosed))) return
        // two tasks at the same minute: they ring one after the other
        if (RingService.busy(id)) { Scheduler.postpone(c, id, attempt, primary, arrival); return }
        if (!primary && !test) AskLater.clearRing(c, id)
        if (primary && !test) {
            val now = System.currentTimeMillis()
            val day = if (r.isLeave && arrival > 0) java.time.Instant.ofEpochMilli(arrival).atZone(ZoneId.systemDefault()).toLocalDate()
                else java.time.LocalDate.now()
            var n = r.copy(rangAt = now, leftFor = if (r.isLeave) arrival else r.leftFor)
            if (r.repeat == Repeat.NONE) n = n.copy(enabled = false)
            else if (r.closedOn(day)) { Scheduler.schedule(c, n); return } // already done (or skipped) for this round: no ring
            else {
                // a new round: forget stops visited and items ticked on earlier days
                val today = java.time.LocalDate.now()
                fun old(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate() != today
                if (n.isMulti) n = n.withStops(n.stops.map { if (old(it.doneAt)) it.copy(doneAt = 0L) else it })
                if (n.isChecklist) n = n.copy(items = n.items.map { if (old(it.doneAt)) it.copy(doneAt = 0L) else it })
            }
            ReminderStore.save(c, n)
            Scheduler.schedule(c, n)
            RingService.clearNotes(c, id) // an unanswered question from the last round
            // its time has come: from now on being there counts, also if you already are
            if (n.usesPlace) Geo.sync(c)
        }
        RingService.ring(c, id, attempt)
        // Time or arrival: the time came first, so ringing completes it.
        if (primary && !test && r.trigger == Trigger.BOTH) Missions.complete(c, id, ringOn = true)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Scheduler.rescheduleAll(c)
        Geo.sync(c)
        Widgets.refresh(c)
    }
}
