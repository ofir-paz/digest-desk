package com.ofirpaz.digestdesk

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ofirpaz.digestdesk.core.data.ScheduleControl
import com.ofirpaz.digestdesk.core.data.TaskInfo
import com.ofirpaz.digestdesk.core.data.sync.NewEdition
import com.ofirpaz.digestdesk.core.data.sync.SyncException
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Runs one sync in the background. Retries later when offline; gives up quietly on a bad token. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as DigestDeskApp
        val data = try { app.data.await() } catch (_: Exception) { return Result.failure() }
        return try {
            val result = data.sync.sync()
            if (result.newEditions.isNotEmpty() && Notifications.enabled(app)) Notifications.newEditions(app, result.newEditions)
            SyncScheduler.planAroundSlots(app)
            Result.success()
        } catch (e: SyncException) {
            when (e.kind) {
                SyncException.Kind.Network, SyncException.Kind.RateLimited, SyncException.Kind.Server, SyncException.Kind.Conflict ->
                    if (runAttemptCount < 4) Result.retry() else Result.failure()
                else -> Result.failure()
            }
        } catch (_: Exception) {
            Result.failure()
        }
    }
}

/** When background syncs happen. Everything here needs a network connection. */
object SyncScheduler {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Every three hours, while connected. */
    fun schedulePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(3, TimeUnit.HOURS).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Right away: app start, coming back to the app, or a pull to refresh that couldn't run in the foreground. */
    fun now(context: Context) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("sync-now", ExistingWorkPolicy.KEEP, req)
    }

    /** After a local change. Saves and answers go out within seconds; reading positions within a few minutes. */
    fun afterLocalChange(context: Context, urgent: Boolean) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online)
            .setInitialDelay(if (urgent) 5 else 180, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(if (urgent) "sync-push" else "sync-reading", if (urgent) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, req)
    }

    /** Checks at about 20 and 45 minutes after the next edition is due, when it has usually just arrived. */
    suspend fun planAroundSlots(app: DigestDeskApp) {
        val data = try { app.data.await() } catch (_: Exception) { return }
        val next = Slots.upcoming(data.user.observeTask().first(), data.user.observeSchedule().first(), ZonedDateTime.now(), 1)
            .firstOrNull { it.state == SlotState.Scheduled || it.state == SlotState.Delayed } ?: return
        listOf(20L, 45L).forEachIndexed { i, minutes -> at(app, "sync-slot-$i", Duration.between(ZonedDateTime.now(), next.start.plusMinutes(minutes))) }
    }

    /** Checks after a "Get it now" request, at roughly 15, 25 and 40 minutes. */
    fun afterRequest(context: Context) {
        listOf(15L, 25L, 40L).forEachIndexed { i, m -> at(context, "sync-request-$i", Duration.ofMinutes(m)) }
    }

    private fun at(context: Context, name: String, delay: Duration) {
        if (delay.isNegative) return
        val req = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).setInitialDelay(delay.toMinutes(), TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, req)
    }
}

object Notifications {
    private const val CHANNEL = "new-editions"
    const val PREF = "notify.newEditions"

    suspend fun enabled(app: DigestDeskApp): Boolean =
        app.data.await().preferences.observeString(PREF).first() == "true" && permitted(app)

    fun permitted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            android.os.Build.VERSION.SDK_INT < 33

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "New editions", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "One note when a new edition arrives. Nothing else."
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun newEditions(context: Context, editions: List<NewEdition>) {
        if (!permitted(context)) return
        editions.forEach { e ->
            val open = Intent(Intent.ACTION_VIEW, "digestdesk://edition/${e.id}".toUri(), context, MainActivity::class.java)
            val pending = PendingIntent.getActivity(context, e.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_digest)
                .setContentTitle("${e.label} is here")
                .setContentText(e.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(e.title))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(e.id.hashCode(), n)
            } catch (_: SecurityException) {
                // Permission was withdrawn meanwhile.
            }
        }
    }
}

// ---- The digest's schedule, worked out on the phone ----------------------------------------------

enum class SlotState { Scheduled, Skipped, Delayed, Paused, Writing, Disabled }

/** [start] is when it will run (after any delay); [usual] is its regular local start time. */
data class Slot(val date: String, val kind: String, val start: ZonedDateTime, val state: SlotState, val delayedTo: String?, val usual: java.time.LocalDateTime)

object Slots {
    /** The next [count] slots from [from], with what will happen to each. Times are in the digest's own zone. */
    fun upcoming(task: TaskInfo, control: ScheduleControl, from: ZonedDateTime, count: Int, writingSlot: String? = null): List<Slot> {
        val zone = task.zone
        val now = from.withZoneSameInstant(zone)
        val out = mutableListOf<Slot>()
        var day = now.toLocalDate()
        while (out.size < count && day.isBefore(now.toLocalDate().plusDays(60))) {
            for (s in task.slots.sortedBy { it.time }) {
                if (day.dayOfWeek.value != s.weekday) continue
                val (h, m) = s.time.split(":").map { it.toIntOrNull() ?: 0 }.let { it[0] to it.getOrElse(1) { 0 } }
                val date = day.toString()
                val delayed = control.delays[date]
                val start = delayed?.let { runCatching { java.time.LocalDateTime.parse(it).atZone(zone) }.getOrNull() } ?: day.atTime(h, m).atZone(zone)
                // A slot stays listed until its edition is about due (start plus 2 hours).
                if (start.plusHours(2).isBefore(now)) continue
                val state = when {
                    !task.enabled -> SlotState.Disabled
                    writingSlot == date -> SlotState.Writing
                    date in control.skips -> SlotState.Skipped
                    (control.pausedUntil ?: "") > date -> SlotState.Paused
                    delayed != null -> SlotState.Delayed
                    else -> SlotState.Scheduled
                }
                out += Slot(date, s.kind, start, state, delayed, day.atTime(h, m))
            }
            day = day.plusDays(1)
        }
        return out.take(count)
    }
}
