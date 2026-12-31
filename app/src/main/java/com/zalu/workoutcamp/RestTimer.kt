package com.zalu.workoutcamp

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object RestAlarm {
    private const val COUNTDOWN_ID = 1
    private const val ALERT_ID = 2
    private const val COUNTDOWN_CHANNEL = "rest_countdown"

    private fun pending(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, 1, Intent(context, TimerReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun cancel(context: Context) {
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(context))
        val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifications.cancel(COUNTDOWN_ID)
        notifications.cancel(ALERT_ID)
    }

    fun schedule(context: Context, timer: TimerState) {
        cancel(context)
        if (!timer.running) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val remaining = remaining(context, timer)
        showCountdown(context, remaining)
        val whenElapsed = SystemClock.elapsedRealtime() + remaining
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, whenElapsed, pending(context))
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, whenElapsed, pending(context))
        }
    }

    private fun showCountdown(context: Context, remaining: Long) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(COUNTDOWN_CHANNEL, "Rest countdown", NotificationManager.IMPORTANCE_LOW)
        channel.setSound(null, null)
        channel.enableVibration(false)
        manager.createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, COUNTDOWN_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rest timer")
            .setContentText("Time until your next set")
            .setContentIntent(open)
            .setWhen(System.currentTimeMillis() + remaining)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setTimeoutAfter(remaining.coerceAtLeast(1))
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        manager.notify(COUNTDOWN_ID, notification)
    }

    fun clearCountdown(context: Context) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(COUNTDOWN_ID)
    }

    fun remaining(context: Context, timer: TimerState): Long {
        if (!timer.running) return timer.pausedMillis.coerceAtLeast(0)
        val wallRemaining = timer.deadlineWall - System.currentTimeMillis()
        val elapsedRemaining = timer.deadlineElapsed - SystemClock.elapsedRealtime()
        val bootCount = android.provider.Settings.Global.getInt(
            context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1,
        )
        return (if (bootCount != -1 && bootCount == timer.bootCount) elapsedRemaining else wallRemaining)
            .coerceAtLeast(0)
    }

    fun start(context: Context, milliseconds: Long): TimerState = TimerState(
        deadlineWall = System.currentTimeMillis() + milliseconds,
        deadlineElapsed = SystemClock.elapsedRealtime() + milliseconds,
        bootCount = android.provider.Settings.Global.getInt(
            context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1,
        ),
        running = true,
    )
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = (context.applicationContext as WorkoutApplication).store
                store.load()
                val state = store.state.value ?: return@launch
                if (!state.timer.running) return@launch
                if (RestAlarm.remaining(context, state.timer) > 0) {
                    RestAlarm.schedule(context, state.timer)
                    return@launch
                }
                var delivered = false
                store.update {
                    if (it.timer != state.timer) it
                    else {
                        delivered = true
                        it.copy(timer = TimerState())
                    }
                }
                if (delivered) {
                    RestAlarm.clearCountdown(context)
                    notify(context, state.sound, state.vibration)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun notify(context: Context, sound: Boolean, vibration: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "rest_alert_v3_${sound}_$vibration"
        val channel = NotificationChannel(channelId, "Rest timer completion", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "A separate, high-priority notification when rest ends"
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        channel.enableVibration(vibration)
        if (vibration) channel.vibrationPattern = longArrayOf(0, 400, 200, 400)
        if (!sound) channel.setSound(null, null)
        else channel.setSound(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        manager.createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rest complete")
            .setContentText("Ready for your next set.")
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager.notify(2, notification)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = (context.applicationContext as WorkoutApplication).store
                store.load()
                val state = store.state.value ?: return@launch
                if (state.timer.running) RestAlarm.schedule(context, state.timer)
                if (state.active?.startedAt != null) WorkoutTimerService.start(context)
            } finally {
                pending.finish()
            }
        }
    }
}
