package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.MOROCCO
import java.time.LocalDateTime

/** Captured live ONCF responses, stored in src/test/resources/fixtures. */
object Fixtures {
    fun load(name: String): String =
        checkNotNull(Fixtures::class.java.classLoader?.getResourceAsStream("fixtures/$name")) { "missing fixture $name" }
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
}

/** Epoch millis for a wall-clock time in Morocco (the zone ONCF's timetables use). */
fun casablanca(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long =
    LocalDateTime.of(year, month, day, hour, minute, second).atZone(MOROCCO).toInstant().toEpochMilli()
