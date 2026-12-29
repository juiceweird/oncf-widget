package io.github.juiceweird.oncfwidget.widget

import android.appwidget.AppWidgetManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.PersistableBundle
import android.os.SystemClock
import io.github.juiceweird.oncfwidget.data.BoardParser
import io.github.juiceweird.oncfwidget.data.DeparturePlanner
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.LiveBoards
import io.github.juiceweird.oncfwidget.data.MOROCCO
import io.github.juiceweird.oncfwidget.data.OncfApi
import io.github.juiceweird.oncfwidget.data.OncfApiException
import io.github.juiceweird.oncfwidget.data.ScheduleParser
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.TimetableCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
                RefreshWorker.run(applicationContext, widgetId, params.network)
            } finally {
                if (running[params.jobId]?.first === params) {
                    running.remove(params.jobId)
                    RefreshWorker.stopped(applicationContext, widgetId, retry = false)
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
        val task = running.remove(params.jobId) ?: return false
        task.second.cancel()
        val retry = params.stopReason == JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY
        RefreshWorker.stopped(applicationContext, params.extras.getInt(RefreshWorker.KEY_WIDGET_ID), retry)
        return retry
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

internal enum class RefreshPhase { QUEUED, FETCHING }

object RefreshWorker {
    private const val MIN_INDICATOR_MS = 900L
    private val phases = mutableMapOf<Int, RefreshPhase>()

    internal fun phase(widgetId: Int): RefreshPhase? = phases[widgetId]

    private fun setPhase(context: Context, widgetId: Int, phase: RefreshPhase?) {
        val previous = if (phase == null) phases.remove(widgetId) else phases.put(widgetId, phase)
        if (previous == phase) return
        val store = WidgetStore(context)
        val config = store.config(widgetId)
        if (config == null || widgetId !in WidgetViews.placedWidgetIds(context)) {
            phases.remove(widgetId)
            return
        }
        val snapshot = store.snapshot(widgetId) ?: Snapshot(origin = config.origin, dest = config.dest)
        WidgetViews.updateRefreshStatus(context, widgetId, config, snapshot, phase)
    }

    internal fun stopped(context: Context, widgetId: Int, retry: Boolean) {
        if (phase(widgetId) == RefreshPhase.FETCHING) {
            setPhase(context, widgetId, if (retry) RefreshPhase.QUEUED else null)
        }
    }

    suspend fun run(context: Context, widgetId: Int, network: Network? = null) {

        val store = WidgetStore(context)
        if (widgetId !in WidgetViews.placedWidgetIds(context)) {
            // The widget was removed while this refresh was queued.
            store.remove(widgetId)
            RecheckScheduler.cancel(context, widgetId)
            phases.remove(widgetId)
            return
        }

        val config = store.config(widgetId) ?: run {
            phases.remove(widgetId)
            return
        }
        val previous = store.snapshot(widgetId)
        val now = System.currentTimeMillis()
        val useBackup = store.useBackupFeed
        val hosts = if (useBackup) listOf(OncfApi.ORIGIN, OncfApi.COMMUNITY_BACKUP) else listOf(OncfApi.ORIGIN)
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val connection = network ?: connectivity?.activeNetwork
        val link = connection?.let { connectivity?.getLinkProperties(it) }
        // Keep explicit Android Private DNS settings authoritative.
        val allowBackupDns = useBackup && link != null && link.privateDnsServerName == null
        val indicatorStarted = SystemClock.elapsedRealtime()
        setPhase(context, widgetId, RefreshPhase.FETCHING)

        var fetched: Snapshot? = null
        var failure: String? = null
        try {
            fetched = withContext(Dispatchers.IO) {
                fetchPlan(
                    OncfApi.onNetwork(hosts, connection, allowBackupDns), config, now,
                    cache = TimetableCache(context.cacheDir.resolve("timetables"), useBackup),
                    networkHandle = connection?.networkHandle,
                    previous = previous,
                )
            }
        } catch (e: CancellationException) {
            // Replaced by a newer request (swap, another tap, new settings); that one will finish up.
            throw e
        } catch (e: Exception) {
            failure = describeError(e)
        }
        // Leave time for the launcher to show a turn even if a DNS error returns immediately.
        delay(MIN_INDICATOR_MS - (SystemClock.elapsedRealtime() - indicatorStarted))

        // The widget may have been removed, swapped or reconfigured while we were fetching.
        // Discard results for a route or filter selection that is no longer active.
        if (!kotlin.coroutines.coroutineContext.isActive || phase(widgetId) != RefreshPhase.FETCHING) return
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
        phases.remove(widgetId)
        WidgetViews.finishRefresh(context, widgetId, current, previous, snapshot)
        RecheckScheduler.schedule(context, widgetId, snapshot.visibleFor(current.brands))
        // Android can end the process as soon as the job reports completion.
        store.awaitPendingWrites()
        // Lets the app's own widget list pick up the new snapshot right away.
        context.sendBroadcast(Intent(ACTION_UPDATED).setPackage(context.packageName))
    }

    internal suspend fun fetchPlan(
        api: OncfApi,
        config: WidgetConfig,
        now: Long,
        cache: TimetableCache? = null,
        networkHandle: Long? = null,
        previous: Snapshot? = null,
    ): Snapshot = coroutineScope {
        val today = Instant.ofEpochMilli(now).atZone(MOROCCO).toLocalDate()
        suspend fun timetable(date: LocalDate): TimetableCache.Result {
            suspend fun download() = ScheduleParser.parseLegs(
                api.schedule(config.origin, config.dest, date), config.origin, config.dest,
            )
            return cache?.get(config.origin, config.dest, date, now, ::download)
                ?: TimetableCache.Result(download())
        }
        // Every manual and automatic check asks for live delays, even on a timetable cache hit.
        val boardDeferred = async {
            fetchOptional {
                LiveBoards.fetch(config.origin, networkHandle, api.backupEnabled) {
                    BoardParser.parse(api.departingTrains(config.origin))
                }
            }
        }
        val schedule = timetable(today)
        val board = boardDeferred.await()
        val known = previous?.takeIf { it.origin == config.origin && it.dest == config.dest }
        fun plan(tomorrow: TimetableCache.Result? = null) = DeparturePlanner.plan(
            nowMs = now,
            zone = MOROCCO,
            todayLegs = schedule.legs,
            tomorrowLegs = tomorrow?.legs.orEmpty(),
            board = board.orEmpty(),
            allowed = config.brands,
            previousItems = known?.items.orEmpty(),
        )
        val todayItems = plan()
        val delaysUnavailable = board == null || todayItems.any { item ->
            item.delayed && board.none { it.train == item.train }
        }
        val needsTomorrow = todayItems.size < DeparturePlanner.DEFAULT_LIMIT
        val tomorrow = if (needsTomorrow) fetchOptional { timetable(today.plusDays(1)) } else null
        val partial = delaysUnavailable || schedule.stale || (needsTomorrow && (tomorrow == null || tomorrow.stale))
        Snapshot(
            state = if (partial) FetchState.PARTIAL else FetchState.OK,
            fetchedAtMs = now,
            items = if (tomorrow == null || tomorrow.legs.isEmpty()) todayItems else plan(tomorrow),
            origin = config.origin,
            dest = config.dest,
            delaysUnavailable = delaysUnavailable,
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

    private fun describeError(e: Throwable): String = (listOf(e) + e.suppressed).joinToString(" · ") { error ->
        error.message ?: when (error) {
            is OncfApiException -> "ONCF error"
            is IOException -> "Network error"
            else -> error.javaClass.simpleName
        }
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
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        val expedited = try {
            scheduler.schedule(builder().setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
        } catch (_: IllegalStateException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
        val scheduled = expedited || scheduler.schedule(builder().build()) == JobScheduler.RESULT_SUCCESS
        if (scheduled) setPhase(context, widgetId, RefreshPhase.QUEUED)
        return scheduled
    }

    fun cancel(context: Context, widgetId: Int) {
        phases.remove(widgetId)
        context.getSystemService(JobScheduler::class.java)?.cancel(jobId(widgetId))
    }
}
