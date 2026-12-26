package io.github.juiceweird.oncfwidget.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Fetches timetables and the live departure board from ONCF. The caller can explicitly
 * include a backup host after the primary one.
 *
 * Calls are asynchronous and cancellable: if a newer refresh replaces this one (another tap,
 * swap, new settings), the in-flight HTTP request is aborted instead of lingering until timeout.
 * All requests share one [OkHttpClient], so the connection pool and dispatcher threads are reused.
 */
class OncfApi(
    private val hosts: List<String> = listOf(ORIGIN),
    private val client: OkHttpClient = sharedClient,
) {
    suspend fun schedule(origin: String, dest: String, date: LocalDate): String =
        post("/mobile/schedule", scheduleBody(origin, dest, date).toString())

    suspend fun departingTrains(station: String): String =
        post("/mobile/DepartingTrains", JSONObject().put("codeGare", station).toString())

    private suspend fun post(path: String, body: String): String {
        var failure: IOException? = null
        for (host in hosts) {
            val request = Request.Builder()
                .url(host.trimEnd('/') + path)
                .header("Accept", "application/json")
                .header("Origin", ORIGIN)
                .header("Referer", "$ORIGIN/recherche-horaires")
                .post(body.toRequestBody(JSON))
                .build()
            try {
                val response = client.awaitResponse(request)
                // A host can return a webpage with HTTP 200 instead of the expected JSON.
                if (JSONObject(response).optJSONObject("head") == null) {
                    throw IOException("Unexpected train data response")
                }
                return response
            } catch (e: IOException) {
                failure = e
            } catch (e: JSONException) {
                failure = IOException("Train data response was not JSON", e)
            }
        }
        throw failure ?: IOException("No train data host was configured")
    }

    private suspend fun OkHttpClient.awaitResponse(request: Request): String = suspendCancellableCoroutine { cont ->
        val call = newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use { r ->
                        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                        r.body?.string() ?: throw IOException("ONCF sent an empty response")
                    }
                    if (cont.isActive) cont.resume(text)
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
        })
    }

    companion object {
        const val ORIGIN = "https://www.oncf-voyages.ma"
        const val COMMUNITY_BACKUP = "https://shortora.duckdns.org/oncf"

        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** Shared by every call in the process: keeps connections alive and avoids extra threads. */
        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        /**
         * ONCF's booking payload. Every field matters: omitting one makes the API answer with a
         * generic "Problème technique" (errorCode 990) instead of a useful validation message.
         * 00:01:50 UTC is the earliest departure the search returns for that calendar day.
         */
        fun scheduleBody(origin: String, dest: String, date: LocalDate): JSONObject = JSONObject().apply {
            put("codeGareDepart", origin)
            put("codeGareArrivee", dest)
            put("codeNiveauConfort", 2) // 2nd class: the timetable is identical in both classes
            put("dateDepartAller", "${date}T00:01:50+00:00")
            put("dateDepartAllerMax", JSONObject.NULL)
            put("dateDepartRetour", JSONObject.NULL)
            put("dateDepartRetourMax", JSONObject.NULL)
            put("isTrainDirect", JSONObject.NULL)
            put("isPreviousTrainAller", JSONObject.NULL)
            put("isTarifReduit", true)
            put("adulte", 1)
            put("kids", 0)
            put("listVoyageur", JSONArray().put(JSONObject().apply {
                put("numeroClient", JSONObject.NULL)
                put("codeTarif", JSONObject.NULL)
                put("codeProfilDemographique", "3")
                put("dateNaissance", JSONObject.NULL)
            }))
            put("booking", false)
            put("isEntreprise", false)
            put("token", "")
            put("numeroContract", "")
            put("codeTiers", "")
            put("iTravel", false)
            put("isActive", false)
        }
    }
}
