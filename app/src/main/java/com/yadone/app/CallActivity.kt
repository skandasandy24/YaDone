package com.yadone.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Full-screen task alert, shown over the lock screen when a task is due or its place is reached. */
class CallActivity : ComponentActivity() {
    companion object {
        fun intent(c: Context, id: Long, answer: Boolean): Intent =
            Intent(c, CallActivity::class.java)
                .putExtra("id", id).putExtra("answer", answer)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

        /** The "Did you finish it?" check-in for a task. */
        fun askIntent(c: Context, id: Long, at: Long): Intent = intent(c, id, false).putExtra("ask", true).putExtra("at", at)
    }

    private var asking = false
    private var switching = false
    private val reminderId: Long get() = if (::reminder.isInitialized) reminder.id else -1L
    private var picking by mutableStateOf(false)

    private var ringing by mutableStateOf(true)
    private var result by mutableStateOf<Boolean?>(null)
    private lateinit var reminder: Reminder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CategoryStore.all(this); GiverStore.all(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        val id = intent.getLongExtra("id", -1)
        reminder = ReminderStore.get(this, id) ?: run { finish(); return }

        // Ring timed out (missed) while this screen is up: close it.
        lifecycleScope.launch {
            var seen = false
            CallState.ringing.collect { r ->
                if (r != null) seen = true
                else if (seen && ringing && result == null) finish()
            }
        }

        asking = intent.getBooleanExtra("ask", false)
        // an old question about something already settled: nothing to ask
        if (asking && reminder.settledAt(intent.getLongExtra("at", System.currentTimeMillis()))) { finish(); return }
        // finished some other way while this is up (you got there, or ticked it off in the app): close it
        if (reminder.id != ReminderStore.TEST_ID && !reminder.isClosed && reminder.trigger != Trigger.BOTH) lifecycleScope.launch {
            ReminderStore.flow(this@CallActivity).collect { all ->
                val now = all.find { it.id == reminder.id }
                if (result == null && (now == null || now.isClosed)) finish()
            }
        }
        if (asking) ringing = false
        else if (intent.getBooleanExtra("answer", false)) silence()
        picking = intent.getBooleanExtra("pick", false)

        DayNight.load(this)
        setContent {
            AppTheme(darkBars = true) {
                if (asking) CheckInScreen(reminder, onYes = { end(true) }, onNo = { end(false) })
                else AlertScreen(reminder, ringing, onSilence = ::silence, onAskLater = ::askLater, onSnooze = ::snooze,
                    onSkip = { end(false) }, onGo = ::route, picking = picking, onPicking = { picking = it },
                    onAllTicked = { end(true) })
                result?.let { ok -> ResultBanner(ok, reminder.title, null) { finish() } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // another task, or the check-in after the alert: start over with that one
        if (intent.getLongExtra("id", -1) != reminderId || intent.getBooleanExtra("ask", false) != asking) {
            setIntent(intent); switching = true; recreate(); return
        }
        if (intent.getBooleanExtra("answer", false)) silence()
        if (intent.getBooleanExtra("pick", false)) picking = true
    }

    /** Stop the alert and come back at the chosen time to ask whether it got done. */
    private fun askLater(delayMs: Long) {
        RingService.send(this, "hangup", reminder.id)
        Scheduler.askIn(this, reminder.id, delayMs)
        Toast.makeText(this, "Go! I'll check in at ${AskLater.label(System.currentTimeMillis() + delayMs)}", Toast.LENGTH_LONG).show()
        result = null
        finish()
    }

    /** Stops the sound but keeps the task up (and an ongoing notification) until it's dealt with. */
    private fun silence() {
        if (ringing) { ringing = false; RingService.send(this, "answered", reminder.id) }
    }

    /** Set destination: stop the alert and show the route on the app's own map (unlocking first if needed). */
    private fun route() {
        silence()
        val go = {
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, reminder.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
        }
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (km.isKeyguardLocked) km.requestDismissKeyguard(this, object : android.app.KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { go() }
        }) else go()
    }

    private fun snooze() {
        if (ringing) RingService.send(this, "snooze", reminder.id) else { Scheduler.snooze(this, reminder.id, 10); RingService.send(this, "hangup", reminder.id) }
        Toast.makeText(this, "Snoozed: I'll alert you again in 10 minutes", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun end(ok: Boolean) {
        if (result != null) return
        val at = intent.getLongExtra("at", 0L).takeIf { asking && it > 0 } ?: System.currentTimeMillis()
        result = ok // first, so the closing above doesn't take the banner away
        // the service takes down the check-in, its notification and the sound
        RingService.send(this, if (asking) (if (ok) "done" else "skip") else "hangup", reminder.id, at)
        if (!asking) {
            if (ok) Missions.complete(this, reminder.id) else Missions.fail(this, reminder.id)
            Sounds.sfx(this, if (ok) Sounds.PASS else Sounds.FAIL)
        }
        lifecycleScope.launch { delay(4000); if (!isFinishing) finish() }
    }

    override fun onDestroy() {
        if (result == null && !ringing && !asking && isFinishing && !switching) RingService.send(this, "hangup", reminderId)
        super.onDestroy()
    }
}
