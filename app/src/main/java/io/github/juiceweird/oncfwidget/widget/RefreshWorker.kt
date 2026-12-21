package io.github.juiceweird.oncfwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.juiceweird.oncfwidget.data.BoardParser
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.DeparturePlanner
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.Leg
import io.github.juiceweird.oncfwidget.data.MOROCCO
import io.github.juiceweird.oncfwidget.data.OncfApi
import io.github.juiceweird.oncfwidget.data.OncfApiException
import io.github.juiceweird.oncfwidget.data.ScheduleParser
import io.github.juiceweird.oncfwidget.data.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

/**
 * The single place that hits the network for a widget: fetch the timetable for the route, the
 * live departure board for the origin station, join them, persist the snapshot, repaint the
 * widget and schedule the next after-departure check.
 */
class RefreshWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val widgetId = inputData.getInt(KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return Result.failure()

        val context = applicationContext
        val store = WidgetStore(context)
        if (widgetId !in WidgetViews.placedWidgetIds(context)) {
            // The widget was removed while this refresh was queued.
            store.remove(widgetId)
            RecheckScheduler.cancel(context, widgetId)
            return Result.success()
        }

        val config = store.config(widgetId) ?: WidgetConfig.DEFAULT.also { store.saveConfig(widgetId, it) }
        val previous = store.snapshot(widgetId)
        val now = System.currentTimeMillis()

        var items: List<DepartureItem>? = null
        var failure: String? = null
        try {
            items = withContext(Dispatchers.IO) { fetchPlan(OncfApi(), config, now) }
        } catch (e: CancellationException) {
            // Replaced by a newer request (swap, another tap, new settings); that one will finish up.
            throw e
        } catch (e: Exception) {
            failure = describeError(e)
        }

        // The widget may have been removed, swapped or reconfigured while we were fetching.
        // Config edits always enqueue a new worker, so anything stale is simply dropped.
        if (!coroutineContext.isActive) return Result.success()
        if (store.config(widgetId) != config) return Result.success()

        val snapshot = when {
            items != null -> Snapshot(
                state = FetchState.OK,
                fetchedAtMs = now,
                items = items!!,
                origin = config.origin,
                dest = config.dest,
            )
            previous != null && previous.origin == config.origin && previous.dest == config.dest ->
                // Keep showing the last good list for this direction while offline or on an ONCF hiccup.
                previous.copy(state = FetchState.ERROR, message = failure)
            else -> Snapshot(
                state = FetchState.ERROR,
                message = failure,
                origin = config.origin,
                dest = config.dest,
            )
        }

        store.saveSnapshot(widgetId, snapshot)
        WidgetViews.update(context, widgetId, config, snapshot, refreshing = false)
        RecheckScheduler.schedule(context, widgetId, snapshot.nextExpectedMs)
        // Lets the app's own widget list pick up the new snapshot right away.
        context.sendBroadcast(Intent(ACTION_UPDATED).setPackage(context.packageName))
        return Result.success()
    }

    private suspend fun fetchPlan(api: OncfApi, config: WidgetConfig, now: Long): List<DepartureItem> = coroutineScope {
        val today = Instant.ofEpochMilli(now).atZone(MOROCCO).toLocalDate()
        // The timetable and the live board do not depend on each other: fetch both at once.
        val legsDeferred = async { directLegs(api, config, today) }
        val boardDeferred = async { BoardParser.parse(api.departingTrains(config.origin)) }
        val legsToday = legsDeferred.await()
        val board = boardDeferred.await()
        var items = DeparturePlanner.plan(
            nowMs = now,
            zone = MOROCCO,
            limit = DeparturePlanner.DEFAULT_LIMIT,
            todayLegs = legsToday,
            board = board,
            allowed = config.brands,
        )
        if (items.count { !it.isDivider } < DeparturePlanner.DEFAULT_LIMIT) {
            // Not enough trains left today: fill the rest of the list with tomorrow's.
            val legsTomorrow = directLegs(api, config, today.plusDays(1))
            items = DeparturePlanner.plan(
                nowMs = now,
                zone = MOROCCO,
                limit = DeparturePlanner.DEFAULT_LIMIT,
                todayLegs = legsToday,
                tomorrowLegs = legsTomorrow,
                board = board,
                allowed = config.brands,
            )
        }
        items
    }

    private suspend fun directLegs(api: OncfApi, config: WidgetConfig, date: LocalDate): List<Leg> =
        ScheduleParser.parseLegs(api.schedule(config.origin, config.dest, date), config.origin, config.dest)

    private fun describeError(e: Throwable): String = when (e) {
        is OncfApiException -> e.message ?: "ONCF error"
        is IOException -> e.message ?: "Network error"
        else -> e.message ?: e.javaClass.simpleName
    }

    companion object {
        const val KEY_WIDGET_ID = "widgetId"
        const val TAG = "oncf-refresh"
        const val ACTION_UPDATED = "io.github.juiceweird.oncfwidget.action.UPDATED"

        fun workName(widgetId: Int): String = "oncf-refresh-$widgetId"

        /**
         * Queues (or replaces) the refresh for one widget. Expedited so a tap feels immediate;
         * when the expedited quota is exhausted WorkManager falls back to a normal job.
         */
        fun enqueue(context: Context, widgetId: Int): Operation {
            val request = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInputData(workDataOf(KEY_WIDGET_ID to widgetId))
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .addTag(TAG)
                .build()
            return WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(workName(widgetId), ExistingWorkPolicy.REPLACE, request)
        }
    }
}
