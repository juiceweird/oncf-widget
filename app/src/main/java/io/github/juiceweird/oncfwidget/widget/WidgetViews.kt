package io.github.juiceweird.oncfwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.util.TypedValue
import android.view.View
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


    /** Below this width the widget switches to the compact layout (about two home-screen tiles). */
    private const val COMPACT_WIDTH_DP = 280

    fun provider(context: Context): ComponentName =
        ComponentName(context.applicationContext, OncfWidgetProvider::class.java)

    fun placedWidgetIds(context: Context): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(provider(context))

    /** A launcher may omit the width on first placement. Zero keeps the default wide layout. */
    fun widthDp(context: Context, widgetId: Int): Int {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        return options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
    }

    fun isCompact(width: Int) = width in 1 until COMPACT_WIDTH_DP

    /** Some two-column grids have room for a single line, even with an hours-long timer. */
    internal fun needsStackedLayout(width: Int, fontScale: Float): Boolean =
        isCompact(width) && width < 48 + 172 * fontScale.coerceAtLeast(1f)

    /** Placement, resize and settings changes need a complete baseline for partial updates. */
    fun update(
        context: Context,
        widgetId: Int,
        config: WidgetConfig,
        snapshot: Snapshot,
    ) {
        val backdrop = WidgetPalette.wallpaperColor(context)
        publish(context, widgetId, config, snapshot, backdrop)
    }

    private fun publish(
        context: Context,
        widgetId: Int,
        config: WidgetConfig,
        snapshot: Snapshot,
        backdrop: Int,
    ) {
        val width = widthDp(context, widgetId)
        val hasStations = config.hasStations
        val phase = RefreshWorker.phase(widgetId).takeIf { hasStations }
        val visible = snapshot.visibleFor(config.brands)
        val palette = WidgetPalette.forConfig(context, config, backdrop)
        val status = if (hasStations) statusForPhase(context, visible, phase)
            else context.getString(R.string.status_choose_stations) to false
        val views = header(context, width, config, status, palette)
        val settings = settingsPendingIntent(context, widgetId)
        views.setOnClickPendingIntent(
            R.id.btn_refresh,
            if (hasStations) RefreshReceiver.pendingIntent(context, widgetId, RefreshReceiver.ACTION_REFRESH)
            else settings,
        )
        views.setOnClickPendingIntent(
            R.id.btn_swap,
            RefreshReceiver.pendingIntent(context, widgetId, RefreshReceiver.ACTION_SWAP),
        )
        if (!isCompact(width)) {
            views.setOnClickPendingIntent(R.id.btn_settings, settings)
            if (!hasStations) views.setViewVisibility(R.id.btn_settings, View.GONE)
        }
        setProgress(views, context, palette, phase == RefreshPhase.FETCHING)
        views.setViewVisibility(R.id.btn_swap, if (hasStations) View.VISIBLE else View.GONE)
        views.setImageViewResource(R.id.refresh_icon, if (hasStations) R.drawable.ic_refresh else R.drawable.ic_settings)
        if (!hasStations) {
            views.setContentDescription(R.id.btn_refresh, context.getString(R.string.action_settings))
        }
        val renderer = WidgetRows(context, palette, width, config.showTrainDestination)
        val departures = if (hasStations) rows(context, visible) else emptyList()
        views.setRemoteAdapter(R.id.train_list, renderer.collection(departures, emptyList()))
        AppWidgetManager.getInstance(context).updateAppWidget(widgetId, views)
        WidgetStore(context).saveRenderedBackdrop(widgetId, backdrop)
    }

    /** Shared with settings. Only the launcher gets actions and a remote collection. */
    internal fun header(
        context: Context,
        width: Int,
        config: WidgetConfig,
        statusLine: Pair<String, Boolean>,
        palette: WidgetPalette,
    ): RemoteViews {
        val catalog = StationCatalog.get(context)
        val compact = isCompact(width)
        val stacked = needsStackedLayout(width, context.resources.configuration.fontScale)
        val views = patch(context, width)

        // The glass layer is separate from the content so opacity only fades the card.
        views.setInt(R.id.widget_bg, "setBackgroundResource", palette.backgroundRes)
        views.setFloat(R.id.widget_bg, "setAlpha", palette.opacity)
        views.setFloat(R.id.widget_contrast, "setAlpha", palette.contrastOpacity)

        val originLabel = if (config.origin.isEmpty()) context.getString(R.string.config_from) else catalog.label(config.origin)
        val destLabel = if (config.dest.isEmpty()) context.getString(R.string.config_to) else catalog.label(config.dest)
        views.setTextViewText(R.id.header_origin, originLabel)
        views.setTextViewText(
            R.id.header_dest,
            if (stacked) context.getString(R.string.route_to, destLabel) else destLabel,
        )
        views.setTextColor(R.id.header_origin, palette.textPrimary)
        views.setTextColor(R.id.header_dest, palette.textPrimary)
        // ImageView blends a translucent tint into the opaque source. Apply its alpha
        // to the view separately so the wallpaper remains visible through the inset.
        views.setInt(R.id.list_surface, "setColorFilter", palette.listSurface or Color.BLACK)
        views.setFloat(R.id.list_surface, "setAlpha", Color.alpha(palette.listSurface) / 255f)
        val size = when {
            width in 1 until 150 -> 12f
            stacked -> 14f
            compact -> 15f
            else -> 16f
        }
        views.setTextViewTextSize(R.id.header_origin, TypedValue.COMPLEX_UNIT_SP, size)
        views.setTextViewTextSize(R.id.header_dest, TypedValue.COMPLEX_UNIT_SP, size)
        if (!stacked) {
            views.setInt(R.id.header_rule, "setBackgroundColor", palette.divider)
            // The launcher can reuse this header after a resize in either direction.
            views.setViewVisibility(R.id.btn_settings, if (compact) View.GONE else View.VISIBLE)
            views.setViewLayoutWidth(R.id.btn_swap, if (compact) 32f else 40f, TypedValue.COMPLEX_UNIT_DIP)
        }

        setStatus(views, palette, statusLine)

        views.setContentDescription(R.id.btn_refresh, context.getString(R.string.action_refresh))
        views.setContentDescription(R.id.btn_swap, context.getString(R.string.action_swap))
        // setColorFilter(int) overrides the layout's default tint so icons match the chosen theme.
        views.setInt(R.id.refresh_icon, "setColorFilter", palette.textPrimary)
        views.setInt(R.id.btn_swap, "setColorFilter", palette.textPrimary)

        if (!compact) {
            views.setContentDescription(R.id.btn_settings, context.getString(R.string.action_settings))
            views.setInt(R.id.btn_settings, "setColorFilter", palette.textSecondary)
        }
        return views
    }

    private fun rows(context: Context, snapshot: Snapshot?): List<DepartureItem> =
        snapshot?.items.orEmpty().ifEmpty { listOf(DepartureItem.message(emptyMessage(context, snapshot))) }

    private fun patch(context: Context, width: Int): RemoteViews {
        val stacked = needsStackedLayout(width, context.resources.configuration.fontScale)
        return RemoteViews(context.packageName, if (stacked) R.layout.widget_oncf_compact else R.layout.widget_oncf)
    }

    private fun setProgress(views: RemoteViews, context: Context, palette: WidgetPalette, busy: Boolean) {
        val white = busy && palette.textPrimary == Color.WHITE
        views.setViewVisibility(R.id.refresh_icon, if (busy) View.INVISIBLE else View.VISIBLE)
        views.setViewVisibility(R.id.refresh_light, if (white) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.refresh_dark, if (busy && !white) View.VISIBLE else View.GONE)
        val description = if (busy) R.string.status_refreshing else R.string.action_refresh
        views.setContentDescription(R.id.btn_refresh, context.getString(description))
    }

    private fun setStatus(views: RemoteViews, palette: WidgetPalette, status: Pair<String, Boolean>) {
        views.setTextViewText(R.id.header_status, status.first)
        views.setTextColor(R.id.header_status, if (status.second) palette.amber else palette.textSecondary)
    }

    private fun statusForPhase(context: Context, snapshot: Snapshot, phase: RefreshPhase?): Pair<String, Boolean> =
        when (phase) {
            RefreshPhase.QUEUED -> context.getString(R.string.status_refresh_queued) to false
            RefreshPhase.FETCHING -> context.getString(R.string.status_refreshing) to false
            null -> statusLine(context, snapshot)
        }

    /** Update the arrow and its status without touching the departure list or its scroll position. */
    internal fun updateRefreshStatus(
        context: Context,
        widgetId: Int,
        config: WidgetConfig,
        snapshot: Snapshot,
        phase: RefreshPhase?,
    ) {
        val backdrop = WidgetStore(context).renderedBackdrop(widgetId) ?: WidgetPalette.wallpaperColor(context)
        val palette = WidgetPalette.forConfig(context, config, backdrop)
        val views = patch(context, widthDp(context, widgetId))
        setProgress(views, context, palette, phase == RefreshPhase.FETCHING)
        setStatus(views, palette, statusForPhase(context, snapshot.visibleFor(config.brands), phase))
        AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(widgetId, views)
    }

    fun finishRefresh(context: Context, widgetId: Int, config: WidgetConfig, previous: Snapshot?, snapshot: Snapshot) {
        val backdrop = WidgetPalette.wallpaperColor(context)
        val palette = WidgetPalette.forConfig(context, config, backdrop)
        val renderedBackdrop = WidgetStore(context).renderedBackdrop(widgetId)
        if (renderedBackdrop == null ||
            WidgetPalette.forConfig(context, config, renderedBackdrop) != palette
        ) {
            // Update the scrim, header and every row together when the wallpaper affects contrast.
            publish(context, widgetId, config, snapshot, backdrop)
            return
        }

        val width = widthDp(context, widgetId)
        val views = patch(context, width)
        setProgress(views, context, palette, false)
        val visible = snapshot.visibleFor(config.brands)
        setStatus(views, palette, statusLine(context, visible))
        val before = rows(context, previous?.visibleFor(config.brands))
        val after = rows(context, visible)
        if (rowsChanged(before, after, config.showTrainDestination)) {
            val renderer = WidgetRows(context, palette, width, config.showTrainDestination)
            views.setRemoteAdapter(R.id.train_list, renderer.collection(after, before))
        }
        // Publish progress, freshness and all changed departures in a single launcher transaction.
        AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(widgetId, views)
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

    /** The small line under the station names after a fetch (second = warning). */
    fun statusLine(context: Context, snapshot: Snapshot): Pair<String, Boolean> {
        val updated = formatUpdated(context, snapshot.fetchedAtMs)
        val hasData = snapshot.items.any { it.kind == DepartureItem.KIND_DEPARTURE }
        return when {
            snapshot.state == FetchState.ERROR && hasData && updated.isNotEmpty() ->
                context.getString(R.string.status_offline, updated) to true
            snapshot.state == FetchState.ERROR ->
                context.getString(R.string.status_error) to true
            snapshot.delaysUnavailable ->
                context.getString(R.string.status_delays_unavailable) to true
            snapshot.state == FetchState.PARTIAL ->
                context.getString(R.string.status_partial) to true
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
        val locale = context.resources.configuration.locales[0] ?: Locale.FRENCH
        val pattern = if (whenFetched.toLocalDate() == today) "HH:mm" else "d MMM, HH:mm"
        return DateTimeFormatter.ofPattern(pattern, locale).format(whenFetched)
    }

    /** The single placeholder row shown when there are no departures to list. */
    fun emptyMessage(context: Context, snapshot: Snapshot?): String = when {
        snapshot == null -> context.getString(R.string.empty_loading)
        snapshot.state == FetchState.ERROR -> context.getString(R.string.empty_error)
        snapshot.state == FetchState.PARTIAL -> context.getString(R.string.empty_partial)
        // A placeholder snapshot (still loading, e.g. right after a swap) has no fetch time yet.
        snapshot.fetchedAtMs == 0L -> context.getString(R.string.empty_loading)
        else -> context.getString(R.string.empty_none)
    }

    /** "Al Atlas 128", or just "128" for gammes we don't know a brand for. */
    internal fun trainNumberLabel(item: DepartureItem): String {
        val brand = Brand.fromKey(item.brand)
        return if (brand == Brand.OTHER) item.train else "${brand.label} ${item.train}"
    }
}
