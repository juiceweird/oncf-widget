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
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.slider.Slider
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.StationCatalog
import io.github.juiceweird.oncfwidget.widget.RefreshWorker
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetStore
import io.github.juiceweird.oncfwidget.widget.WidgetTheme
import io.github.juiceweird.oncfwidget.widget.WidgetViews
import kotlin.math.roundToInt

/**
 * Per-widget settings: both stations, direction, which train brands to show, and the glass card's
 * light/dark theme and opacity. Also opened by the launcher's long-press "Settings" item and as
 * the first-placement configuration activity.
 */
class WidgetConfigActivity : AppCompatActivity() {

    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var store: WidgetStore
    private lateinit var preview: WidgetPreview
    private var origin: String = WidgetConfig.DEFAULT.origin
    private var dest: String = WidgetConfig.DEFAULT.dest
    private var hadConfig: Boolean = false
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

        store = WidgetStore(this)
        val storedConfig = store.config(widgetId)
        hadConfig = storedConfig != null
        // A widget being placed for the first time may not be in the bound list yet, so only
        // reject a missing widget when it already had settings (it was removed while opening this).
        if (widgetId !in WidgetViews.placedWidgetIds(this) && storedConfig != null) {
            Toast.makeText(this, R.string.toast_widget_gone, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val config = savedInstanceState?.getString("draft")?.let(WidgetConfig::fromJson)
            ?: storedConfig ?: WidgetConfig.DEFAULT
        pickedField = savedInstanceState?.getString("pickedField")
        preview = WidgetPreview(findViewById(R.id.widget_preview), widgetId, store.snapshot(widgetId))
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
        findViewById<Chip>(R.id.chip_theme_auto).isChecked = config.theme == WidgetTheme.AUTO
        findViewById<Chip>(R.id.chip_theme_light).isChecked = config.theme == WidgetTheme.LIGHT
        findViewById<Chip>(R.id.chip_theme_dark).isChecked = config.theme == WidgetTheme.DARK
        findViewById<Chip>(R.id.chip_theme_glass).isChecked = config.theme == WidgetTheme.GLASS

        val opacity = WidgetConfig.snapOpacity(config.opacity)
        val opacityLabel = findViewById<TextView>(R.id.opacity_value)
        val opacitySlider = findViewById<Slider>(R.id.opacity_slider)
        opacitySlider.value = opacity.toFloat()
        opacityLabel.text = getString(R.string.config_opacity_value, opacity)
        opacitySlider.addOnChangeListener { _, value, _ ->
            opacityLabel.text = getString(R.string.config_opacity_value, value.roundToInt())
            preview.setOpacity(value.roundToInt())
        }

        findViewById<ChipGroup>(R.id.chip_group).setOnCheckedStateChangeListener { _, _ ->
            preview.render(draft())
        }
        findViewById<ChipGroup>(R.id.theme_group).setOnCheckedStateChangeListener { _, ids ->
            if (R.id.chip_theme_glass in ids) {
                opacitySlider.value = WidgetConfig.MIN_OPACITY.toFloat()
            }
            preview.render(draft())
        }
        findViewById<View>(R.id.btn_cancel).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btn_save).setOnClickListener { save() }
        renderStations()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("draft", draft().toJson())
        outState.putString("pickedField", pickedField)
        super.onSaveInstanceState(outState)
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
        preview.render(draft())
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

    private fun selectedTheme(): WidgetTheme = when {
        findViewById<Chip>(R.id.chip_theme_light).isChecked -> WidgetTheme.LIGHT
        findViewById<Chip>(R.id.chip_theme_dark).isChecked -> WidgetTheme.DARK
        findViewById<Chip>(R.id.chip_theme_glass).isChecked -> WidgetTheme.GLASS
        else -> WidgetTheme.AUTO
    }

    private fun draft() = WidgetConfig(
        origin = origin,
        dest = dest,
        brands = selectedBrands(),
        theme = selectedTheme(),
        opacity = WidgetConfig.snapOpacity(findViewById<Slider>(R.id.opacity_slider).value.roundToInt()),
    )

    private fun save() {
        if (origin == dest) {
            Toast.makeText(this, R.string.error_same_station, Toast.LENGTH_SHORT).show()
            return
        }
        val newConfig = draft()
        val brands = newConfig.brands
        if (brands.isEmpty()) {
            Toast.makeText(this, R.string.error_no_brand, Toast.LENGTH_SHORT).show()
            return
        }
        if (widgetId !in WidgetViews.placedWidgetIds(this) && store.config(widgetId) != null) {
            Toast.makeText(this, R.string.toast_widget_gone, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val previousConfig = store.config(widgetId)
        val previous = store.snapshot(widgetId)
        val sameDirection = previous != null && previous.origin == origin && previous.dest == dest
        // Keep showing the current list when only filters or looks changed; otherwise it belongs to
        // the old route and must not linger under the new station names.
        val snapshot = if (sameDirection) previous!! else Snapshot(origin = origin, dest = dest)
        store.saveConfig(widgetId, newConfig)
        if (!sameDirection) store.saveSnapshot(widgetId, snapshot)

        // A widget being reconfigured (long-press Settings) already has a stored config, even
        // though the launcher sends ACTION_APPWIDGET_CONFIGURE for that too.
        val initialPlacement = !hadConfig
        val appearanceOnly = !initialPlacement &&
            previousConfig != null &&
            previousConfig.origin == origin &&
            previousConfig.dest == dest &&
            previousConfig.brands == brands &&
            previous != null && previous.fetchedAtMs > 0L
        if (appearanceOnly) {
            // Only the glass changed: repaint in place, no network call needed.
            WidgetViews.update(this, widgetId, newConfig, snapshot)
        } else {
            WidgetViews.update(this, widgetId, newConfig, snapshot, refreshing = true)
            RefreshWorker.enqueue(this, widgetId)
        }
        // The launcher needs RESULT_OK to keep a widget placed for the first time; harmless otherwise.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }

    companion object {
        private const val FIELD_ORIGIN = "origin"
        private const val FIELD_DEST = "dest"
    }
}
