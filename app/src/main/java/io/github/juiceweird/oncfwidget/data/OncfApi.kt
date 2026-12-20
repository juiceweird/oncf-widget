package io.github.juiceweird.oncfwidget.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Talks to the same public endpoints the ONCF website and app use. No login, no token, no proxy:
 * the official booking host is tried first, and a community mirror of the very same paths is used
 * only if the official host cannot be reached (e.g. an incomplete TLS chain on some networks).
 */
class OncfApi(
    private val bases: List<String> = DEFAULT_BASES,
    private val client: OkHttpClient = defaultClient(),
) {
    fun schedule(origin: String, dest: String, date: LocalDate): String =
        post("/mobile/schedule", scheduleBody(origin, dest, date).toString())

    fun departingTrains(station: String): String =
        post("/mobile/DepartingTrains", JSONObject().put("codeGare", station).toString())

    private fun post(path: String, body: String): String {
        var last: Exception? = null
        for (base in bases) {
            try {
                val request = Request.Builder()
                    .url(base.trimEnd('/') + path)
                    .header("Accept", "application/json")
                    .header("Origin", ORIGIN)
                    .header("Referer", "$ORIGIN/recherche-horaires")
                    .post(body.toRequestBody(JSON))
                    .build()
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    JSONObject(text) // must be a JSON envelope before we accept this base
                    return text
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw IOException("ONCF unreachable (${last?.message ?: "no endpoint answered"})", last)
    }

    companion object {
        const val ORIGIN = "https://www.oncf-voyages.ma"
        val DEFAULT_BASES = listOf(ORIGIN, "https://shortora.duckdns.org/oncf")

        private val JSON = "application/json; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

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
