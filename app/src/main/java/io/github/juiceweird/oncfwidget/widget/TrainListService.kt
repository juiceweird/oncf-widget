package io.github.juiceweird.oncfwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.content.ContextCompat
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.Snapshot

/** Serves the scrollable list of departures for every ONCF widget. */
class TrainListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        TrainListFactory(applicationContext, intent)

    companion object {
        const val ACTION_LIST = "io.github.juiceweird.oncfwidget.action.LIST"
    }
}

/**
 * Rows are rebuilt from the widget's stored snapshot whenever the launcher asks for fresh data,
 * so a refresh only has to save the snapshot and call notifyAppWidgetViewDataChanged().
 */
class TrainListFactory(
    private val context: Context,
    intent: Intent,
) : RemoteViewsService.RemoteViewsFactory {

    private val widgetId: Int = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    private val store = WidgetStore(context)
    private var rows: List<DepartureItem> = emptyList()

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        val snapshot = store.snapshot(widgetId)
        rows = if (snapshot == null || snapshot.items.isEmpty()) {
            // Nothing to show yet, no trains found, or the last attempt failed: one message row.
            listOf(DepartureItem.message(WidgetViews.emptyMessage(context, snapshot)))
        } else {
            snapshot.items
        }
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val item = rows.getOrNull(position) ?: return messageRow(WidgetViews.emptyMessage(context, Snapshot()))
        return when (item.kind) {
            DepartureItem.KIND_DIVIDER -> RemoteViews(context.packageName, R.layout.widget_divider_row).apply {
                setTextViewText(R.id.divider_text, item.dividerText)
            }
            DepartureItem.KIND_MESSAGE -> messageRow(item.dividerText)
            else -> departureRow(item)
        }
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 3
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = false

    private fun messageRow(text: String): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_message_row).apply {
            setTextViewText(R.id.message_text, text)
        }

    private fun departureRow(item: DepartureItem): RemoteViews {
        val brand = Brand.fromKey(item.brand)
        val rv = RemoteViews(context.packageName, R.layout.widget_train_row)

        // Expected departure time replaces the scheduled one; amber when the train is delayed.
        rv.setTextViewText(R.id.row_time, item.expectedText)
        rv.setTextColor(
            R.id.row_time,
            ContextCompat.getColor(context, if (item.delayed) R.color.delay_amber else R.color.text_primary),
        )
        if (item.delayed) {
            rv.setViewVisibility(R.id.row_delay, View.VISIBLE)
            rv.setTextViewText(R.id.row_delay, item.delayLine)
        } else {
            rv.setViewVisibility(R.id.row_delay, View.GONE)
        }

        rv.setImageViewResource(R.id.row_dot, WidgetViews.dotFor(brand))
        rv.setTextViewText(R.id.row_train, WidgetViews.trainLabel(item))

        // Chronometer works in the elapsedRealtime() timebase and keeps ticking inside the launcher
        // without waking our app. Base = "now" in that timebase + time left until departure.
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val base = nowElapsed + (item.expectedMs - nowWall)
        rv.setChronometerCountDown(R.id.row_countdown, true)
        rv.setChronometer(R.id.row_countdown, base, context.getString(R.string.countdown_format), true)
        return rv
    }
}
