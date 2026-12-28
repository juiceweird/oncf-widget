package io.github.juiceweird.oncfwidget.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.children
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.StationCatalog
import io.github.juiceweird.oncfwidget.widget.RecheckScheduler
import io.github.juiceweird.oncfwidget.widget.RefreshWorker
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetPin
import io.github.juiceweird.oncfwidget.widget.WidgetStore
import io.github.juiceweird.oncfwidget.widget.WidgetTheme
import io.github.juiceweird.oncfwidget.widget.WidgetViews
import kotlin.math.roundToInt

/**
 * Per-widget settings: both stations, direction, which train brands to show, and the glass card's
 * light/dark theme and opacity. Also opened by the launcher's long-press "Settings" item and as
 * the first-placement configuration activity.
 */
class WidgetConfigActivity : LocalizedActivity() {

    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var prePin = false
    private lateinit var store: WidgetStore
    private lateinit var preview: WidgetPreview
    private var origin = ""
    private var dest = ""
    private var hadConfig: Boolean = false
    private var pickedField: String? = null
    private var previewVisible = false
    private var guidedSetup = false

    private val stationPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val code = result.data?.getStringExtra(StationPickerActivity.EXTRA_CODE) ?: return@registerForActivityResult
        when (pickedField) {
            FIELD_ORIGIN -> origin = code
            FIELD_DEST -> dest = code
        }
        renderStations()
        renderGuidance(reveal = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prePin = intent.getBooleanExtra(EXTRA_PRE_PIN, false)
        guidedSetup = prePin && intent.getBooleanExtra(EXTRA_GUIDED_SETUP, false)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (!prePin && widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContentView(R.layout.activity_config)
        applyEdgeToEdge(findViewById(R.id.root))

        store = WidgetStore(this)
        val storedConfig = if (prePin) null else store.config(widgetId)
        hadConfig = storedConfig != null
        // A widget being placed for the first time may not be in the bound list yet, so only
        // reject a missing widget when it already had settings (it was removed while opening this).
        if (!prePin && widgetId !in WidgetViews.placedWidgetIds(this) && storedConfig != null) {
            Toast.makeText(this, R.string.toast_widget_gone, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val config = savedInstanceState?.getString("draft")?.let { WidgetConfig.fromJson(it, allowIncomplete = true) }
            ?: storedConfig ?: WidgetConfig.DEFAULT
        pickedField = savedInstanceState?.getString("pickedField")
        preview = WidgetPreview(
            findViewById(R.id.widget_preview),
            widgetId.takeUnless { prePin || it == AppWidgetManager.INVALID_APPWIDGET_ID },
            if (prePin) null else store.snapshot(widgetId),
        )
        origin = config.origin
        dest = config.dest

        findViewById<MaterialToolbar>(R.id.toolbar).apply {
            title = getString(if (prePin) R.string.config_add_title else R.string.config_title)
            setNavigationOnClickListener { finish() }
        }
        findViewById<TextView>(R.id.size_hint).visibility = if (prePin) View.VISIBLE else View.GONE
        if (guidedSetup) styleGuidedStationButtons()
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
        findViewById<Chip>(R.id.chip_theme_light).isChecked = config.theme == WidgetTheme.LIGHT
        findViewById<Chip>(R.id.chip_theme_dark).isChecked = config.theme == WidgetTheme.DARK

        val opacity = WidgetConfig.snapOpacity(config.opacity)
        val opacityLabel = findViewById<TextView>(R.id.opacity_value)
        val opacitySlider = findViewById<Slider>(R.id.opacity_slider)
        opacitySlider.value = opacity.toFloat()
        opacityLabel.text = getString(R.string.config_opacity_value, opacity)
        opacitySlider.addOnChangeListener { _, value, _ ->
            opacityLabel.text = getString(R.string.config_opacity_value, value.roundToInt())
            preview.setOpacity(value.roundToInt())
        }

        findViewById<ChipGroup>(R.id.chip_group).setOnCheckedStateChangeListener { _, _ -> renderPreview() }
        findViewById<ChipGroup>(R.id.theme_group).setOnCheckedStateChangeListener { _, _ -> renderPreview() }
        findViewById<MaterialSwitch>(R.id.show_train_destination).apply {
            isChecked = config.showTrainDestination
            setOnCheckedChangeListener { _, _ -> renderPreview() }
        }
        previewVisible = savedInstanceState?.getBoolean("previewVisible") == true
        setPreviewVisible(previewVisible)
        findViewById<View>(R.id.toggle_widget_preview).setOnClickListener { setPreviewVisible(!previewVisible, reveal = true) }
        findViewById<View>(R.id.btn_cancel).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btn_save).apply {
            if (prePin) setText(if (guidedSetup) R.string.widget_help_add_action else R.string.config_add_to_home)
            setOnClickListener { save() }
        }
        renderStations()
        renderGuidance()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("draft", draft().toJson())
        outState.putString("pickedField", pickedField)
        outState.putBoolean("previewVisible", previewVisible)
        super.onSaveInstanceState(outState)
    }

    private fun openPicker(field: String) {
        pickedField = field
        val isOrigin = field == FIELD_ORIGIN
        val intent = Intent(this, StationPickerActivity::class.java)
            .putExtra(StationPickerActivity.EXTRA_TITLE, getString(if (isOrigin) R.string.pick_origin_title else R.string.pick_dest_title))
            .putExtra(StationPickerActivity.EXTRA_SELECTED_CODE, (if (isOrigin) origin else dest).ifEmpty { null })
        stationPicker.launch(intent)
    }

    private fun renderStations() {
        val catalog = StationCatalog.get(this)
        bindStation(R.id.origin_name, R.id.origin_sub, origin, catalog)
        bindStation(R.id.dest_name, R.id.dest_sub, dest, catalog)
        val hasStations = origin.isNotEmpty() && dest.isNotEmpty()
        findViewById<View>(R.id.btn_swap_route).isEnabled = hasStations
        findViewById<View>(R.id.btn_save).isEnabled = hasStations
        renderPreview()
    }

    private fun styleGuidedStationButtons() {
        findViewById<MaterialCardView>(R.id.route_card).apply {
            setCardBackgroundColor(Color.TRANSPARENT)
            strokeWidth = 0
            clipToOutline = false
        }
        findViewById<View>(R.id.route_divider).isVisible = false
        findViewById<View>(R.id.row_origin).setBackgroundResource(R.drawable.bg_guided_station_button)
        findViewById<View>(R.id.row_dest).apply {
            setBackgroundResource(R.drawable.bg_guided_station_button)
            updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = resources.getDimensionPixelSize(R.dimen.guided_station_button_gap)
            }
        }
        for (labelId in intArrayOf(R.id.origin_label, R.id.destination_label)) {
            findViewById<TextView>(labelId).apply {
                setTypeface(typeface, Typeface.BOLD)
                textSize = 14f
            }
        }
    }

    private fun renderGuidance(reveal: Boolean = false) {
        if (!guidedSetup) return

        val (targetId, messageId) = when {
            origin.isEmpty() -> R.id.row_origin to R.string.widget_help_step_departure
            dest.isEmpty() -> R.id.row_dest to R.string.widget_help_step_arrival
            origin == dest -> R.id.row_dest to R.string.widget_help_step_different_station
            else -> R.id.btn_save to R.string.widget_help_step_add
        }
        findViewById<TextView>(R.id.guided_setup_hint).apply {
            setText(messageId)
            isVisible = true
        }
        findViewById<TextView>(R.id.origin_label).setText(
            if (targetId == R.id.row_origin) R.string.widget_help_departure_action else R.string.config_from,
        )
        findViewById<TextView>(R.id.destination_label).setText(
            if (targetId == R.id.row_dest) R.string.widget_help_arrival_action else R.string.config_to,
        )
        val choosingStation = targetId != R.id.btn_save
        findViewById<ViewGroup>(R.id.config_content).children.forEach { child ->
            val emphasized = child.id == R.id.guided_setup_hint ||
                (choosingStation && child.id == R.id.route_card)
            child.alpha = if (emphasized) 1f else GUIDANCE_DIMMED_ALPHA
        }
        findViewById<View>(R.id.toolbar).alpha = GUIDANCE_DIMMED_ALPHA
        findViewById<View>(R.id.btn_cancel).alpha = GUIDANCE_DIMMED_ALPHA
        for (id in intArrayOf(R.id.row_origin, R.id.row_dest, R.id.btn_save)) {
            findViewById<View>(id).apply {
                isActivated = id == targetId
                // During the add step, the whole route card is already dimmed.
                alpha = if (choosingStation && !isActivated) GUIDANCE_DIMMED_ALPHA else 1f
                stateDescription = if (isActivated) getString(R.string.widget_help_next_step) else null
            }
        }
        if (reveal && choosingStation) {
            findViewById<View>(targetId).doOnLayout { target ->
                target.requestRectangleOnScreen(Rect(0, 0, target.width, target.height))
            }
        }
    }

    private fun renderPreview() {
        if (previewVisible) preview.render(draft())
    }

    private fun setPreviewVisible(visible: Boolean, reveal: Boolean = false) {
        previewVisible = visible
        val host = findViewById<View>(R.id.widget_preview)
        host.isVisible = visible
        findViewById<MaterialButton>(R.id.toggle_widget_preview).setText(
            if (visible) R.string.config_hide_preview else R.string.config_show_preview,
        )
        if (!visible || !reveal) return

        renderPreview()
        host.doOnLayout {
            if (previewVisible) host.requestRectangleOnScreen(Rect(0, 0, host.width, host.height))
        }
    }

    private fun bindStation(nameId: Int, subId: Int, code: String, catalog: StationCatalog) {
        findViewById<TextView>(nameId).text = if (code.isEmpty()) getString(R.string.pick_default_title) else catalog.label(code)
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
        findViewById<Chip>(R.id.chip_theme_dark).isChecked -> WidgetTheme.DARK
        else -> WidgetTheme.LIGHT
    }

    private fun draft() = WidgetConfig(
        origin = origin,
        dest = dest,
        brands = selectedBrands(),
        theme = selectedTheme(),
        opacity = WidgetConfig.snapOpacity(findViewById<Slider>(R.id.opacity_slider).value.roundToInt()),
        showTrainDestination = findViewById<MaterialSwitch>(R.id.show_train_destination).isChecked,
    )

    private fun save() {
        val newConfig = draft()
        if (!newConfig.hasStations) return
        if (origin == dest) {
            Toast.makeText(this, R.string.error_same_station, Toast.LENGTH_SHORT).show()
            return
        }
        val brands = newConfig.brands
        if (brands.isEmpty()) {
            Toast.makeText(this, R.string.error_no_brand, Toast.LENGTH_SHORT).show()
            return
        }
        if (prePin) {
            val manager = AppWidgetManager.getInstance(this)
            val requested = manager.isRequestPinAppWidgetSupported && WidgetPin.request(this, newConfig)
            val message = if (requested) R.string.toast_pin_prompt else R.string.toast_pin_failed
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            if (requested) finish()
            return
        }
        if (widgetId !in WidgetViews.placedWidgetIds(this) && store.config(widgetId) != null) {
            Toast.makeText(this, R.string.toast_widget_gone, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val previousConfig = store.config(widgetId)
        val previous = store.snapshot(widgetId)?.takeIf { it.origin == origin && it.dest == dest }
        val snapshot = previous ?: Snapshot(origin = origin, dest = dest)
        store.saveConfig(widgetId, newConfig)
        if (previous == null) store.saveSnapshot(widgetId, snapshot)
        RecheckScheduler.schedule(this, widgetId, snapshot.visibleFor(brands))

        // A widget being reconfigured (long-press Settings) already has a stored config, even
        // though the launcher sends ACTION_APPWIDGET_CONFIGURE for that too.
        val initialPlacement = !hadConfig
        val needsDestinations = newConfig.showTrainDestination && previousConfig?.showTrainDestination != true &&
            snapshot.items.none { it.finalStationCode != null }
        val appearanceOnly = !initialPlacement && !needsDestinations &&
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
        const val EXTRA_PRE_PIN = "io.github.juiceweird.oncfwidget.extra.PRE_PIN"
        internal const val EXTRA_GUIDED_SETUP = "io.github.juiceweird.oncfwidget.extra.GUIDED_SETUP"
        private const val FIELD_ORIGIN = "origin"
        private const val FIELD_DEST = "dest"
        private const val GUIDANCE_DIMMED_ALPHA = 0.55f
    }
}
