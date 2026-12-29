package io.github.juiceweird.oncfwidget.ui

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.StationCatalog
import io.github.juiceweird.oncfwidget.widget.RefreshWorker
import io.github.juiceweird.oncfwidget.widget.RecheckScheduler
import io.github.juiceweird.oncfwidget.widget.WidgetStore
import io.github.juiceweird.oncfwidget.widget.WidgetViews

/**
 * Opened from the app icon: lets you place the widget and lists every widget currently on the
 * home screen so each one can be edited or refreshed.
 */
class MainActivity : LocalizedActivity() {

    private lateinit var store: WidgetStore
    private lateinit var widgetsContainer: LinearLayout
    private lateinit var noWidgets: TextView

    /** Re-renders the cards as soon as a background refresh finishes while this screen is open. */
    private val refreshDone = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == RefreshWorker.ACTION_UPDATED) renderWidgets()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        LanguageChoice.bindToolbarFlags(this)
        applyEdgeToEdge(findViewById(R.id.root))
        store = WidgetStore(this)
        widgetsContainer = findViewById(R.id.widgets_container)
        noWidgets = findViewById(R.id.no_widgets)

        findViewById<MaterialButton>(R.id.btn_add).setOnClickListener { addWidget() }
        findViewById<View>(R.id.btn_widget_help).setOnClickListener { WidgetHelpDialog.showGuide(this) }
        findViewById<MaterialSwitch>(R.id.backup_feed).apply {
            isChecked = store.useBackupFeed
            setOnCheckedChangeListener { _, enabled ->
                store.useBackupFeed = enabled
                WidgetViews.placedWidgetIds(this@MainActivity).forEach { widgetId ->
                    if (store.config(widgetId) != null) RefreshWorker.enqueue(this@MainActivity, widgetId)
                }
            }
        }
        if (!AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported) {
            findViewById<TextView>(R.id.pin_hint).visibility = View.VISIBLE
        }
    }

    override fun onLanguageReady() {
        WidgetHelpDialog.offerOnFirstLaunch(this)
    }

    override fun onResume() {
        super.onResume()
        renderWidgets()
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            refreshDone,
            IntentFilter(RefreshWorker.ACTION_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStop() {
        unregisterReceiver(refreshDone)
        super.onStop()
    }

    internal fun addWidget(guided: Boolean = false) {
        startActivity(
            Intent(this, WidgetConfigActivity::class.java)
                .putExtra(WidgetConfigActivity.EXTRA_PRE_PIN, true)
                .putExtra(WidgetConfigActivity.EXTRA_GUIDED_SETUP, guided)
        )
    }

    private fun renderWidgets() {
        widgetsContainer.removeAllViews()
        val ids = WidgetViews.placedWidgetIds(this)
        noWidgets.visibility = if (ids.isEmpty()) View.VISIBLE else View.GONE
        val catalog = StationCatalog.get(this)
        val now = System.currentTimeMillis()

        for (widgetId in ids) {
            val config = store.config(widgetId)
            val snapshot = config?.let { store.snapshot(widgetId)?.visibleFor(it.brands) }
            val card = layoutInflater.inflate(R.layout.item_widget, widgetsContainer, false)

            card.findViewById<TextView>(R.id.widget_route).text = if (config != null) {
                getString(R.string.card_route, catalog.label(config.origin), catalog.label(config.dest))
            } else getString(R.string.status_choose_stations)

            val next = snapshot?.items?.firstOrNull {
                !it.isDivider && it.kind == DepartureItem.KIND_DEPARTURE
            }
            // A placeholder snapshot (after a swap or route change) has no fetch time yet.
            val loading = snapshot == null ||
                (snapshot.fetchedAtMs == 0L && snapshot.state != FetchState.ERROR)
            card.findViewById<TextView>(R.id.widget_next).text = when {
                config == null -> ""
                next != null && next.delayed -> getString(R.string.card_next_delayed, next.delayMinutes)
                next != null -> getString(R.string.card_next)
                loading -> getString(R.string.card_loading)
                snapshot?.state == FetchState.ERROR -> getString(R.string.status_error)
                snapshot?.state == FetchState.PARTIAL -> getString(R.string.status_partial)
                else -> getString(R.string.card_none)
            }
            card.findViewById<TextView>(R.id.widget_next_time).apply {
                text = next?.expectedText.orEmpty()
                visibility = if (next == null) View.GONE else View.VISIBLE
            }

            val updated = WidgetViews.formatUpdated(this, snapshot?.fetchedAtMs ?: 0L, now)
            val autoCheck = RecheckScheduler.triggerAt(snapshot, now)
                ?.let { WidgetViews.formatUpdated(this, it, now) }
            card.findViewById<TextView>(R.id.widget_updated).text = when {
                snapshot?.delaysUnavailable == true && snapshot.state == FetchState.PARTIAL ->
                    getString(R.string.status_delays_unavailable)
                snapshot?.state == FetchState.PARTIAL && next != null -> getString(R.string.status_partial)
                updated.isNotEmpty() && autoCheck != null ->
                    getString(R.string.card_updated_auto, updated, autoCheck)
                updated.isNotEmpty() -> getString(R.string.card_updated, updated)
                autoCheck != null -> getString(R.string.card_auto, autoCheck)
                else -> getString(R.string.card_never)
            }

            card.findViewById<View>(R.id.btn_card_edit).setOnClickListener { openConfig(widgetId) }
            card.findViewById<View>(R.id.btn_card_refresh).apply {
                isEnabled = config != null
                setOnClickListener { refresh(widgetId) }
            }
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
        RefreshWorker.enqueue(this, widgetId)
        Toast.makeText(this, R.string.toast_refreshing, Toast.LENGTH_SHORT).show()
    }
}
