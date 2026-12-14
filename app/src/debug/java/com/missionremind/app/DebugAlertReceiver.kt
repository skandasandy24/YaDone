package com.missionremind.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Debug-only: schedules the saved test alert (or a sample task) a few seconds from now. */
class DebugAlertReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (ReminderStore.get(c, ReminderStore.TEST_ID) == null) {
            ReminderStore.setTest(c, Reminder(id = ReminderStore.TEST_ID, callerName = "Test task"))
        }
        Scheduler.testIn(c, i.getIntExtra("sec", 3))
    }
}
