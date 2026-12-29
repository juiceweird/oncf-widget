package io.github.juiceweird.oncfwidget.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDate

/** Only route timetables go on disk. No live board, delay or prediction is served from here. */
internal class TimetableCache(private val directory: File, private val backupEnabled: Boolean) {
    data class Result(val legs: List<Leg>, val stale: Boolean = false)

    suspend fun get(
        origin: String,
        dest: String,
        day: LocalDate,
        now: Long,
        fetch: suspend () -> List<Leg>,
    ): Result {
        if (!origin.matches(CODE) || !dest.matches(CODE)) return Result(fetch())
        val file = File(directory, "${day}_${origin}_${dest}_${backupEnabled}.json")
        // A second widget can use the first one's result, even with different brand filters.
        return locks[Math.floorMod(file.hashCode(), locks.size)].withLock {
            val saved = read(file, day)
            if (saved != null && now - saved.first in 0 until FRESH_MS) {
                return@withLock Result(saved.second)
            }
            val legs = try {
                fetch()
            } catch (e: Exception) {
                if (saved == null || now < saved.first || (e !is IOException && e !is OncfApiException)) throw e
                // Still check the live board against the correct day's timetable.
                return@withLock Result(saved.second, stale = true)
            }
            if (legs.isNotEmpty() && legs.all { it.serviceDay == day }) write(file, now, legs)
            Result(legs)
        }
    }

    private val Leg.serviceDay get() = Instant.ofEpochMilli(departMs).atZone(MOROCCO).toLocalDate()

    private fun read(file: File, day: LocalDate): Pair<Long, List<Leg>>? = try {
        val root = JSONObject(file.readText())
        val rows = root.getJSONArray("legs")
        val legs = List(rows.length()) { i ->
            val row = rows.getJSONArray(i)
            Leg(row.getString(0), row.getString(1), row.getLong(2), row.getLong(3))
        }
        require(legs.isNotEmpty() && legs.all { it.serviceDay == day && it.arriveMs > it.departMs })
        root.getLong("time") to legs
    } catch (_: Exception) {
        null // Missing, evicted or corrupt cache.
    }

    private fun write(file: File, now: Long, legs: List<Leg>) {
        try {
            directory.mkdirs()
            val rows = JSONArray()
            for (leg in legs) rows.put(JSONArray().put(leg.train).put(leg.gamme).put(leg.departMs).put(leg.arriveMs))
            val temp = File.createTempFile("schedule", ".tmp", directory)
            try {
                temp.writeText(JSONObject().put("time", now).put("legs", rows).toString())
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temp.delete()
            }
            directory.listFiles()?.filter { it.lastModified() < now - KEEP_MS }?.forEach { it.delete() }
        } catch (_: IOException) {
            // A full cache must never prevent a successful network refresh.
        }
    }

    companion object {
        private val CODE = Regex("[a-zA-Z0-9-]+")
        private const val FRESH_MS = 6 * 60 * 60_000L
        private const val KEEP_MS = 2 * 24 * 60 * 60_000L
        private val locks = Array(32) { Mutex() }
    }
}
