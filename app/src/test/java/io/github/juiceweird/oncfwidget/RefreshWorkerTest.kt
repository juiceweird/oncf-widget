package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.BackupFeedDns
import io.github.juiceweird.oncfwidget.data.OncfApi
import io.github.juiceweird.oncfwidget.data.OncfApiException
import io.github.juiceweird.oncfwidget.data.SnapshotJson
import io.github.juiceweird.oncfwidget.data.TimetableCache
import io.github.juiceweird.oncfwidget.widget.RefreshWorker
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

class RefreshWorkerTest {
    private val fixtureRoute = WidgetConfig.DEFAULT.copy(origin = "250", dest = "237")
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `every refresh sees new delays and corrections even after restarting with a saved timetable`() = runBlocking {
        val schedules = AtomicInteger()
        val boards = AtomicInteger()
        val delayed = Fixtures.load("board_250.json")
        val onTime = delayed.replace("19:24:28", "19:00:00")
        val api = interceptedApi { request ->
            if (request.url.encodedPath.endsWith("/schedule")) {
                schedules.incrementAndGet()
                200 to Fixtures.load("schedule_250_237.json")
            } else when (boards.incrementAndGet()) {
                1, 4 -> 200 to onTime
                2 -> 200 to delayed
                else -> 503 to ""
            }
        }
        val now = casablanca(2026, 12, 20, 17, 50)
        val first = RefreshWorker.fetchPlan(api, fixtureRoute, now, TimetableCache(folder.root, false))
        assertFalse(first.items.single { it.train == "130" }.delayed)
        val second = RefreshWorker.fetchPlan(api, fixtureRoute, now + 1000, TimetableCache(folder.root, false), previous = first)
        assertEquals(24, second.items.single { it.train == "130" }.delayMinutes)
        val failed = RefreshWorker.fetchPlan(api, fixtureRoute, now + 2000, TimetableCache(folder.root, false), previous = second)
        assertEquals(FetchState.PARTIAL, failed.state)
        assertTrue(SnapshotJson.fromJson(SnapshotJson.toJson(failed))!!.delaysUnavailable)
        assertEquals(24, failed.items.single { it.train == "130" }.delayMinutes)
        val fourth = RefreshWorker.fetchPlan(api, fixtureRoute, now + 3000, TimetableCache(folder.root, false), previous = failed)
        assertEquals(FetchState.OK, fourth.state)
        assertFalse(fourth.delaysUnavailable)
        assertFalse(fourth.items.single { it.train == "130" }.delayed)
        assertEquals(4, boards.get())
        assertEquals(1, schedules.get())
    }

    @Test
    fun `a missing board field is not a successful on-time report`() = runBlocking {
        val api = interceptedApi { request ->
            if (request.url.encodedPath.endsWith("/schedule")) 200 to Fixtures.load("schedule_250_237.json")
            else 200 to """{"head":{"errorCode":0},"body":{}}"""
        }
        val snapshot = RefreshWorker.fetchPlan(api, fixtureRoute, casablanca(2026, 12, 20, 17, 50))
        assertTrue(snapshot.delaysUnavailable)
        assertEquals(FetchState.PARTIAL, snapshot.state)
    }

    @Test
    fun `a departure recheck sees a delay reported after the train was scheduled to leave`() = runBlocking {
        val schedules = AtomicInteger()
        val boards = AtomicInteger()
        val api = interceptedApi { request ->
            if (request.url.encodedPath.endsWith("/schedule")) {
                schedules.incrementAndGet()
                val body = Buffer().also { checkNotNull(request.body).writeTo(it) }.readUtf8()
                val date = if ("2026-12-21" in body) "2026-12-21" else "2026-12-20"
                200 to Fixtures.load("schedule_250_237.json").replace("2026-12-20", date)
            } else {
                val board = Fixtures.load("board_250.json")
                200 to if (boards.incrementAndGet() == 1) board else board.replace(
                    """"realDepartureTime":"18:22:00"""", """"realDepartureTime":"18:42:00""""
                )
            }
        }
        val cache = TimetableCache(folder.root, false)
        val before = RefreshWorker.fetchPlan(api, fixtureRoute, casablanca(2026, 12, 20, 18, 21), cache)
        val after = RefreshWorker.fetchPlan(api, fixtureRoute, casablanca(2026, 12, 20, 18, 27), cache, previous = before)
        assertEquals(20, after.items.single { it.train == "52" }.delayMinutes)
        assertEquals(2, boards.get())
        assertEquals(2, schedules.get()) // today's timetable plus tomorrow's top-up
    }

    @Test
    fun `the official timetable survives a live board failure`() = runBlocking {
        val api = interceptedApi { request ->
            if (request.url.encodedPath == "/mobile/DepartingTrains") 503 to ""
            else 200 to Fixtures.load("schedule_250_237.json")
        }

        val snapshot = RefreshWorker.fetchPlan(api, fixtureRoute, casablanca(2026, 12, 20, 16, 0))

        assertEquals(FetchState.PARTIAL, snapshot.state)
        assertTrue(snapshot.items.isNotEmpty())
        assertFalse(snapshot.items.any { it.delayed })
    }

    @Test
    fun `today's trains survive tomorrow's timetable failure`() = runBlocking {
        val api = interceptedApi { request ->
            if (request.url.encodedPath == "/mobile/DepartingTrains") {
                200 to Fixtures.load("board_250.json")
            } else {
                val buffer = Buffer()
                checkNotNull(request.body).writeTo(buffer)
                if ("2026-12-21" in buffer.readUtf8()) 503 to ""
                else 200 to Fixtures.load("schedule_250_237.json")
            }
        }

        val snapshot = RefreshWorker.fetchPlan(api, fixtureRoute, casablanca(2026, 12, 20, 22, 30))

        assertEquals(FetchState.PARTIAL, snapshot.state)
        assertEquals(listOf("138"), snapshot.items.map { it.train })
    }

    @Test
    fun `the client only tries a backup when one was configured`() = runBlocking {
        val requested = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requested.add(request.url.host)
            val body = if (request.url.host == "www.oncf-voyages.ma") "<html>Unavailable</html>"
            else Fixtures.load("board_250.json")
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("Test response")
                .body(body.toResponseBody())
                .build()
        }.build()

        val officialOnly = runCatching { OncfApi(client = client).departingTrains("250") }
        assertTrue(officialOnly.exceptionOrNull() is IOException)
        assertEquals(listOf("www.oncf-voyages.ma"), requested)

        requested.clear()
        val withBackup = OncfApi(listOf(OncfApi.ORIGIN, "https://backup.example"), client)
        assertEquals(Fixtures.load("board_250.json"), withBackup.departingTrains("250"))
        assertEquals(listOf("www.oncf-voyages.ma", "backup.example"), requested)
    }

    @Test
    fun `an ONCF error response can use the configured backup`() = runBlocking {
        val requested = mutableListOf<String>()
        val board = Fixtures.load("board_250.json")
        val client = interceptedClient { request ->
            requested.add(request.url.host)
            if (request.url.host == "www.oncf-voyages.ma") 200 to """{"head":{"errorCode":"990"}}"""
            else 200 to board
        }

        val officialOnly = runCatching { OncfApi(client = client).departingTrains("250") }
        assertTrue(officialOnly.exceptionOrNull() is OncfApiException)
        assertEquals(listOf("www.oncf-voyages.ma"), requested)

        requested.clear()
        val withBackup = OncfApi(listOf(OncfApi.ORIGIN, "https://backup.example"), client)
        assertEquals(board, withBackup.departingTrains("250"))
        assertEquals(listOf("www.oncf-voyages.ma", "backup.example"), requested)
    }

    @Test
    fun `only the backup host uses the secondary resolver after a system lookup failure`() {
        val address = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 35))
        val system = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException(hostname)
        }
        val lookups = mutableListOf<String>()
        val encrypted = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                lookups.add(hostname)
                return listOf(address)
            }
        }
        val resolver = BackupFeedDns(system, encrypted, "backup.example")

        assertTrue(runCatching { resolver.lookup("www.oncf-voyages.ma") }.exceptionOrNull() is UnknownHostException)
        assertEquals(listOf(address), resolver.lookup("backup.example"))
        assertEquals(listOf(address), resolver.lookup("backup.example"))
        assertEquals(listOf("backup.example"), lookups)
    }

    @Test
    fun `a failed backup lookup can recover immediately and a successful answer expires`() {
        var now = 0L
        var calls = 0
        val system = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException(hostname)
        }
        val encrypted = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (++calls == 1) throw UnknownHostException(hostname)
                return listOf(InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, calls.toByte())))
            }
        }
        val dns = BackupFeedDns(system, encrypted, "backup.example") { now }
        assertTrue(runCatching { dns.lookup("backup.example") }.exceptionOrNull() is UnknownHostException)
        assertEquals("192.0.2.2", dns.lookup("backup.example").single().hostAddress)
        assertEquals("192.0.2.2", dns.lookup("backup.example").single().hostAddress)
        now = 30_000_000_000L
        assertEquals("192.0.2.3", dns.lookup("backup.example").single().hostAddress)
    }

    @Test
    fun `backup DNS failure preserves the official feed error`() = runBlocking {
        val client = interceptedClient { request ->
            if (request.url.host == "www.oncf-voyages.ma") 403 to ""
            else throw UnknownHostException("backup.example")
        }
        val api = OncfApi(listOf(OncfApi.ORIGIN, "https://backup.example"), client)
        val error = runCatching { api.departingTrains("250") }.exceptionOrNull()!!

        assertEquals("HTTP 403", error.message)
        assertTrue(error.suppressed.any { it is UnknownHostException })
    }

    private fun interceptedApi(reply: (Request) -> Pair<Int, String>): OncfApi =
        OncfApi(client = interceptedClient { request ->
            assertEquals("www.oncf-voyages.ma", request.url.host)
            reply(request)
        })

    private fun interceptedClient(reply: (Request) -> Pair<Int, String>): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val (code, body) = reply(request)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Test response")
                .body(body.toResponseBody())
                .build()
        }.build()
}
