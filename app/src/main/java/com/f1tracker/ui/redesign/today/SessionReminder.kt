package com.f1tracker.ui.redesign.today

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.f1tracker.R

/**
 * Local reminders that fire 15 minutes before a session starts.
 *
 * Alarms use [AlarmManager.setAndAllowWhileIdle], so delivery may be deferred by a few minutes in
 * Doze. Scheduled reminders are recorded in shared preferences so the Today card can show their
 * state; the record is cleared when the reminder fires or is cancelled.
 */
object SessionReminders {

    /** Lead time between the reminder and the session start. */
    const val LEAD_TIME_MS: Long = 15L * 60 * 1000

    /** Channel of the "Major Updates" category used by push notifications. */
    internal const val CHANNEL_ID = "f1_major"
    private const val CHANNEL_NAME = "Major Updates"
    private const val PREFS = "session_reminders"

    internal const val EXTRA_ID = "reminder_id"
    internal const val EXTRA_TITLE = "reminder_title"
    internal const val EXTRA_TEXT = "reminder_text"

    /** Result of a scheduling request. */
    enum class Outcome { Scheduled, TooLate }

    /** True when the app may post notifications. */
    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** True when a reminder with [id] is pending. */
    fun isScheduled(context: Context, id: String): Boolean {
        val at = prefs(context).getLong(id, 0L)
        return at > System.currentTimeMillis()
    }

    /** Schedules a reminder [LEAD_TIME_MS] before [sessionStartMs]. */
    fun schedule(context: Context, id: String, title: String, text: String, sessionStartMs: Long): Outcome {
        val triggerAt = sessionStartMs - LEAD_TIME_MS
        if (triggerAt <= System.currentTimeMillis()) return Outcome.TooLate
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context, id, title, text))
        prefs(context).edit().putLong(id, triggerAt).apply()
        return Outcome.Scheduled
    }

    /** Cancels the reminder with [id], if any. */
    fun cancel(context: Context, id: String) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarms.cancel(pendingIntent(context, id, "", ""))
        prefs(context).edit().remove(id).apply()
    }

    internal fun clear(context: Context, id: String) {
        prefs(context).edit().remove(id).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun pendingIntent(context: Context, id: String, title: String, text: String): PendingIntent {
        val intent = Intent(context, SessionReminderReceiver::class.java)
            .setAction("com.f1tracker.SESSION_REMINDER.$id")
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_TEXT, text)
        return PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Creates the channel with the same settings as the push notification service, if missing. */
    internal fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val sound = Uri.parse("android.resource://" + context.packageName + "/" + R.raw.notification_sound)
        val attributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(sound, attributes)
            enableLights(true)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }
}

/** Posts the session reminder scheduled by [SessionReminders]. */
class SessionReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(SessionReminders.EXTRA_ID) ?: return
        SessionReminders.clear(context, id)
        if (!SessionReminders.canNotify(context)) return
        SessionReminders.ensureChannel(context)

        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val contentIntent = launch?.let {
            PendingIntent.getActivity(context, id.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val text = intent.getStringExtra(SessionReminders.EXTRA_TEXT).orEmpty()
        val notification = NotificationCompat.Builder(context, SessionReminders.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setColor(ContextCompat.getColor(context, R.color.f1_pink))
            .setContentTitle(intent.getStringExtra(SessionReminders.EXTRA_TITLE))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
        } catch (_: SecurityException) {
            // The permission was revoked between the check and the post; nothing is shown.
        }
    }
}
