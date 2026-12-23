package com.zalu.workoutcamp

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object RestAlarm {
    private fun pending(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, 1, Intent(context, TimerReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun cancel(context: Context) {
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(context))
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(1)
    }

    fun schedule(context: Context, timer: TimerState) {
        cancel(context)
        if (!timer.running) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val remaining = remaining(context, timer)
        val whenElapsed = SystemClock.elapsedRealtime() + remaining
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, whenElapsed, pending(context))
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, whenElapsed, pending(context))
        }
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
                if (RestAlarm.remaining(context, state.timer) > 1000) {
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
                if (delivered) notify(context, state.sound, state.vibration)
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
        val channelId = "rest_${sound}_$vibration"
        val channel = NotificationChannel(channelId, "Rest timer alerts", NotificationManager.IMPORTANCE_HIGH)
        channel.enableVibration(vibration)
        if (!sound) channel.setSound(null, null)
        else channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), null)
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
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager.notify(1, notification)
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
                val timer = store.state.value?.timer ?: return@launch
                if (timer.running) RestAlarm.schedule(context, timer)
            } finally {
                pending.finish()
            }
        }
    }
}
