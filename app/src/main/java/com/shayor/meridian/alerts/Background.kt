package com.shayor.meridian.alerts

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shayor.meridian.MainActivity
import com.shayor.meridian.MeridianApp
import com.shayor.meridian.data.Prefs
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

private val Context.app get() = applicationContext as MeridianApp

/** Loads the feeds now and then, so there is news to read and to be told about while the app is closed. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.repository.refresh()
        app.alerts.review()
        return if (app.repository.offline.value && runAttemptCount < 2) Result.retry() else Result.success()
    }
}

class BriefingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.repository.refresh()
        app.alerts.briefing()
        Schedule.briefing(applicationContext, app.prefs.now, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}

object Schedule {
    fun apply(context: Context, prefs: Prefs) {
        refresh(context, prefs)
        briefing(context, prefs, ExistingWorkPolicy.REPLACE)
        WireService.sync(context, prefs.instant)
    }

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun refresh(context: Context, prefs: Prefs) {
        val work = PeriodicWorkRequestBuilder<RefreshWorker>(prefs.refresh.toLong().coerceAtLeast(15), TimeUnit.MINUTES)
            .setInitialDelay(15, TimeUnit.MINUTES).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.UPDATE, work)
    }

    fun briefing(context: Context, prefs: Prefs, policy: ExistingWorkPolicy) {
        val manager = WorkManager.getInstance(context)
        if (prefs.briefing < 0) {
            manager.cancelUniqueWork("briefing")
            return
        }
        val work = OneTimeWorkRequestBuilder<BriefingWorker>().setInitialDelay(wait(LocalDateTime.now(), prefs.briefing)).setConstraints(online).build()
        manager.enqueueUniqueWork("briefing", policy, work)
    }

    fun wait(now: LocalDateTime, hour: Int): Duration {
        val today = now.toLocalDate().atTime(hour, 0)
        return Duration.between(now, if (today.isAfter(now)) today else today.plusDays(1))
    }
}

/** Holds the live wire open while the app is closed, for readers who want alerts within seconds. Off unless asked for. */
class WireService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 7, app.alerts.service(), type)
        if (!app.prefs.now.instant) {
            stopSelf()
            return START_NOT_STICKY
        }
        app.repository.wire.hold("service")
        return START_STICKY
    }

    override fun onDestroy() {
        app.repository.wire.release("service")
        super.onDestroy()
    }

    companion object {
        fun sync(context: Context, on: Boolean) {
            val intent = Intent(context, WireService::class.java)
            // Android refuses to start it from the background in some states; the next time the app opens will do.
            if (on) runCatching { ContextCompat.startForegroundService(context, intent) } else context.stopService(intent)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) WireService.sync(context, context.app.prefs.now.instant)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            // An update closes the app, so this is the way back in.
            val app = context.app
            val result = goAsync()
            app.scope.launch {
                try {
                    if (app.updater.justUpdated()) app.alerts.updated(app.updater.version)
                } finally {
                    result.finish()
                }
            }
        }
    }
}

/** The buttons on notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.app
        when (intent.action) {
            STOP -> {
                app.prefs.update { it.copy(instant = false) }
                WireService.sync(context, false)
            }
            SAVE -> {
                val id = intent.getLongExtra(MainActivity.STORY, 0)
                val result = goAsync()
                app.scope.launch {
                    try {
                        app.repository.story(id)?.let { app.repository.setSaved(it, true) }
                        NotificationManagerCompat.from(context).cancel(id.toInt())
                    } finally {
                        result.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val SAVE = "com.shayor.meridian.SAVE"
        const val STOP = "com.shayor.meridian.STOP"
    }
}
