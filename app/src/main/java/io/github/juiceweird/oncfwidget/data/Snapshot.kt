package io.github.juiceweird.oncfwidget.data

import org.json.JSONArray
import org.json.JSONObject

enum class FetchState { OK, PARTIAL, ERROR }

/** One rendered line of the widget list: a train, a "Tomorrow" divider, or a placeholder message. */
data class DepartureItem(
    val kind: String = KIND_DEPARTURE,
    val train: String = "",
    val brand: String = "",
    val gamme: String = "",
    val scheduledMs: Long = 0L,
    val expectedMs: Long = 0L,
    val delayed: Boolean = false,
    val delayMinutes: Int = 0,
    val delayLevel: Int = 0,
    val scheduledText: String = "",
    val expectedText: String = "",
    val delayLine: String = "",
    val dividerText: String = "",
    val finalStationCode: String? = null,
) {
    val isDivider: Boolean get() = kind == KIND_DIVIDER

    companion object {
        const val KIND_DEPARTURE = "departure"
        const val KIND_DIVIDER = "divider"
        const val KIND_MESSAGE = "message"

        /** A placeholder row carrying only [dividerText] as its message. */
        fun message(text: String): DepartureItem = DepartureItem(kind = KIND_MESSAGE, dividerText = text)
    }
}

/**
 * The last fetch for one widget, persisted so it renders offline.
 * [origin]/[dest] record which direction the [items] belong to; a failed refresh keeps the old
 * items only when the widget is still showing the same direction.
 */
data class Snapshot(
    val state: FetchState = FetchState.OK,
    val fetchedAtMs: Long = 0L,
    val items: List<DepartureItem> = emptyList(),
    val message: String? = null,
    val origin: String = "",
    val dest: String = "",
    val delaysUnavailable: Boolean = false,
) {
    /** Keeps cached trains available while applying the widget's current brand filters. */
    fun visibleFor(brands: Set<Brand>): Snapshot {
        val visible = items.filter { item ->
            val brand = Brand.fromKey(item.brand)
            item.kind != DepartureItem.KIND_DEPARTURE || brand == Brand.OTHER || brand in brands
        }.dropLastWhile { it.isDivider }
        return if (visible == items) this else copy(items = visible)
    }

    /** Retains confirmed endpoints when a service drops out of the live departure board. */
    fun withKnownDestinations(previous: Snapshot?): Snapshot {
        if (previous == null || previous.origin != origin || previous.dest != dest) return this
        val known = previous.items.filter { it.kind == DepartureItem.KIND_DEPARTURE && it.finalStationCode != null }
            .associateBy { it.train to it.scheduledMs }
        if (known.isEmpty()) return this
        return copy(items = items.map { item ->
            if (item.kind != DepartureItem.KIND_DEPARTURE || item.finalStationCode != null) item else {
                val station = known[item.train to item.scheduledMs]?.finalStationCode
                if (station == null) item else item.copy(finalStationCode = station)
            }
        })
    }
}

object SnapshotJson {
    fun toJson(s: Snapshot): String = JSONObject().apply {
        put("state", s.state.name)
        put("fetchedAtMs", s.fetchedAtMs)
        put("origin", s.origin)
        put("dest", s.dest)
        put("delaysUnavailable", s.delaysUnavailable)
        if (s.message != null) put("message", s.message)
        put("items", JSONArray().apply {
            s.items.forEach { i ->
                put(JSONObject().apply {
                    put("kind", i.kind)
                    put("train", i.train)
                    put("brand", i.brand)
                    put("gamme", i.gamme)
                    put("scheduledMs", i.scheduledMs)
                    put("expectedMs", i.expectedMs)
                    put("delayed", i.delayed)
                    put("delayMinutes", i.delayMinutes)
                    put("delayLevel", i.delayLevel)
                    put("scheduledText", i.scheduledText)
                    put("expectedText", i.expectedText)
                    put("delayLine", i.delayLine)
                    put("dividerText", i.dividerText)
                    i.finalStationCode?.let { put("finalStationCode", it) }
                })
            }
        })
    }.toString()

    fun fromJson(text: String): Snapshot? = try {
        val o = JSONObject(text)
        val arr = o.optJSONArray("items") ?: JSONArray()
        val items = ArrayList<DepartureItem>(arr.length())
        for (i in 0 until arr.length()) {
            val j = arr.optJSONObject(i) ?: continue
            items.add(
                DepartureItem(
                    kind = j.optString("kind", DepartureItem.KIND_DEPARTURE),
                    train = j.optString("train"),
                    brand = j.optString("brand"),
                    gamme = j.optString("gamme"),
                    scheduledMs = j.optLong("scheduledMs"),
                    expectedMs = j.optLong("expectedMs"),
                    delayed = j.optBoolean("delayed"),
                    delayMinutes = j.optInt("delayMinutes"),
                    delayLevel = j.optInt("delayLevel"),
                    scheduledText = j.optString("scheduledText"),
                    expectedText = j.optString("expectedText"),
                    delayLine = j.optString("delayLine"),
                    dividerText = j.optString("dividerText"),
                    finalStationCode = j.optString("finalStationCode", "").takeUnless {
                        j.isNull("finalStationCode") || it.isBlank()
                    },
                )
            )
        }
        Snapshot(
            state = runCatching { FetchState.valueOf(o.optString("state", "OK")) }.getOrDefault(FetchState.OK),
            fetchedAtMs = o.optLong("fetchedAtMs"),
            items = items,
            message = if (o.has("message") && !o.isNull("message")) o.optString("message") else null,
            origin = o.optString("origin"),
            dest = o.optString("dest"),
            delaysUnavailable = o.optBoolean("delaysUnavailable", false),
        )
    } catch (e: Exception) {
        null
    }
}
