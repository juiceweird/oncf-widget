package io.github.juiceweird.oncfwidget.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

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

    /** If the target is already (nearly) due, check again in a minute instead of now. */
    const val PAST_RETRY_MS = 60_000L
    private const val DUE_MARGIN_MS = 15_000L
    private const val REQUEST_SLOT = 0

    /** When the re-check for a train due at [nextExpectedMs] should run, given [nowMs]. */
    fun triggerAt(nextExpectedMs: Long, nowMs: Long): Long {
        val target = nextExpectedMs + RECHECK_DELAY_MS
        return if (target > nowMs + DUE_MARGIN_MS) target else nowMs + PAST_RETRY_MS
    }

    fun schedule(
        context: Context,
        widgetId: Int,
        nextExpectedMs: Long?,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = pendingIntent(context, widgetId)
        if (nextExpectedMs == null) {
            alarmManager.cancel(pendingIntent)
            return
        }
        val at = triggerAt(nextExpectedMs, nowMs)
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

/** Wakes up at the scheduled time and hands the refresh to WorkManager. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(RefreshReceiver.EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val pending = goAsync()
        RefreshWorker.enqueue(context, widgetId).result.addListener(
            { pending.finish() },
            ContextCompat.getMainExecutor(context),
        )
    }

    companion object {
        const val ACTION_RECHECK = "io.github.juiceweird.oncfwidget.action.RECHECK"
    }
}
