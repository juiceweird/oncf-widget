package io.github.juiceweird.oncfwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DepartureItem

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
    private lateinit var renderer: WidgetRows

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        val config = store.config(widgetId) ?: WidgetConfig.DEFAULT
        renderer = WidgetRows(context, config, WidgetViews.widthDp(context, widgetId))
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

    override fun getViewAt(position: Int): RemoteViews =
        renderer.render(rows.getOrNull(position) ?: DepartureItem.message(WidgetViews.emptyMessage(context, null)))

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 3
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = false
}

/** Render the same train list in the launcher and the settings preview. */
internal class WidgetRows(
    private val context: Context,
    config: WidgetConfig,
    private val width: Int,
) {
    private val palette = WidgetPalette.forConfig(context, config, width)
    private val fontScale = context.resources.configuration.fontScale
    private val stackedLayout = WidgetViews.needsStackedLayout(width, fontScale)

    fun render(item: DepartureItem): RemoteViews = when (item.kind) {
        DepartureItem.KIND_DIVIDER -> dividerRow(item.dividerText)
        DepartureItem.KIND_MESSAGE -> messageRow(item.dividerText)
        else -> departureRow(item)
    }

    private fun messageRow(text: String): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_message_row).apply {
            setTextViewText(R.id.message_text, text)
            setTextColor(R.id.message_text, palette.textSecondary)
        }

    private fun dividerRow(text: String): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_divider_row).apply {
            setTextViewText(R.id.divider_text, text)
            setTextColor(R.id.divider_text, palette.textSecondary)
            setInt(R.id.divider_line_start, "setBackgroundColor", palette.divider)
            setInt(R.id.divider_line_end, "setBackgroundColor", palette.divider)
        }

    private fun departureRow(item: DepartureItem): RemoteViews {
        val brand = Brand.fromKey(item.brand)
        val layout = if (stackedLayout) R.layout.widget_train_row_compact else R.layout.widget_train_row
        val rv = RemoteViews(context.packageName, layout)
        // Allow for the horizontal margins and a countdown as long as 23:59:59.
        val availableSp = (width - 20) / fontScale
        val narrow = stackedLayout && availableSp < 130
        val stacked = stackedLayout && availableSp < 90
        val timeId = if (stacked) R.id.row_time_stacked else R.id.row_time
        if (stackedLayout) {
            rv.setViewVisibility(R.id.row_time, if (stacked) View.GONE else View.VISIBLE)
            rv.setViewVisibility(R.id.row_time_stacked, if (stacked) View.VISIBLE else View.GONE)
        } else if (WidgetViews.isCompact(width)) {
            rv.setTextViewTextSize(R.id.row_time, TypedValue.COMPLEX_UNIT_SP, 17f)
            rv.setTextViewTextSize(R.id.row_train, TypedValue.COMPLEX_UNIT_SP, 12f)
            rv.setTextViewTextSize(R.id.row_countdown, TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        if (narrow) {
            rv.setTextViewTextSize(R.id.row_time, TypedValue.COMPLEX_UNIT_SP, 16f)
            rv.setTextViewTextSize(R.id.row_countdown, TypedValue.COMPLEX_UNIT_SP, 10f)
        }

        // Expected departure time replaces the scheduled one; amber when the train is delayed.
        rv.setTextViewText(timeId, item.expectedText)
        rv.setTextColor(
            timeId,
            if (item.delayed) palette.amber else palette.textPrimary,
        )
        if (item.delayed) {
            rv.setViewVisibility(R.id.row_delay, View.VISIBLE)
            val delay = if (narrow) {
                context.getString(R.string.delay_short, item.scheduledText, item.delayMinutes)
            } else item.delayLine
            rv.setTextViewText(R.id.row_delay, delay)
            rv.setTextColor(R.id.row_delay, palette.amber)
        } else {
            rv.setViewVisibility(R.id.row_delay, View.GONE)
        }

        rv.setInt(R.id.row_marker, "setColorFilter", brand.color)
        rv.setTextViewText(R.id.row_train, WidgetViews.trainLabel(item))
        rv.setTextColor(R.id.row_train, palette.textPrimary)

        // Chronometer works in the elapsedRealtime() timebase and keeps ticking inside the launcher
        // without waking our app. Base = "now" in that timebase + time left until departure.
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val base = nowElapsed + (item.expectedMs - nowWall)
        rv.setTextColor(R.id.row_countdown, palette.textSecondary)
        rv.setChronometerCountDown(R.id.row_countdown, true)
        val format = if (narrow) null else context.getString(R.string.countdown_format)
        // Set the format before the base so the first frame also has the correct prefix.
        rv.setString(R.id.row_countdown, "setFormat", format)
        rv.setChronometer(R.id.row_countdown, base, format, true)
        return rv
    }
}
