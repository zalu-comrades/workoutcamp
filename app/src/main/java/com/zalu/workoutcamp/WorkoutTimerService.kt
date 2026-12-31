package com.zalu.workoutcamp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class WorkoutTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observer: Job? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL_ID, "Workout timer", NotificationManager.IMPORTANCE_LOW)
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val store = (application as WorkoutApplication).store
        startForeground(NOTIFICATION_ID, notification(store.state.value?.active))
        if (observer == null) {
            observer = scope.launch {
                try {
                    store.load()
                    store.state.filterNotNull()
                        .map { state ->
                            state.active?.let { active ->
                                active.startedAt?.let { WorkoutNotification(active.id, active.title, it) }
                            }
                        }
                        .distinctUntilChanged()
                        .collect { active ->
                            if (active == null) stopSelf()
                            else getSystemService(NotificationManager::class.java).notify(
                                NOTIFICATION_ID,
                                notification(active),
                            )
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("WorkoutTimerService", "Could not maintain the workout timer notification", e)
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private fun notification(session: Session?): Notification =
        notification(session?.startedAt?.let { WorkoutNotification(session.id, session.title, it) })

    private fun notification(session: WorkoutNotification?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Workout in progress")
            .setContentText(session?.title ?: "Restoring workout timer")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (session != null) {
            builder.setWhen(session.startedAt).setShowWhen(true).setUsesChronometer(true)
        }
        return builder.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private data class WorkoutNotification(val id: String, val title: String, val startedAt: Long)

    companion object {
        private const val CHANNEL_ID = "workout_timer"
        private const val NOTIFICATION_ID = 3

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, WorkoutTimerService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WorkoutTimerService::class.java))
        }
    }
}
