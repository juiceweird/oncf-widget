package io.github.juiceweird.oncfwidget.ui

import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ListView
import androidx.core.view.doOnLayout
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.DeparturePlanner
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetPalette
import io.github.juiceweird.oncfwidget.widget.WidgetRows
import io.github.juiceweird.oncfwidget.widget.WidgetViews
import kotlin.math.roundToInt

/** A local rendering of the draft. Rendering never writes settings. */
internal class WidgetPreview(
    private val host: FrameLayout,
    widgetId: Int?,
    private val snapshot: Snapshot?,
) {
    private val context = host.context.applicationContext
    private val options = widgetId?.let { AppWidgetManager.getInstance(context).getAppWidgetOptions(it) } ?: Bundle()
    private val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 340
    private val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 180
    private val sampleStart = System.currentTimeMillis()
    private var displayed: WidgetConfig? = null

    init {
        val screenHeight = context.resources.configuration.screenHeightDp
        host.layoutParams.height = px((screenHeight * 0.28f).roundToInt().coerceAtMost(264))
    }

    private fun px(dp: Int) = (context.resources.displayMetrics.density * dp).roundToInt()

    fun setOpacity(percent: Int) {
        val previous = displayed ?: return
        val next = previous.copy(opacity = percent)
        val before = WidgetPalette.forConfig(context, previous)
        val after = WidgetPalette.forConfig(context, next)
        if (before.copy(opacity = after.opacity) != after) {
            render(next)
            return
        }
        displayed = next
        host.findViewById<View>(R.id.widget_bg)?.alpha = percent / 100f
    }

    fun render(config: WidgetConfig) {
        displayed = config
        val cached = snapshot?.takeIf { it.origin == config.origin && it.dest == config.dest }
        val items = cached?.items.orEmpty().filter { item ->
            val brand = Brand.fromKey(item.brand)
            item.isDivider || brand == Brand.OTHER || brand in config.brands
        }.dropLastWhile { it.isDivider }
        val hasData = cached != null && items.any { it.kind == DepartureItem.KIND_DEPARTURE }
        val status = when {
            config.brands.isEmpty() -> context.getString(R.string.error_no_brand) to true
            hasData -> WidgetViews.statusLine(context, checkNotNull(cached), false)
            else -> context.getString(R.string.preview_sample) to false
        }
        val rows = when {
            config.brands.isEmpty() -> emptyList()
            hasData -> items
            else -> samples(config.brands.toList())
        }
        val renderer = WidgetRows(context, config, width)
        val card = WidgetViews.header(context, width, config, status).apply(context, host)
        card.findViewById<ListView>(R.id.train_list).adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(position: Int) = rows[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                renderer.render(getItem(position)).apply(context, parent)
        }
        host.removeAllViews()
        host.addView(card, FrameLayout.LayoutParams(px(width), px(height), Gravity.CENTER))
        // Measure at the launcher's size first so station truncation and row density match.
        host.doOnLayout {
            val scale = minOf(1f, (host.width - px(32)).toFloat() / px(width),
                (host.height - px(32)).toFloat() / px(height))
            card.scaleX = scale
            card.scaleY = scale
        }
    }

    private fun samples(brands: List<Brand>) = List(6) { index ->
        val time = sampleStart + (12 + index * 24) * 60_000L
        DepartureItem(
            train = (101 + index * 2).toString(),
            brand = brands[index % brands.size].key,
            expectedMs = time,
            expectedText = DeparturePlanner.formatTime(time),
        )
    }
}
