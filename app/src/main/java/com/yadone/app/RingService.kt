package com.yadone.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow

/** Which reminder is ringing right now (null when nothing rings). Same process, so a plain flow works. */
object CallState {
    val ringing = MutableStateFlow<Long?>(null)
    /** Reminder whose call is answered and still on screen (null when no call is up). */
    val inCall = MutableStateFlow<Long?>(null)
}

class RingService : Service() {
    companion object {
        private const val CH_CALL = "task_alerts"
        private const val CH_MISSED = "missed_reminders"
        private const val NID = 4242
        private const val RING_MS = 45_000L

        /** The task making noise right now (-1 = none). Claimed as soon as a ring is asked for, before the service runs. */
        @Volatile private var loudId = -1L
        @Volatile private var loudAt = 0L
        private fun claim(id: Long) { loudId = id; loudAt = System.currentTimeMillis() }
        /** Another task than [id] is ringing. (A ring lasts 45 s; the limit is a safety net.) */
        fun busy(id: Long) = loudId != -1L && loudId != id && System.currentTimeMillis() - loudAt in 0..60_000L

        private fun missedNid(id: Long) = (id % 100000).toInt() + 10

        /** Takes down a task's leftover notifications: missed alert, unanswered check-in. */
        fun clearNotes(c: Context, id: Long) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.cancel(missedNid(id)); nm.cancel(askNid(id))
        }

        /** The task is finished or given up: nothing about it should ring or ask any more. */
        fun settled(c: Context, id: Long, ringOn: Boolean) {
            clearNotes(c, id)
            if (!ringOn && (loudId == id || CallState.ringing.value == id || CallState.inCall.value == id)) send(c, "hangup", id)
        }

        fun ring(c: Context, id: Long, attempt: Int) {
            claim(id)
            c.startForegroundService(
                Intent(c, RingService::class.java).setAction("ring")
                    .putExtra("id", id).putExtra("attempt", attempt)
            )
        }

        /** You reached a task's place and that completed it: stop any ring for it and say MISSION COMPLETE. */
        fun arrived(c: Context, r: Reminder) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("task_done", "Completed on arrival", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, 6, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val text = (if (r.isMulti) "You've been to all ${r.stops.size} places." else "You reached ${r.placeName ?: "the place"}.") + (if (r.message.isNotBlank()) " " + r.message else "")
            nm.notify((r.id % 100000).toInt() + 200000, Notification.Builder(c, "task_done")
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle("MISSION COMPLETE: ${r.title}")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setColor(0xFF5FE3B0.toInt())
                .setContentIntent(open).setAutoCancel(true).build())
            Sounds.sfx(c, Sounds.PASS)
        }

        /** One stop of a multi-location task reached, more to go ([r] already points at the next one). */
        fun stopReached(c: Context, r: Reminder, i: Int) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("task_done", "Completed on arrival", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, 6, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            nm.notify((r.id % 100000).toInt() + 200000, Notification.Builder(c, "task_done")
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle("${r.stopsDone} OF ${r.stops.size} PLACES: ${r.title}")
                .setContentText("You reached ${r.stops[i].name}. Next: ${r.placeName}.")
                .setColor(0xFF5FE3B0.toInt())
                .setContentIntent(open).setAutoCancel(true).build())
        }

        private const val CH_ASK = "task_checkin"
        fun askNid(id: Long) = (id % 100000).toInt() + 300000

        /** Check-in when the "time needed" is up: rings with the task's own tone and asks "Did you finish it?". */
        fun ask(c: Context, r: Reminder) {
            claim(r.id)
            c.startForegroundService(Intent(c, RingService::class.java).setAction("ask").putExtra("id", r.id))
        }

        /** The check-in notification: full-screen "Did you finish it?" with YES / NO buttons. */
        fun askNotification(c: Context, r: Reminder, at: Long, ringing: Boolean): Notification {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_ASK, "Task check-ins", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Asks whether a task got done when its time needed is up"
                setSound(null, null) // the task's own tone plays instead
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val code = (r.id % 100000).toInt() * 4
            val full = PendingIntent.getActivity(c, 300000 + code, CallActivity.askIntent(c, r.id, at), flags)
            fun answer(action: String, n: Int) = PendingIntent.getService(c, 300000 + code + n,
                Intent(c, RingService::class.java).setAction(action).putExtra("id", r.id).putExtra("at", at), flags)
            return Notification.Builder(c, CH_ASK)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle("Did you finish it?")
                .setContentText(r.title)
                .setColor(0xFFFF4F9A.toInt())
                .addAction(Notification.Action.Builder(null, "✓ Yes, done", answer("done", 1)).build())
                .addAction(Notification.Action.Builder(null, "✕ No", answer("skip", 2)).build())
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .apply {
                    // while it rings: the same banner as a task alert, staying up. A plain one shrinks away after
                    // a few seconds on Samsung and leaves the phone ringing with nothing to tap.
                    if (ringing) {
                        val v = android.widget.RemoteViews(c.packageName, R.layout.notif_task)
                        v.setTextViewText(R.id.n_label, "DID YOU FINISH IT?")
                        v.setTextViewText(R.id.n_title, r.title.uppercase())
                        v.setTextViewText(R.id.n_text, r.message.ifBlank { "Your time is up." })
                        v.setImageViewBitmap(R.id.n_icon, Photos.load(r.photo) ?: NotifArt.badge(c, r))
                        setStyle(Notification.DecoratedCustomViewStyle())
                        setCustomContentView(v); setCustomBigContentView(v); setCustomHeadsUpContentView(v)
                        setOngoing(true)
                    }
                }
                .build()
        }

        fun send(c: Context, action: String, id: Long = -1, at: Long = 0L) {
            runCatching {
                c.startService(Intent(c, RingService::class.java).setAction(action).putExtra("id", id).putExtra("at", at))
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var currentId = -1L
    private var attempt = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "ring" -> startRinging(intent.getLongExtra("id", -1), intent.getIntExtra("attempt", 0))
            "ask" -> startAsking(intent.getLongExtra("id", -1))
            // only for the task it was meant for: another one may have started ringing meanwhile
            "answered" -> if (mine(intent)) startCall()
            "hangup", "decline" -> if (mine(intent)) finishRinging() else if (currentId == -1L) stopSelf()
            "done", "skip" -> {
                val id = intent.getLongExtra("id", -1).takeIf { it != -1L } ?: currentId
                val r = ReminderStore.get(this, id)
                val at = intent.getLongExtra("at", 0L).takeIf { it > 0 } ?: System.currentTimeMillis()
                if (id == askingId) askingId = -1L // answered: no reminder left behind
                clearNotes(this, id)
                // an old question about a task that's already settled changes nothing
                if (r != null && r.status == Status.PENDING && !r.settledAt(at)) {
                    if (intent.action == "done") Missions.complete(this, id, at) else Missions.fail(this, id, at)
                    Sounds.sfx(this, if (intent.action == "done") Sounds.PASS else Sounds.FAIL)
                }
                if (id == currentId || currentId == -1L) finishRinging()
            }
            "snooze" -> {
                val id = intent.getLongExtra("id", -1).takeIf { it != -1L } ?: currentId
                if (id != -1L) Scheduler.snooze(this, id, 10)
                if (id == currentId || currentId == -1L) finishRinging()
            }
            else -> if (currentId == -1L) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun mine(i: Intent) = i.getLongExtra("id", -1).let { it == -1L || it == currentId }

    private fun startRinging(id: Long, attempt: Int) {
        val r = ReminderStore.get(this, id)
        createChannels()
        if (r == null) {
            // Must still call startForeground after startForegroundService, then stop.
            startForeground(NID, Notification.Builder(this, CH_CALL).setSmallIcon(R.drawable.ic_stat_call).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
            finishRinging()
            return
        }
        takeOver(id)
        this.attempt = attempt
        startForeground(NID, callNotification(r), ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        CallState.inCall.value = null
        CallState.ringing.value = id
        startSound(r.sound)
        handler.postDelayed({ missed(r) }, RING_MS)
    }

    /** Id of the task whose check-in is ringing (-1 when none). */
    private var askingId = -1L
    /** When that question was asked: the answer counts for that moment. */
    private var askingAt = 0L

    /** [id] is what rings now. A check-in still open for another task moves to the notifications. */
    private fun takeOver(id: Long) {
        stopSound()
        handler.removeCallbacksAndMessages(null)
        if (askingId != -1L && askingId != id) leaveQuestion()
        askingId = -1L
        currentId = id
        claim(id)
    }

    /** A check-in that wasn't answered stays as a notification you can still answer. */
    private fun leaveQuestion() {
        val id = askingId; askingId = -1L
        if (id == -1L) return
        ReminderStore.get(this, id)?.takeIf { it.status == Status.PENDING && !it.settledAt(askingAt) }?.let {
            getSystemService(NotificationManager::class.java).notify(askNid(id), askNotification(this, it, askingAt, ringing = false))
        }
    }

    private fun startAsking(id: Long) {
        val r = ReminderStore.get(this, id)
        createChannels()
        if (r == null) {
            startForeground(NID, Notification.Builder(this, CH_CALL).setSmallIcon(R.drawable.ic_stat_call).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
            finishRinging(); return
        }
        takeOver(id)
        askingId = id
        askingAt = System.currentTimeMillis()
        CallState.inCall.value = null
        startForeground(NID, askNotification(this, r, askingAt, ringing = true), ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        startSound(r.sound)
        // ring for a while, then go quiet but leave the question in the notifications
        handler.postDelayed({ finishRinging() }, RING_MS)
    }

    private fun missed(r: Reminder) {
        val now = ReminderStore.get(this, r.id) ?: r
        val willRetry = attempt < r.retries && (r.id == ReminderStore.TEST_ID || !now.isClosed)
        if (willRetry) {
            Scheduler.retry(this, r.id, attempt + 1, System.currentTimeMillis() + r.retryGapMin * 60_000L)
        }
        postMissed(r, willRetry)
        finishRinging()
    }

    /** Answered: stop ringing but stay in the foreground with an ongoing-call notification, like a real call. */
    private fun startCall() {
        val id = currentId.takeIf { it != -1L } ?: CallState.ringing.value
        val r = id?.let { ReminderStore.get(this, it) }
        handler.removeCallbacksAndMessages(null)
        stopSound()
        loudId = -1L
        CallState.ringing.value = null
        if (r == null) { finishRinging(); return }
        CallState.inCall.value = r.id
        getSystemService(NotificationManager::class.java).notify(NID, ongoingNotification(r))
    }

    private fun finishRinging() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        loudId = -1L
        leaveQuestion()
        currentId = -1L
        CallState.ringing.value = null
        CallState.inCall.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val call = NotificationChannel(CH_CALL, "Task alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Full-screen alerts when a task is due"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val missed = NotificationChannel(CH_MISSED, "Missed tasks", NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannels(listOf(call, missed))
    }

    /** Opens the alert with the "time needed" picker up. */
    private fun askPick(id: Long, code: Int): PendingIntent = PendingIntent.getActivity(
        this, code, CallActivity.intent(this, id, true).putExtra("pick", true),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun act(action: String, id: Long, code: Int): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, RingService::class.java).setAction(action).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Game-styled card for the heads-up banner and the shade (Android still draws its own frame around it). */
    private fun taskViews(r: Reminder, big: Boolean): android.widget.RemoteViews {
        val v = android.widget.RemoteViews(packageName, if (big) R.layout.notif_task_big else R.layout.notif_task)
        v.setTextViewText(R.id.n_label, (if (r.isLeave) "TIME TO LEAVE" else "NEW TASK") + (if (r.isMine) "" else "  ·  FROM " + r.giverName.uppercase()))
        v.setTextViewText(R.id.n_title, r.title.uppercase())
        val sub = listOfNotNull(r.timeLabel().takeIf { r.usesTime }, when {
            r.isMulti -> "${r.stops.size} places, next: ${r.placeName}"
            r.isChecklist -> "${r.itemsDone} of ${r.items.size} ticked"
            else -> r.placeName
        }).joinToString("  ·  ")
        v.setTextViewText(R.id.n_text, if (big) r.message.ifBlank { sub } else sub.ifBlank { r.message })
        if (big) v.setTextViewText(R.id.n_sub, sub)
        val bmp = Photos.load(r.photo) ?: NotifArt.badge(this, r)
        v.setImageViewBitmap(R.id.n_icon, bmp)
        return v
    }

    private fun callNotification(r: Reminder): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val full = PendingIntent.getActivity(this, 1, CallActivity.intent(this, r.id, false), flags)
        val answer = PendingIntent.getActivity(this, 2, CallActivity.intent(this, r.id, true), flags)
        return Notification.Builder(this, CH_CALL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(r.title)
            .setContentText(r.message.take(120).ifBlank { "Task time" })
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(taskViews(r, false))
            .setCustomBigContentView(taskViews(r, true))
            .setCustomHeadsUpContentView(taskViews(r, false))
            .setColor(0xFFFF4F9A.toInt())
            .addAction(Notification.Action.Builder(null, "Silence", answer).build())
            // no Done straight away: you choose when to be asked whether it got done
            .apply { if (!r.usesPlace) addAction(Notification.Action.Builder(null, "⏱ Time needed", askPick(r.id, 7)).build()) }
            // Time or arrival has already counted as done by ringing: nothing to snooze
            .apply { if (r.trigger != Trigger.BOTH) addAction(Notification.Action.Builder(null, "Snooze", act("snooze", r.id, 8)).build()) }
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .build()
    }

    private fun person(r: Reminder): Person =
        Person.Builder().setName(r.callerName.ifBlank { "Reminder" }).setImportant(true)
            .apply { Photos.load(r.photo)?.let { setIcon(android.graphics.drawable.Icon.createWithBitmap(it)) } }
            .build()

    private fun ongoingNotification(r: Reminder): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 5, CallActivity.intent(this, r.id, false), flags)
        return Notification.Builder(this, CH_CALL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(r.title)
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(taskViews(r, false))
            .setColor(0xFFFF4F9A.toInt())
            .apply { if (!r.usesPlace) addAction(Notification.Action.Builder(null, "⏱ Time needed", askPick(r.id, 9)).build()) }
            .apply {
                // main missions can't be skipped: offer a snooze instead. Time or arrival is already done.
                if (r.trigger != Trigger.BOTH) addAction(
                    if (r.urgent) Notification.Action.Builder(null, "⏰ Snooze", act("snooze", r.id, 10)).build()
                    else Notification.Action.Builder(null, "✕ Skip", act("skip", r.id, 10)).build())
            }
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun postMissed(r: Reminder, willRetry: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        val open = PendingIntent.getActivity(
            this, 4, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (willRetry) "Alerting again in ${r.retryGapMin} min. ${r.message}" else r.message
        val n = Notification.Builder(this, CH_MISSED)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle("Missed task: ${r.callerName}")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(missedNid(r.id), n)
    }

    private fun startSound(sound: String?) {
        val audio = getSystemService(AudioManager::class.java)
        AlertPrefs.load(this)
        val bypass = AlertPrefs.bypassSilent
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        // alarm channel plays through silent mode; ringtone channel follows it
                        .setUsage(if (bypass) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@RingService, AlertSounds.uri(this@RingService, sound))
                isLooping = true
                prepare()
                start()
            }
        }
        if (bypass || audio.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            vibrator = getSystemService(VibratorManager::class.java).defaultVibrator
            vibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 900, 700), 0),
                VibrationAttributes.createForUsage(if (bypass) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_RINGTONE)
            )
        }
    }

    private fun stopSound() {
        runCatching { player?.stop() }
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    override fun onDestroy() {
        loudId = -1L
        handler.removeCallbacksAndMessages(null)
        stopSound()
        CallState.ringing.value = null
        CallState.inCall.value = null
        super.onDestroy()
    }
}
