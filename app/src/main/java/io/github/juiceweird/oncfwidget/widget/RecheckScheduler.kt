package io.github.juiceweird.oncfwidget.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.Snapshot

/**
 * Schedules the one background refresh the widget is allowed to do: a silent check five minutes
 * after the next train's expected departure. ONCF often knows about a delay a few minutes after
 * the train should have left, so looking again then catches it without polling.
 *
 * Uses setAndAllowWhileIdle(), which needs no exact-alarm permission and fires in Doze, possibly
 * a little late — accuracy to the minute is not needed here.
 */
object RecheckScheduler {

    const val RECHECK_DELAY_MS = 5 * 60_000L

    private const val REQUEST_SLOT = 0

    /** Finds the next check that has not already come due. Cached failures cannot rearm it. */
    fun triggerAt(snapshot: Snapshot?, nowMs: Long): Long? {
        if (snapshot == null || snapshot.state == FetchState.ERROR || snapshot.fetchedAtMs <= 0L) return null
        return snapshot.items.asSequence()
            .filter { it.kind == DepartureItem.KIND_DEPARTURE }
            .map { it.expectedMs + RECHECK_DELAY_MS }
            .filter { it > nowMs }
            .minOrNull()
    }

    fun schedule(
        context: Context,
        widgetId: Int,
        snapshot: Snapshot?,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = pendingIntent(context, widgetId)
        val at = triggerAt(snapshot, nowMs)
        if (at == null) {
            alarmManager.cancel(pendingIntent)
            return
        }
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
        } catch (e: SecurityException) {
            // Never let a denied alarm take the refresh result down with it.
        }
    }

    fun cancel(context: Context, widgetId: Int) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(context, widgetId))
    }

    fun pendingIntent(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_RECHECK)
            .putExtra(RefreshReceiver.EXTRA_WIDGET_ID, widgetId)
        return PendingIntent.getBroadcast(
            context,
            (widgetId shl 2) or REQUEST_SLOT,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Wakes up at the scheduled time and hands the refresh to JobScheduler. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(RefreshReceiver.EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        RefreshWorker.enqueue(context, widgetId)
    }

    companion object {
        const val ACTION_RECHECK = "io.github.juiceweird.oncfwidget.action.RECHECK"
    }
}
