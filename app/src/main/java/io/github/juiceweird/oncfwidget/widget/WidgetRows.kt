package io.github.juiceweird.oncfwidget.widget

import android.content.Context
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.StationCatalog

/** Render the same train list in the launcher and the settings preview. */
internal class WidgetRows(
    private val context: Context,
    private val palette: WidgetPalette,
    private val width: Int,
    private val showTrainDestination: Boolean,
) {
    private val fontScale = context.resources.configuration.fontScale
    private val stackedLayout = WidgetViews.needsStackedLayout(width, fontScale)
    private val stations by lazy { StationCatalog.get(context) }

    fun collection(rows: List<DepartureItem>, previous: List<DepartureItem>): RemoteViews.RemoteCollectionItems {
        val before = previous.associateBy { it.rowId }
        // Keep the same adapter capacity across loading, departures and tomorrow's divider.
        val builder = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(3)
        for (item in rows) {
            val changed = previous.isNotEmpty() && item.clockChangedSince(before[item.rowId])
            builder.addItem(item.rowId, render(item, changed))
        }
        return builder.build()
    }

    fun render(item: DepartureItem, animateClocks: Boolean = false): RemoteViews = when (item.kind) {
        DepartureItem.KIND_DIVIDER -> dividerRow(item.dividerText)
        DepartureItem.KIND_MESSAGE -> messageRow(item.dividerText)
        else -> departureRow(item, animateClocks)
    }

    private fun messageRow(text: String): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_message_row).apply {
            setTextViewText(R.id.message_text, text)
            setTextColor(R.id.message_text, palette.textSecondary)
        }

    private fun dividerRow(text: String): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_divider_row).apply {
            setTextViewText(R.id.divider_text, if (text.equals("Tomorrow", ignoreCase = true)) {
                context.getString(R.string.divider_tomorrow)
            } else text)
            setTextColor(R.id.divider_text, palette.textSecondary)
            setInt(R.id.divider_line_start, "setBackgroundColor", palette.divider)
            setInt(R.id.divider_line_end, "setBackgroundColor", palette.divider)
        }

    private fun departureRow(item: DepartureItem, animateClocks: Boolean): RemoteViews {
        val brand = Brand.fromKey(item.brand)
        val layout = if (stackedLayout) R.layout.widget_train_row_compact else R.layout.widget_train_row
        val rv = RemoteViews(context.packageName, layout)
        // Allow for the horizontal margins and a countdown as long as 23:59:59.
        val availableSp = (width - 20) / fontScale
        val narrow = stackedLayout && availableSp < 130
        val stacked = stackedLayout && availableSp < 90
        val timeId = if (stacked) R.id.row_time_stacked else R.id.row_time
        if (stackedLayout) {
            rv.setViewVisibility(R.id.time_motion, if (stacked) View.GONE else View.VISIBLE)
            rv.setViewVisibility(R.id.stacked_motion, if (stacked) View.VISIBLE else View.GONE)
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
            val delay = context.getString(R.string.delay_line, item.scheduledText, item.delayMinutes)
            rv.setTextViewText(R.id.row_delay, delay)
            rv.setTextColor(R.id.row_delay, palette.amber)
        } else {
            rv.setViewVisibility(R.id.row_delay, View.GONE)
        }

        rv.setInt(R.id.row_marker, "setColorFilter", brand.color)
        val finalStation = if (showTrainDestination) item.finalStationCode?.let(stations::station) else null
        rv.setTextViewText(R.id.row_train, finalStation?.label ?: WidgetViews.trainNumberLabel(item))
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
        if (animateClocks) {
            // Show the single child again to run its entrance animation in the launcher.
            rv.setDisplayedChild(if (stacked) R.id.stacked_motion else R.id.time_motion, 0)
            rv.setDisplayedChild(R.id.countdown_motion, 0)
        }
        return rv
    }
}
