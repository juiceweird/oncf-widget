package io.github.juiceweird.oncfwidget.widget

import android.appwidget.AppWidgetManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import io.github.juiceweird.oncfwidget.data.BoardParser
import io.github.juiceweird.oncfwidget.data.DeparturePlanner
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.Leg
import io.github.juiceweird.oncfwidget.data.MOROCCO
import io.github.juiceweird.oncfwidget.data.OncfApi
import io.github.juiceweird.oncfwidget.data.OncfApiException
import io.github.juiceweird.oncfwidget.data.ScheduleParser
import io.github.juiceweird.oncfwidget.data.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

/**
 * The single place that hits the network for a widget: fetch the timetable for the route, the
 * live departure board for the origin station, join them, persist the snapshot, repaint the
 * widget and schedule the next after-departure check.
 */
class RefreshJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val running = mutableMapOf<Int, Pair<JobParameters, Job>>()

    override fun onStartJob(params: JobParameters): Boolean {
        val widgetId = params.extras.getInt(RefreshWorker.KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        val task = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                RefreshWorker.run(applicationContext, widgetId)
            } finally {
                if (running[params.jobId]?.first === params) {
                    running.remove(params.jobId)
                    jobFinished(params, false)
                }
            }
        }
        running.remove(params.jobId)?.second?.cancel()
        running[params.jobId] = params to task
        task.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.second?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

object RefreshWorker {
    suspend fun run(context: Context, widgetId: Int) {

        val store = WidgetStore(context)
        if (widgetId !in WidgetViews.placedWidgetIds(context)) {
            // The widget was removed while this refresh was queued.
            store.remove(widgetId)
            RecheckScheduler.cancel(context, widgetId)
            return
        }

        val config = store.config(widgetId) ?: WidgetConfig.DEFAULT.also { store.saveConfig(widgetId, it) }
        val previous = store.snapshot(widgetId)
        val now = System.currentTimeMillis()
        val useBackup = store.useBackupFeed
        val hosts = if (useBackup) listOf(OncfApi.ORIGIN, OncfApi.COMMUNITY_BACKUP) else listOf(OncfApi.ORIGIN)

        var fetched: Snapshot? = null
        var failure: String? = null
        try {
            fetched = withContext(Dispatchers.IO) { fetchPlan(OncfApi(hosts), config, now) }
        } catch (e: CancellationException) {
            // Replaced by a newer request (swap, another tap, new settings); that one will finish up.
            throw e
        } catch (e: Exception) {
            failure = describeError(e)
        }

        // The widget may have been removed, swapped or reconfigured while we were fetching.
        // Discard results for a route or filter selection that is no longer active.
        if (!kotlin.coroutines.coroutineContext.isActive) return
        val current = store.config(widgetId) ?: return
        if (current.origin != config.origin || current.dest != config.dest || current.brands != config.brands ||
            useBackup != store.useBackupFeed || widgetId !in WidgetViews.placedWidgetIds(context)
        ) return

        val snapshot = when {
            fetched != null -> fetched.withKnownDestinations(previous)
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
        WidgetViews.finishRefresh(context, widgetId, current, previous, snapshot)
        RecheckScheduler.schedule(context, widgetId, snapshot.visibleFor(current.brands))
        // Lets the app's own widget list pick up the new snapshot right away.
        context.sendBroadcast(Intent(ACTION_UPDATED).setPackage(context.packageName))
    }

    internal suspend fun fetchPlan(api: OncfApi, config: WidgetConfig, now: Long): Snapshot = coroutineScope {
        val today = Instant.ofEpochMilli(now).atZone(MOROCCO).toLocalDate()
        // The timetable and the live board do not depend on each other: fetch both at once.
        val legsDeferred = async { directLegs(api, config, today) }
        val boardDeferred = async { fetchOptional { BoardParser.parse(api.departingTrains(config.origin)) } }
        val legsToday = legsDeferred.await()
        val board = boardDeferred.await()
        val todayItems = DeparturePlanner.plan(
            nowMs = now,
            zone = MOROCCO,
            todayLegs = legsToday,
            board = board.orEmpty(),
            allowed = config.brands,
        )
        val tomorrow = if (todayItems.size < DeparturePlanner.DEFAULT_LIMIT) {
            fetchOptional { directLegs(api, config, today.plusDays(1)) }
        } else emptyList()
        val items = if (tomorrow.isNullOrEmpty()) todayItems else {
            DeparturePlanner.plan(
                nowMs = now,
                zone = MOROCCO,
                todayLegs = legsToday,
                tomorrowLegs = tomorrow,
                board = board.orEmpty(),
                allowed = config.brands,
            )
        }
        Snapshot(
            state = if (board == null || tomorrow == null) FetchState.PARTIAL else FetchState.OK,
            fetchedAtMs = now,
            items = items,
            origin = config.origin,
            dest = config.dest,
        )
    }

    private suspend fun <T> fetchOptional(fetch: suspend () -> T): T? = try {
        fetch()
    } catch (_: IOException) {
        null
    } catch (_: OncfApiException) {
        null
    } catch (_: JSONException) {
        null
    }

    private suspend fun directLegs(api: OncfApi, config: WidgetConfig, date: LocalDate): List<Leg> =
        ScheduleParser.parseLegs(api.schedule(config.origin, config.dest, date), config.origin, config.dest)

    private fun describeError(e: Throwable): String = when (e) {
        is OncfApiException -> e.message ?: "ONCF error"
        is IOException -> e.message ?: "Network error"
        else -> e.message ?: e.javaClass.simpleName
    }

    const val KEY_WIDGET_ID = "widgetId"
    const val ACTION_UPDATED = "io.github.juiceweird.oncfwidget.action.UPDATED"

    private fun jobId(widgetId: Int) = widgetId + 1_000_000

    /** Schedule without changing package components, which can reload the launcher widget. */
    fun enqueue(context: Context, widgetId: Int): Boolean {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
        val extras = PersistableBundle().apply { putInt(KEY_WIDGET_ID, widgetId) }
        fun builder() = JobInfo.Builder(jobId(widgetId), ComponentName(context, RefreshJobService::class.java))
            .setExtras(extras)
        val expedited = try {
            scheduler.schedule(builder().setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
        } catch (_: IllegalStateException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
        return expedited || scheduler.schedule(builder().setOverrideDeadline(0L).build()) == JobScheduler.RESULT_SUCCESS
    }

    fun cancel(context: Context, widgetId: Int) {
        context.getSystemService(JobScheduler::class.java)?.cancel(jobId(widgetId))
    }
}
