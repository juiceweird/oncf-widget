package io.github.juiceweird.oncfwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.RemoteViews
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.MOROCCO
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.StationCatalog
import io.github.juiceweird.oncfwidget.ui.WidgetConfigActivity
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Builds and pushes the RemoteViews for a widget. */
object WidgetViews {

    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val DAY_TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)

    /** Below this width the widget switches to the compact layout (about two home-screen tiles). */
    private const val COMPACT_WIDTH_DP = 280

    fun provider(context: Context): ComponentName =
        ComponentName(context.applicationContext, OncfWidgetProvider::class.java)

    fun placedWidgetIds(context: Context): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(provider(context))

    /**
     * True when the launcher has shrunk the widget to a narrow slot, usually two grid tiles.
     * The provider gets the real width from the current appwidget options the launcher stores.
     */
    fun isCompact(context: Context, widgetId: Int): Boolean {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        val minWidth = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
        return minWidth in 1 until COMPACT_WIDTH_DP
    }

    /**
     * Renders the header (station names, status, buttons), wires the list to [TrainListService]
     * and asks the launcher to reload the rows from the stored snapshot.
     */
    fun update(
        context: Context,
        widgetId: Int,
        config: WidgetConfig,
        snapshot: Snapshot,
        refreshing: Boolean = false,
    ) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        appWidgetManager.updateAppWidget(widgetId, build(context, widgetId, config, snapshot, refreshing))
        appWidgetManager.notifyAppWidgetViewDataChanged(widgetId, R.id.train_list)
    }

    fun build(
        context: Context,
        widgetId: Int,
        config: WidgetConfig,
        snapshot: Snapshot,
        refreshing: Boolean,
    ): RemoteViews {
        val catalog = StationCatalog.get(context)
        val compact = isCompact(context, widgetId)
        val palette = WidgetPalette.forConfig(context, config)
        val views = RemoteViews(
            context.packageName,
            if (compact) R.layout.widget_oncf_compact else R.layout.widget_oncf,
        )

        // The glass layer is separate from the content so opacity only fades the card.
        views.setInt(R.id.widget_bg, "setBackgroundResource", palette.backgroundRes)
        views.setFloat(R.id.widget_bg, "setAlpha", palette.opacity)

        views.setTextViewText(R.id.header_origin, catalog.label(config.origin))
        val destLabel = catalog.label(config.dest)
        views.setTextViewText(
            R.id.header_dest,
            if (compact) context.getString(R.string.route_to, destLabel) else destLabel,
        )
        views.setTextColor(R.id.header_origin, palette.textPrimary)
        views.setTextColor(R.id.header_dest, palette.textPrimary)

        val (status, warning) = statusLine(context, snapshot, refreshing)
        views.setTextViewText(R.id.header_status, status)
        views.setTextColor(R.id.header_status, if (warning) palette.amber else palette.textSecondary)

        views.setOnClickPendingIntent(
            R.id.btn_refresh,
            RefreshReceiver.pendingIntent(context, widgetId, RefreshReceiver.ACTION_REFRESH),
        )
        views.setOnClickPendingIntent(
            R.id.btn_swap,
            RefreshReceiver.pendingIntent(context, widgetId, RefreshReceiver.ACTION_SWAP),
        )
        views.setContentDescription(R.id.btn_refresh, context.getString(R.string.action_refresh))
        views.setContentDescription(R.id.btn_swap, context.getString(R.string.action_swap))
        // setColorFilter(int) overrides the layout's default tint so icons match the chosen theme.
        views.setInt(R.id.btn_refresh, "setColorFilter", palette.textPrimary)
        views.setInt(R.id.btn_swap, "setColorFilter", palette.textSecondary)

        if (!compact) {
            views.setOnClickPendingIntent(R.id.btn_settings, settingsPendingIntent(context, widgetId))
            views.setContentDescription(R.id.btn_settings, context.getString(R.string.action_settings))
            views.setInt(R.id.btn_settings, "setColorFilter", palette.textSecondary)
        }
        views.setRemoteAdapter(R.id.train_list, adapterIntent(context, widgetId))
        return views
    }

    /**
     * Unique per build so the launcher never reuses a cached list adapter from an earlier
     * snapshot: some launchers keep the old adapter (with the old rows) when the widget was
     * updated in the background and only repaint it when you return to the home screen.
     */
    fun adapterIntent(context: Context, widgetId: Int): Intent =
        Intent(context, TrainListService::class.java).apply {
            action = TrainListService.ACTION_LIST
            // Unique data per widget and update so adapters are never shared or reused.
            data = Uri.parse("oncfwidget://train-list/$widgetId/${SystemClock.elapsedRealtimeNanos()}")
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }

    fun settingsPendingIntent(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, WidgetConfigActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            (widgetId shl 2) or 3,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** The small line under the station names: freshness, progress or failure (second = warning). */
    fun statusLine(context: Context, snapshot: Snapshot, refreshing: Boolean): Pair<String, Boolean> {
        val updated = formatUpdated(context, snapshot.fetchedAtMs)
        val hasData = snapshot.items.any { it.kind == DepartureItem.KIND_DEPARTURE }
        return when {
            refreshing ->
                context.getString(R.string.status_refreshing) to false
            snapshot.state == FetchState.ERROR && hasData && updated.isNotEmpty() ->
                context.getString(R.string.status_offline, updated) to true
            snapshot.state == FetchState.ERROR ->
                context.getString(R.string.status_error) to true
            updated.isNotEmpty() ->
                context.getString(R.string.status_updated, updated) to false
            else ->
                context.getString(R.string.status_loading) to false
        }
    }

    /** "18:02" when fetched today (Morocco time), otherwise "19 Dec, 18:02". */
    fun formatUpdated(context: Context, fetchedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (fetchedAtMs <= 0L) return ""
        val whenFetched = Instant.ofEpochMilli(fetchedAtMs).atZone(MOROCCO)
        val today = Instant.ofEpochMilli(nowMs).atZone(MOROCCO).toLocalDate()
        return if (whenFetched.toLocalDate() == today) TIME.format(whenFetched) else DAY_TIME.format(whenFetched)
    }

    /** The single placeholder row shown when there are no departures to list. */
    fun emptyMessage(context: Context, snapshot: Snapshot?): String = when {
        snapshot == null -> context.getString(R.string.empty_loading)
        snapshot.state == FetchState.ERROR -> context.getString(R.string.empty_error)
        // A placeholder snapshot (still loading, e.g. right after a swap) has no fetch time yet.
        snapshot.fetchedAtMs == 0L -> context.getString(R.string.empty_loading)
        else -> context.getString(R.string.empty_none)
    }

    /** "Al Atlas 128", or just "128" for gammes we don't know a brand for. */
    fun trainLabel(item: DepartureItem): String {
        val brand = Brand.fromKey(item.brand)
        return if (brand == Brand.OTHER) item.train else "${brand.label} ${item.train}"
    }

    /** Small coloured circle shown before the train label. */
    fun dotFor(brand: Brand): Int = when (brand) {
        Brand.TNR -> R.drawable.dot_tnr
        Brand.AL_ATLAS -> R.drawable.dot_atlas
        Brand.AL_BORAQ -> R.drawable.dot_boraq
        Brand.OTHER -> R.drawable.dot_other
    }
}
