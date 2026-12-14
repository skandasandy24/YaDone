package com.yadone.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

object Scheduler {
    private const val SLOT_SNOOZE = 9

    private fun alarmIntent(c: Context, id: Long, attempt: Int, slot: Int, primary: Boolean): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java)
            .putExtra("id", id).putExtra("attempt", attempt).putExtra("primary", primary)
        val code = (id % 1_000_000).toInt() * 10 + slot
        return PendingIntent.getBroadcast(
            c, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun canExact(c: Context): Boolean =
        c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun at(c: Context, id: Long, attempt: Int, slot: Int, whenMs: Long, primary: Boolean) =
        setAlarm(c, alarmIntent(c, id, attempt, slot, primary), whenMs)

    /** "Ask me later": the check-in alarm that asks whether the task got done. Own action, so it never clashes with rings. */
    private fun askIntent(c: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        c, (id % 1_000_000).toInt() * 10, Intent(c, AlarmReceiver::class.java).setAction(ACTION_ASK).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    const val ACTION_ASK = "com.yadone.app.ASK"

    fun askIn(c: Context, id: Long, delayMs: Long) {
        val at = System.currentTimeMillis() + delayMs
        AskLater.set(c, id, at)
        setAlarm(c, askIntent(c, id), at)
    }

    fun cancelAsk(c: Context, id: Long) {
        c.getSystemService(AlarmManager::class.java).cancel(askIntent(c, id))
        AskLater.clear(c, id)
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

    /** Schedule the next regular ring of [r], replacing any pending one. */
    fun schedule(c: Context, r: Reminder) {
        cancel(c, r.id)
        if (!r.enabled || !r.usesTime || r.status != Status.PENDING) return
        val next = r.nextAt() ?: return
        at(c, r.id, 0, 0, next, primary = true)
    }

    fun retry(c: Context, id: Long, attempt: Int, whenMs: Long) =
        at(c, id, attempt, attempt.coerceIn(1, 8), whenMs, primary = false)

    fun snooze(c: Context, id: Long, minutes: Int) =
        at(c, id, 0, SLOT_SNOOZE, System.currentTimeMillis() + minutes * 60_000L, primary = false)

    fun testIn(c: Context, seconds: Int) =
        at(c, ReminderStore.TEST_ID, 0, 0, System.currentTimeMillis() + seconds * 1000L, primary = false)

    fun cancel(c: Context, id: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        for (slot in 0..9) am.cancel(alarmIntent(c, id, 0, slot, false))
        cancelAsk(c, id)
    }

    fun rescheduleAll(c: Context) = ReminderStore.all(c).forEach { schedule(c, it) }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1)
        if (i.action == Scheduler.ACTION_ASK) {
            // check-in time: ask whether it got done (unless it already finished another way)
            AskLater.clear(c, id)
            val r = ReminderStore.get(c, id) ?: return
            if (r.status == Status.PENDING && !r.isDone) RingService.ask(c, r)
            return
        }
        val attempt = i.getIntExtra("attempt", 0)
        val primary = i.getBooleanExtra("primary", false)
        val r = ReminderStore.get(c, id) ?: return
        if (id != ReminderStore.TEST_ID && (r.status != Status.PENDING || (!primary && r.isDone))) return
        if (primary && id != ReminderStore.TEST_ID) {
            if (r.repeat == Repeat.NONE) ReminderStore.save(c, r.copy(enabled = false))
            else Scheduler.schedule(c, r)
        }
        RingService.ring(c, id, attempt)
        // Time or arrival: the time came first, so ringing completes it.
        if (primary && id != ReminderStore.TEST_ID && r.trigger == Trigger.BOTH) Missions.complete(c, id)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Scheduler.rescheduleAll(c)
        Geo.sync(c)
    }
}
