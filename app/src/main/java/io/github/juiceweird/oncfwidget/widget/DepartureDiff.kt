package io.github.juiceweird.oncfwidget.widget

import io.github.juiceweird.oncfwidget.data.DepartureItem

// A delayed train keeps its identity when it moves past another one. Tomorrow's run
// of the same train has a different scheduled instant.
internal val DepartureItem.rowId: Long
    get() = when (kind) {
        DepartureItem.KIND_MESSAGE -> -1L
        DepartureItem.KIND_DIVIDER -> -2L
        else -> (scheduledMs / 1000 shl 32) or (train.hashCode().toLong() and 0xffffffffL)
    }

internal fun DepartureItem.clockChangedSince(old: DepartureItem?): Boolean =
    kind == DepartureItem.KIND_DEPARTURE &&
        (old == null || expectedMs != old.expectedMs || expectedText != old.expectedText || delayed != old.delayed)

internal fun rowsChanged(
    before: List<DepartureItem>,
    after: List<DepartureItem>,
    showTrainDestination: Boolean = false,
): Boolean =
    before.size != after.size || after.indices.any { index ->
        val old = before[index]
        val item = after[index]
        // Only compare rendered fields. The feed's delay level and raw gamme are invisible.
        item.rowId != old.rowId || item.brand != old.brand || item.dividerText != old.dividerText ||
            (showTrainDestination && item.finalStationCode != old.finalStationCode) ||
            item.clockChangedSince(old) || (item.delayed &&
            (item.delayLine != old.delayLine || item.delayMinutes != old.delayMinutes || item.scheduledText != old.scheduledText))
    }
