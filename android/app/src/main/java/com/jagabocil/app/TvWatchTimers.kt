package com.jagabocil.app

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONObject

internal const val MAX_TV_WATCH_MINUTES = 240
private const val EXTRA_TIMER_ID = "timer_id"
private const val RETRY_WINDOW_MS = 120_000L
private val timerStoreLock = Any()

internal fun supportsTvWatchTimer(transport: String, platform: String) =
    transport == "wifi" && platform in setOf("androidtv", "samsung", "lg")

@Serializable internal data class TvOffTimer(
    val id: String,
    val platform: String,
    val host: String,
    val dueElapsed: Long,
    val dueWall: Long,
    val bootCount: Int,
) {
    fun matches(child: Child) = child.tvTransport == "wifi" && platform == child.tvPlatform && host == child.tvHost
    fun remaining(boot: Int, elapsed: Long, wall: Long) = if (boot == bootCount) dueElapsed - elapsed else dueWall - wall
}

internal class TvWatchTimers(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val entries = context.getSharedPreferences("tv_watch_timers", Context.MODE_PRIVATE)
    private val credentials = TvCredentials(context, "tv_watch_timer_credentials")
    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private fun decode(value: String?) = value?.let { runCatching { Json.decodeFromString<TvOffTimer>(it) }.getOrNull() }

    fun list() = entries.all.values.mapNotNull { decode(it as? String) }
    fun find(id: String) = decode(entries.getString(id, null))
    fun credential(id: String) = credentials.get(id)
    fun remaining(timer: TvOffTimer) = timer.remaining(bootCount(), SystemClock.elapsedRealtime(), System.currentTimeMillis())
    fun canSchedule() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    fun permissionIntent(): Intent? = if (Build.VERSION.SDK_INT >= 31 && !canSchedule()) {
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
    } else null

    fun observe(onChange: () -> Unit): AutoCloseable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        entries.registerOnSharedPreferenceChangeListener(listener)
        return AutoCloseable { entries.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun arm(child: Child, minutes: Int, saved: JSONObject) = synchronized(timerStoreLock) {
        require(minutes in 1..MAX_TV_WATCH_MINUTES && supportsTvWatchTimer(child.tvTransport, child.tvPlatform))
        check(canSchedule()) { "Aktifkan Alarm & pengingat untuk menjalankan timer TV." }
        check(list().none { it.matches(child) }) { "Timer untuk TV ini masih berjalan." }
        val duration = TimeUnit.MINUTES.toMillis(minutes.toLong())
        val timer = TvOffTimer(UUID.randomUUID().toString(), child.tvPlatform, child.tvHost,
            SystemClock.elapsedRealtime() + duration, System.currentTimeMillis() + duration, bootCount())
        try {
            credentials.save(timer.id, saved, synchronous = true)
            check(entries.edit().putString(timer.id, Json.encodeToString(timer)).commit()) { "Timer TV belum berhasil disimpan." }
            schedule(timer)
        } catch (error: Exception) {
            finish(timer)
            throw error
        }
    }

    fun restore() {
        for (timer in list()) {
            val left = remaining(timer)
            when {
                left < -RETRY_WINDOW_MS -> finish(timer)
                left <= 0 -> enqueue(timer.id)
                canSchedule() -> schedule(timer)
            }
        }
    }

    @SuppressLint("ScheduleExactAlarm")
    fun schedule(timer: TvOffTimer) {
        check(canSchedule()) { "Aktifkan Alarm & pengingat untuk menjalankan timer TV." }
        val at = SystemClock.elapsedRealtime() + remaining(timer).coerceAtLeast(0)
        alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, alarmIntent(timer))
    }

    private fun alarmIntent(timer: TvOffTimer) = PendingIntent.getBroadcast(context, 0,
        Intent(context, TvOffAlarmReceiver::class.java).setData(Uri.fromParts("jagabocil-tv-timer", timer.id, null)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)

    fun enqueue(id: String) = WorkManager.getInstance(context).enqueueUniqueWork(
        "tv-off-$id", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<TvOffWorker>()
            .setInputData(workDataOf(EXTRA_TIMER_ID to id))
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .apply { if (Build.VERSION.SDK_INT >= 31) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build(),
    )

    fun finish(timer: TvOffTimer) {
        alarmIntent(timer).let { alarms.cancel(it); it.cancel() }
        entries.edit { remove(timer.id) }
        credentials.forget(timer.id)
    }

    @SuppressLint("MissingPermission")
    fun notifyFailure() {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        val channel = "tv_watch_timer"
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, "Timer TV", NotificationManager.IMPORTANCE_DEFAULT))
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("TV belum bisa dimatikan otomatis")
            .setContentText("Periksa sambungan Wi-Fi antara HP dan TV.")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        runCatching { notifications.notify(channel, 1, notification) }
    }
}

class TvOffAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val timers = TvWatchTimers(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            runCatching { timers.restore() }
            return
        }
        val id = intent.data?.schemeSpecificPart ?: return
        if (timers.find(id) == null) return
        val pending = goAsync()
        try { timers.enqueue(id).result.addListener({ pending.finish() }, ContextCompat.getMainExecutor(context)) }
        catch (_: Exception) { pending.finish() }
    }
}

class TvOffWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val timers = TvWatchTimers(applicationContext)
        val id = inputData.getString(EXTRA_TIMER_ID) ?: return Result.failure()
        val timer = timers.find(id) ?: return Result.success()
        val remaining = timers.remaining(timer)
        if (remaining > 0) {
            if (timers.canSchedule()) timers.schedule(timer)
            return Result.success()
        }
        val saved = timers.credential(id)
        if (remaining >= -RETRY_WINDOW_MS && saved != null) {
            try {
                TvWifiRemote(applicationContext, WifiTv(applicationContext)).turnOff(timer.platform, timer.host, saved)
                timers.finish(timer)
                return Result.success()
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { if (timers.remaining(timer) >= -RETRY_WINDOW_MS) return Result.retry() }
        }
        timers.finish(timer)
        timers.notifyFailure()
        return Result.failure()
    }
}
