package com.mohithjk.momoai.actions

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mohithjk.momoai.MainActivity
import com.mohithjk.momoai.MomoApp
import com.mohithjk.momoai.R
import com.mohithjk.momoai.assets.CatAnimState
import com.mohithjk.momoai.data.ReminderEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    const val EXTRA_REMINDER_ID = "reminder_id"
    const val EXTRA_REMINDER_TEXT = "reminder_text"

    fun parseDueMillis(input: String, nowMs: Long = System.currentTimeMillis()): Long {
        val s = input.trim().lowercase(Locale.ROOT)
        if (s.isBlank()) return nowMs + 5 * 60_000L

        // Bare number assumed seconds
        s.toLongOrNull()?.let { secs ->
            if (secs > 0) return nowMs + secs * 1000L
        }

        // Relative durations: "in 10 seconds", "5m", "1 hour 30 min"
        val relRegex = Regex("""(\d+(?:\.\d+)?)\s*(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h)\b""")
        var totalMs = 0.0
        var matchedRel = false
        for (m in relRegex.findAll(s)) {
            matchedRel = true
            val v = m.groupValues[1].toDoubleOrNull() ?: 0.0
            val u = m.groupValues[2]
            totalMs += when {
                u.startsWith("h") -> v * 3600_000.0
                u.startsWith("m") -> v * 60_000.0
                else -> v * 1000.0
            }
        }
        if (matchedRel && totalMs > 0) return nowMs + totalMs.toLong()

        // Clock time: "at 6:30 pm", "18:45", "7 pm"
        val clock = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""").find(s)
        if (clock != null && (clock.groupValues[2].isNotEmpty() || clock.groupValues[3].isNotEmpty())) {
            var hr = clock.groupValues[1].toIntOrNull() ?: 9
            val min = clock.groupValues[2].toIntOrNull() ?: 0
            val mer = clock.groupValues[3]
            if (mer == "pm" && hr < 12) hr += 12
            if (mer == "am" && hr == 12) hr = 0
            if (hr in 0..23 && min in 0..59) {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    set(Calendar.HOUR_OF_DAY, hr)
                    set(Calendar.MINUTE, min)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis <= nowMs) add(Calendar.DAY_OF_YEAR, 1)
                }
                return cal.timeInMillis
            }
        }

        return nowMs + 5 * 60_000L
    }

    fun schedule(context: Context, reminder: ReminderEntity) {
        val delayMs = (reminder.dueAtMillis - System.currentTimeMillis()).coerceAtLeast(1000L)

        // 1. AlarmManager exact/inexact trigger
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_ID, reminder.id)
            putExtra(EXTRA_REMINDER_TEXT, reminder.text)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reminder.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (am != null) {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.dueAtMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.dueAtMillis, pi)
            }
        }

        // 2. WorkManager backup for Doze resilience
        val data = Data.Builder()
            .putString(EXTRA_REMINDER_ID, reminder.id)
            .putString(EXTRA_REMINDER_TEXT, reminder.text)
            .build()
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("rem_${reminder.id}", ExistingWorkPolicy.REPLACE, req)
    }

    fun cancel(context: Context, reminderId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            reminderId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (am != null && pi != null) am.cancel(pi)
        WorkManager.getInstance(context).cancelUniqueWork("rem_$reminderId")
    }

    suspend fun fireReminder(context: Context, id: String, fallbackText: String) {
        val app = context.applicationContext as? MomoApp ?: return
        val container = app.container
        val existing = container.db.dao().getReminderById(id)
        if (existing != null && existing.done) return
        val text = existing?.text ?: fallbackText
        if (existing != null) {
            container.db.dao().markReminderDone(id)
        }

        // Post Android Notification
        val openIntent = PendingIntent.getActivity(
            context,
            id.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val notif = NotificationCompat.Builder(context, MomoApp.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_momo_tile)
            .setContentTitle("Momo Reminder")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        nm?.notify(id.hashCode(), notif)

        // Cat overlay pop-up & spoken TTS
        container.catController.setState(CatAnimState.SPEAKING)
        container.catController.showCaption("Reminder: $text", expand = true)
        container.voiceManager.speak("Reminder: $text")
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_ID) ?: return
        val text = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_TEXT) ?: "Reminder due!"
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderScheduler.fireReminder(context, id, text)
            } finally {
                pending.finish()
            }
        }
    }
}

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(ReminderScheduler.EXTRA_REMINDER_ID) ?: return Result.success()
        val text = inputData.getString(ReminderScheduler.EXTRA_REMINDER_TEXT) ?: "Reminder due!"
        ReminderScheduler.fireReminder(applicationContext, id, text)
        return Result.success()
    }
}
