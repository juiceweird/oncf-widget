package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.OncfApi
import io.github.juiceweird.oncfwidget.widget.RefreshWorker
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RefreshWorkerTest {
    private val fixtureRoute = WidgetConfig.DEFAULT.copy(origin = "250", dest = "237")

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

    private fun interceptedApi(reply: (Request) -> Pair<Int, String>): OncfApi {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("www.oncf-voyages.ma", request.url.host)
            val (code, body) = reply(request)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Test response")
                .body(body.toResponseBody())
                .build()
        }.build()
        return OncfApi(client = client)
    }
}
