package com.campussync.app.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.campussync.app.MainActivity
import com.campussync.app.R
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.domain.repository.EventRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.launch

/**
 * Local event reminders. The Spark plan has no server that could send a push at a
 * chosen time, so the device schedules its own notifications with WorkManager
 * when a student registers.
 *
 * Reminders are one-time work items with an initial delay, tagged so the app can
 * replace them all at start-up. WorkManager keeps them across reboots.
 */
@Singleton
class EventReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    /** Schedules the 24-hour and 1-hour reminders that are still in the future. */
    fun schedule(event: CampusEvent) {
        if (event.startsAt <= 0L) return
        if (!NotificationGate.eventsEnabled()) return
        scheduleAt(event, DAY_BEFORE)
        scheduleAt(event, HOUR_BEFORE)
    }

    /** Removes every reminder, used when the student turns event reminders off. */
    fun cancelAll() {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }

    fun cancel(eventId: String) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(workName(eventId, DAY_BEFORE))
        workManager.cancelUniqueWork(workName(eventId, HOUR_BEFORE))
    }

    /**
     * Replaces every scheduled reminder with the current "Going" list, so an
     * uninstalled or rebooted device, a deleted event, or an ended event cannot
     * leave a stale reminder behind. Capped so the work queue stays small.
     */
    fun sync(events: List<CampusEvent>) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelAllWorkByTag(TAG)
        // The toggle is local and checked again when each reminder fires.
        if (!NotificationGate.eventsEnabled()) return
        events.take(MAX_EVENTS).forEach { schedule(it) }
    }

    private fun scheduleAt(event: CampusEvent, offsetMillis: Long) {
        val delay = event.startsAt - offsetMillis - System.currentTimeMillis()
        if (delay <= 0L) return

        val request = OneTimeWorkRequestBuilder<EventReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    EventReminderWorker.KEY_EVENT_ID to event.id,
                    EventReminderWorker.KEY_TITLE to event.title,
                    EventReminderWorker.KEY_STARTS_AT to event.startsAt,
                    EventReminderWorker.KEY_OFFSET to offsetMillis
                )
            )
            .addTag(TAG)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(event.id, offsetMillis),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun workName(eventId: String, offsetMillis: Long): String =
        "event_reminder_${eventId}_$offsetMillis"

    companion object {
        const val DAY_BEFORE = 24L * 60L * 60L * 1000L
        const val HOUR_BEFORE = 60L * 60L * 1000L
        const val MAX_EVENTS = 20
        private const val TAG = "event_reminders"
    }
}

/** Shows one reminder. It only reads its own input data, so it works offline. */
class EventReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val eventId = inputData.getString(KEY_EVENT_ID) ?: return Result.success()
        val startsAt = inputData.getLong(KEY_STARTS_AT, 0L)
        // Drop reminders for events that already started or ended.
        if (startsAt <= System.currentTimeMillis()) return Result.success()

        EventReminderNotifier.show(
            context = applicationContext,
            eventId = eventId,
            title = inputData.getString(KEY_TITLE).orEmpty(),
            offsetMillis = inputData.getLong(KEY_OFFSET, 0L)
        )

        return Result.success()
    }

    companion object {
        const val KEY_EVENT_ID = "eventId"
        const val KEY_TITLE = "title"
        const val KEY_STARTS_AT = "startsAt"
        const val KEY_OFFSET = "offset"
    }
}

/** Builds the "Event reminders" notifications and opens the event on tap. */
object EventReminderNotifier {
    const val CHANNEL_ID = "event_reminders"

    private const val MAX_TITLE_LENGTH = 100

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Event reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Reminders for events you registered for."
        }
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, eventId: String, title: String, offsetMillis: Long) {
        if (!canNotify(context)) return
        // Event reminders are non-urgent, so quiet hours silence them too.
        if (!NotificationGate.eventsEnabled() || NotificationGate.inQuietHours()) return
        createChannel(context)

        val safeTitle = title.ifBlank { "Your event" }.take(MAX_TITLE_LENGTH)
        val body = when {
            offsetMillis >= 24L * 60L * 60L * 1000L -> "Starts tomorrow."
            offsetMillis >= 60L * 60L * 1000L -> "Starts in 1 hour."
            else -> "Starts soon."
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_EVENT_ID, eventId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId(eventId, offsetMillis),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(safeTitle)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(notificationId(eventId, offsetMillis), notification)
        } catch (_: SecurityException) {
            // Permission can be revoked while this reminder is being prepared.
        }
    }

    private fun notificationId(eventId: String, offsetMillis: Long): Int =
        eventId.hashCode() * 31 + (offsetMillis / 60_000L).toInt()

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * Runs once when the main tabs open: reloads the student's registered events and
 * replaces the scheduled reminders, so they survive reinstall and reboot.
 */
@HiltViewModel
class EventReminderSyncViewModel @Inject constructor(
    private val eventRepository: EventRepository,
    private val scheduler: EventReminderScheduler
) : ViewModel() {

    private var requested = false

    fun sync() {
        if (requested) return
        requested = true

        viewModelScope.launch {
            // Best-effort: a missing index or offline start must not block the app.
            runCatching {
                val events = eventRepository.getMyEvents()
                scheduler.sync(events)
            }
        }
    }
}

@Composable
fun SyncEventReminders(
    viewModel: EventReminderSyncViewModel = hiltViewModel()
) {
    LaunchedEffect(Unit) {
        viewModel.sync()
    }
}
