package com.example.runtracker.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.runtracker.alarm.AlarmScheduler

/**
 * Schedules end-of-phase notifications for countdown and interval timers,
 * so they still alert when the app is in the background.
 */
object TimerScheduler {
    const val EXTRA_INDEX = "timer_index"
    const val EXTRA_TITLE = "timer_title"
    const val EXTRA_TEXT = "timer_text"
    private const val BASE_CODE = 9000
    private const val MAX_EVENTS = 200

    /** [boundaries] are (triggerEpochMs, title, text) for each phase end. Replaces earlier schedule. */
    fun schedule(context: Context, boundaries: List<Triple<Long, String, String>>) {
        cancel(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        boundaries.take(MAX_EVENTS).forEachIndexed { i, (at, title, text) ->
            val intent = Intent(context, TimerReceiver::class.java)
                .putExtra(EXTRA_INDEX, i)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text)
            val pi = PendingIntent.getBroadcast(
                context, BASE_CODE + i, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            if (AlarmScheduler.canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, pi)
            }
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        for (i in 0 until MAX_EVENTS) {
            val pi = PendingIntent.getBroadcast(
                context, BASE_CODE + i, Intent(context, TimerReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: continue
            am.cancel(pi)
            pi.cancel()
        }
    }
}
