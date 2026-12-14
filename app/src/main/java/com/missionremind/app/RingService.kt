package com.missionremind.app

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

        fun ring(c: Context, id: Long, attempt: Int) {
            c.startForegroundService(
                Intent(c, RingService::class.java).setAction("ring")
                    .putExtra("id", id).putExtra("attempt", attempt)
            )
        }

        /** You reached a task's place and that completed it: stop any ring for it and say MISSION COMPLETE. */
        fun arrived(c: Context, r: Reminder) {
            if (CallState.ringing.value == r.id || CallState.inCall.value == r.id) send(c, "hangup")
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("task_done", "Completed on arrival", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, 6, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val text = "You reached ${r.placeName ?: "the place"}." + (if (r.message.isNotBlank()) " " + r.message else "")
            nm.notify((r.id % 100000).toInt() + 200000, Notification.Builder(c, "task_done")
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle("MISSION COMPLETE: ${r.title}")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setColor(0xFF5FE3B0.toInt())
                .setContentIntent(open).setAutoCancel(true).build())
            Sounds.sfx(c, Sounds.PASS)
        }

        fun send(c: Context, action: String, id: Long = -1) {
            runCatching {
                c.startService(Intent(c, RingService::class.java).setAction(action).putExtra("id", id))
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
            "answered" -> startCall()
            "hangup" -> finishRinging()
            "decline" -> finishRinging()
            "done", "skip" -> {
                val id = intent.getLongExtra("id", -1).takeIf { it != -1L } ?: currentId
                if (id != -1L) {
                    if (intent.action == "done") Missions.complete(this, id) else Missions.fail(this, id)
                    Sounds.sfx(this, if (intent.action == "done") Sounds.PASS else Sounds.FAIL)
                }
                finishRinging()
            }
            "snooze" -> {
                val id = intent.getLongExtra("id", -1).takeIf { it != -1L } ?: currentId
                if (id != -1L) Scheduler.snooze(this, id, 10)
                finishRinging()
            }
            else -> if (currentId == -1L) stopSelf()
        }
        return START_NOT_STICKY
    }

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
        stopSound()
        handler.removeCallbacksAndMessages(null)
        currentId = id
        this.attempt = attempt
        startForeground(NID, callNotification(r), ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        CallState.ringing.value = id
        startSound(r.sound)
        handler.postDelayed({ missed(r) }, RING_MS)
    }

    private fun missed(r: Reminder) {
        val willRetry = attempt < r.retries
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
        CallState.ringing.value = null
        if (r == null) { finishRinging(); return }
        CallState.inCall.value = r.id
        getSystemService(NotificationManager::class.java).notify(NID, ongoingNotification(r))
    }

    private fun finishRinging() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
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

    private fun act(action: String, id: Long, code: Int): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, RingService::class.java).setAction(action).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Game-styled card for the heads-up banner and the shade (Android still draws its own frame around it). */
    private fun taskViews(r: Reminder, big: Boolean): android.widget.RemoteViews {
        val v = android.widget.RemoteViews(packageName, if (big) R.layout.notif_task_big else R.layout.notif_task)
        v.setTextViewText(R.id.n_label, (if (r.usesPlace && !r.usesTime) "YOU HAVE ARRIVED" else "NEW TASK") + (if (r.isMine) "" else "  ·  FROM " + r.giverName.uppercase()))
        v.setTextViewText(R.id.n_title, r.title.uppercase())
        val sub = listOfNotNull(r.timeLabel().takeIf { r.usesTime }, r.placeName).joinToString("  ·  ")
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
            .addAction(Notification.Action.Builder(null, "✓ Done", act("done", r.id, 7)).build())
            .addAction(Notification.Action.Builder(null, "Snooze", act("snooze", r.id, 8)).build())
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
            .addAction(Notification.Action.Builder(null, "✓ Done", act("done", r.id, 9)).build())
            .addAction(
                // main missions can't be skipped: offer a snooze instead
                if (r.urgent) Notification.Action.Builder(null, "⏰ Snooze", act("snooze", r.id, 10)).build()
                else Notification.Action.Builder(null, "✕ Skip", act("skip", r.id, 10)).build()
            )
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
        nm.notify((r.id % 100000).toInt() + 10, n)
    }

    private fun startSound(sound: String?) {
        val audio = getSystemService(AudioManager::class.java)
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@RingService, AlertSounds.uri(this@RingService, sound))
                isLooping = true
                prepare()
                start()
            }
        }
        if (audio.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            vibrator = getSystemService(VibratorManager::class.java).defaultVibrator
            vibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 900, 700), 0),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_RINGTONE)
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
        handler.removeCallbacksAndMessages(null)
        stopSound()
        CallState.ringing.value = null
        CallState.inCall.value = null
        super.onDestroy()
    }
}
