package io.github.juiceweird.oncfwidget.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.chip.Chip
import com.google.android.material.button.MaterialButton
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.StationCatalog
import io.github.juiceweird.oncfwidget.widget.RefreshWorker
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetStore
import io.github.juiceweird.oncfwidget.widget.WidgetViews

/** Per-widget settings: both stations, direction and which train brands to show. */
class WidgetConfigActivity : AppCompatActivity() {

    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var store: WidgetStore
    private var origin: String = WidgetConfig.DEFAULT.origin
    private var dest: String = WidgetConfig.DEFAULT.dest
    private var pickedField: String? = null

    private val stationPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val code = result.data?.getStringExtra(StationPickerActivity.EXTRA_CODE) ?: return@registerForActivityResult
        when (pickedField) {
            FIELD_ORIGIN -> origin = code
            FIELD_DEST -> dest = code
        }
        renderStations()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContentView(R.layout.activity_config)
        applyEdgeToEdge(findViewById(R.id.root))

        if (widgetId !in WidgetViews.placedWidgetIds(this)) {
            // The widget was removed while this screen was being opened.
            Toast.makeText(this, R.string.toast_widget_gone, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        store = WidgetStore(this)
        val config = store.config(widgetId) ?: WidgetConfig.DEFAULT
        origin = config.origin
        dest = config.dest

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }
        findViewById<View>(R.id.row_origin).setOnClickListener { openPicker(FIELD_ORIGIN) }
        findViewById<View>(R.id.row_dest).setOnClickListener { openPicker(FIELD_DEST) }
        findViewById<View>(R.id.btn_swap_route).setOnClickListener {
            val previousOrigin = origin
            origin = dest
            dest = previousOrigin
            renderStations()
        }
        findViewById<Chip>(R.id.chip_tnr).isChecked = Brand.TNR in config.brands
        findViewById<Chip>(R.id.chip_atlas).isChecked = Brand.AL_ATLAS in config.brands
        findViewById<Chip>(R.id.chip_boraq).isChecked = Brand.AL_BORAQ in config.brands
        findViewById<MaterialButton>(R.id.btn_save).setOnClickListener { save() }

        renderStations()
    }

    private fun openPicker(field: String) {
        pickedField = field
        val isOrigin = field == FIELD_ORIGIN
        val intent = Intent(this, StationPickerActivity::class.java)
            .putExtra(StationPickerActivity.EXTRA_TITLE, getString(if (isOrigin) R.string.pick_origin_title else R.string.pick_dest_title))
            .putExtra(StationPickerActivity.EXTRA_SELECTED_CODE, if (isOrigin) origin else dest)
        stationPicker.launch(intent)
    }

    private fun renderStations() {
        val catalog = StationCatalog.get(this)
        bindStation(R.id.origin_name, R.id.origin_sub, origin, catalog)
        bindStation(R.id.dest_name, R.id.dest_sub, dest, catalog)
    }

    private fun bindStation(nameId: Int, subId: Int, code: String, catalog: StationCatalog) {
        findViewById<TextView>(nameId).text = catalog.label(code)
        val station = catalog.station(code)
        val arabic = station?.ar.orEmpty()
        val sub = findViewById<TextView>(subId)
        sub.text = arabic
        sub.visibility = if (arabic.isNotEmpty() && arabic != station?.rawName) TextView.VISIBLE else TextView.GONE
    }

    private fun selectedBrands(): Set<Brand> = buildSet {
        if (findViewById<Chip>(R.id.chip_tnr).isChecked) add(Brand.TNR)
        if (findViewById<Chip>(R.id.chip_atlas).isChecked) add(Brand.AL_ATLAS)
        if (findViewById<Chip>(R.id.chip_boraq).isChecked) add(Brand.AL_BORAQ)
    }

    private fun save() {
        if (origin == dest) {
            Toast.makeText(this, R.string.error_same_station, Toast.LENGTH_SHORT).show()
            return
        }
        val brands = selectedBrands()
        if (brands.isEmpty()) {
            Toast.makeText(this, R.string.error_no_brand, Toast.LENGTH_SHORT).show()
            return
        }
        if (widgetId !in WidgetViews.placedWidgetIds(this)) {
            Toast.makeText(this, R.string.toast_widget_gone, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val newConfig = WidgetConfig(origin = origin, dest = dest, brands = brands)
        val previous = store.snapshot(widgetId)
        val sameDirection = previous != null && previous.origin == origin && previous.dest == dest
        // Keep showing the current list when only filters changed; otherwise it belongs to the
        // old route and must not linger under the new station names.
        val snapshot = if (sameDirection) previous!! else Snapshot(origin = origin, dest = dest)
        store.saveConfig(widgetId, newConfig)
        if (!sameDirection) store.saveSnapshot(widgetId, snapshot)
        WidgetViews.update(this, widgetId, newConfig, snapshot, refreshing = true)
        RefreshWorker.enqueue(this, widgetId)
        finish()
    }

    companion object {
        private const val FIELD_ORIGIN = "origin"
        private const val FIELD_DEST = "dest"
    }
}
