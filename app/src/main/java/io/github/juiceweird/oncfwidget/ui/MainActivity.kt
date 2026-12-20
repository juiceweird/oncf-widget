package io.github.juiceweird.oncfwidget.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.StationCatalog
import io.github.juiceweird.oncfwidget.widget.RefreshWorker
import io.github.juiceweird.oncfwidget.widget.RecheckScheduler
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetStore
import io.github.juiceweird.oncfwidget.widget.WidgetViews

/**
 * Opened from the app icon: lets you place the widget and lists every widget currently on the
 * home screen so each one can be edited or refreshed.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var store: WidgetStore
    private lateinit var widgetsContainer: LinearLayout
    private lateinit var noWidgets: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val rerender = Runnable { if (!isFinishing && !isDestroyed) renderWidgets() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyEdgeToEdge(findViewById(R.id.root))
        store = WidgetStore(this)
        widgetsContainer = findViewById(R.id.widgets_container)
        noWidgets = findViewById(R.id.no_widgets)

        findViewById<MaterialButton>(R.id.btn_add).setOnClickListener { addWidget() }
        if (!AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported) {
            findViewById<TextView>(R.id.pin_hint).visibility = View.VISIBLE
        }
    }

    override fun onResume() {
        super.onResume()
        renderWidgets()
    }

    override fun onDestroy() {
        handler.removeCallbacks(rerender)
        super.onDestroy()
    }

    private fun addWidget() {
        val manager = AppWidgetManager.getInstance(this)
        if (manager.isRequestPinAppWidgetSupported) {
            val requested = manager.requestPinAppWidget(WidgetViews.provider(this), null, null)
            val message = if (requested) R.string.toast_pin_prompt else R.string.toast_pin_failed
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, R.string.toast_pin_unsupported, Toast.LENGTH_LONG).show()
        }
    }

    private fun renderWidgets() {
        widgetsContainer.removeAllViews()
        val ids = WidgetViews.placedWidgetIds(this)
        noWidgets.visibility = if (ids.isEmpty()) View.VISIBLE else View.GONE
        val catalog = StationCatalog.get(this)
        val now = System.currentTimeMillis()

        for (widgetId in ids) {
            val config = store.config(widgetId) ?: WidgetConfig.DEFAULT
            val snapshot = store.snapshot(widgetId)
            val card = layoutInflater.inflate(R.layout.item_widget, widgetsContainer, false)

            card.findViewById<TextView>(R.id.widget_route).text =
                getString(R.string.card_route, catalog.label(config.origin), catalog.label(config.dest))

            val next = snapshot?.items?.firstOrNull {
                !it.isDivider && it.kind == DepartureItem.KIND_DEPARTURE
            }
            card.findViewById<TextView>(R.id.widget_next).text = when {
                snapshot == null -> getString(R.string.card_loading)
                next != null && next.delayed -> getString(R.string.card_next_delayed, next.expectedText, next.delayMinutes)
                next != null -> getString(R.string.card_next, next.expectedText)
                snapshot.state == FetchState.ERROR -> getString(R.string.status_error)
                else -> getString(R.string.card_none)
            }

            val updated = WidgetViews.formatUpdated(this, snapshot?.fetchedAtMs ?: 0L, now)
            val autoCheck = snapshot?.nextExpectedMs
                ?.let { RecheckScheduler.triggerAt(it, now) }
                ?.let { WidgetViews.formatUpdated(this, it, now) }
            card.findViewById<TextView>(R.id.widget_updated).text = when {
                updated.isNotEmpty() && autoCheck != null ->
                    getString(R.string.card_updated_auto, updated, autoCheck)
                updated.isNotEmpty() -> getString(R.string.card_updated, updated)
                autoCheck != null -> getString(R.string.card_auto, autoCheck)
                else -> getString(R.string.card_never)
            }

            card.findViewById<View>(R.id.btn_card_edit).setOnClickListener { openConfig(widgetId) }
            card.findViewById<View>(R.id.btn_card_refresh).setOnClickListener { refresh(widgetId) }
            widgetsContainer.addView(card)
        }
    }

    private fun openConfig(widgetId: Int) {
        startActivity(
            Intent(this, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        )
    }

    private fun refresh(widgetId: Int) {
        val config = store.config(widgetId) ?: WidgetConfig.DEFAULT
        val snapshot = store.snapshot(widgetId) ?: Snapshot(origin = config.origin, dest = config.dest)
        WidgetViews.update(this, widgetId, config, snapshot, refreshing = true)
        RefreshWorker.enqueue(this, widgetId)
        Toast.makeText(this, R.string.toast_refreshing, Toast.LENGTH_SHORT).show()
        handler.removeCallbacks(rerender)
        handler.postDelayed(rerender, 3_000)
    }
}
