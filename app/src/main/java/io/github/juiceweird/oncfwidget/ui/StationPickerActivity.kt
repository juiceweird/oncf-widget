package io.github.juiceweird.oncfwidget.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.TextView
import androidx.core.view.isVisible
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.textfield.TextInputEditText
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.StationCatalog

/** Searchable list of ONCF stations (French, English and Arabic names). */
class StationPickerActivity : LocalizedActivity() {

    private lateinit var catalog: StationCatalog
    private lateinit var adapter: ArrayAdapter<StationCatalog.Station>
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private var selectedCode: String? = null
    private var firstResult = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_station_picker)
        applyEdgeToEdge(findViewById(R.id.root))

        catalog = StationCatalog.get(this)
        selectedCode = intent.getStringExtra(EXTRA_SELECTED_CODE)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.pick_default_title)
        toolbar.setNavigationOnClickListener { finish() }

        val search = findViewById<TextInputEditText>(R.id.search)
        list = findViewById(R.id.station_list)
        empty = findViewById(R.id.empty)

        adapter = object : ArrayAdapter<StationCatalog.Station>(this, R.layout.item_station, R.id.station_name, ArrayList()) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: layoutInflater.inflate(R.layout.item_station, parent, false)
                val station = getItem(position)!!
                view.findViewById<TextView>(R.id.station_name).text = station.label
                val arabic = view.findViewById<TextView>(R.id.station_ar)
                arabic.text = station.ar
                arabic.visibility = if (station.ar.isNotEmpty() && station.ar != station.rawName) View.VISIBLE else View.GONE
                view.findViewById<View>(R.id.station_selected).isVisible = station.code == selectedCode
                return view
            }
        }
        list.adapter = adapter
        list.emptyView = empty
        list.setOnItemClickListener { _, _, position, _ ->
            val station = adapter.getItem(position) ?: return@setOnItemClickListener
            setResult(RESULT_OK, Intent().putExtra(EXTRA_CODE, station.code))
            finish()
        }
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
            }

            override fun onScroll(view: AbsListView, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) = Unit
        })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = show(s?.toString().orEmpty())
        })

        show("")
    }

    private fun show(query: String) {
        val results = catalog.search(query)
        adapter.setNotifyOnChange(false)
        adapter.clear()
        adapter.addAll(results)
        adapter.notifyDataSetChanged()
        empty.text = if (results.isEmpty()) getString(R.string.pick_no_results, query.trim()) else ""

        if (firstResult && query.isBlank() && selectedCode != null) {
            // Open scrolled to the station that is currently selected.
            val index = results.indexOfFirst { it.code == selectedCode }
            if (index > 0) list.setSelection((index - 2).coerceAtLeast(0))
        }
        firstResult = false
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(list.windowToken, 0)
    }

    companion object {
        const val EXTRA_TITLE = "io.github.juiceweird.oncfwidget.extra.PICKER_TITLE"
        const val EXTRA_SELECTED_CODE = "io.github.juiceweird.oncfwidget.extra.SELECTED_CODE"
        const val EXTRA_CODE = "io.github.juiceweird.oncfwidget.extra.CODE"
    }
}
