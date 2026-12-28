package com.example.runtracker.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.runtracker.core.decodeDays
import com.example.runtracker.core.nextAlarmTrigger
import com.example.runtracker.core.snoozeTrigger
import com.example.runtracker.data.AlarmEntity

/** Schedules alarm broadcasts with AlarmManager. Exact when the system allows it. */
object AlarmScheduler {
    const val EXTRA_ID = "alarm_id"
    const val ACTION_RING = "com.example.runtracker.action.RING"
    const val ACTION_RING_SNOOZED = "com.example.runtracker.action.RING_SNOOZED"
    const val ACTION_SNOOZE = "com.example.runtracker.action.SNOOZE"
    const val ACTION_DISMISS = "com.example.runtracker.action.DISMISS"

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    private fun pending(context: Context, id: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, AlarmReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Returns the next trigger time, or null if the alarm is disabled or has no future time. */
    fun schedule(context: Context, alarm: AlarmEntity, nowMs: Long = System.currentTimeMillis()): Long? {
        cancel(context, alarm.id)
        if (!alarm.enabled) return null
        val trigger = nextAlarmTrigger(alarm.hour, alarm.minute, decodeDays(alarm.daysMask), nowMs) ?: return null
        setAt(context, alarm.id, trigger, ACTION_RING)
        return trigger
    }

    fun scheduleSnooze(context: Context, alarm: AlarmEntity, nowMs: Long = System.currentTimeMillis()): Long {
        val trigger = snoozeTrigger(nowMs, alarm.snoozeMin)
        setAt(context, alarm.id, trigger, ACTION_RING_SNOOZED)
        return trigger
    }

    fun cancel(context: Context, id: Int) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pending(context, id, ACTION_RING))
        am.cancel(pending(context, id, ACTION_RING_SNOOZED))
    }

    private fun setAt(context: Context, id: Int, trigger: Long, action: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, id, action)
        if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        } else {
            // Without exact permission the alarm may be a few minutes late. The UI says so.
            am.setWindow(AlarmManager.RTC_WAKEUP, trigger, 5 * 60_000L, pi)
        }
    }
}
