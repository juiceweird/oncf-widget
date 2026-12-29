package io.github.juiceweird.oncfwidget.data

import android.net.Network
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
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
    internal val backupEnabled get() = COMMUNITY_BACKUP in hosts

    suspend fun schedule(origin: String, dest: String, date: LocalDate): String =
        post("/mobile/schedule", scheduleBody(origin, dest, date).toString(), "departurePath")

    suspend fun departingTrains(station: String): String =
        post("/mobile/DepartingTrains", JSONObject().put("codeGare", station).toString(), "trains")

    private suspend fun post(path: String, body: String, entries: String): String {
        var failure: Exception? = null
        for (host in hosts) {
            val request = Request.Builder()
                .url(host.trimEnd('/') + path)
                .header("Accept", "application/json")
                .header("Origin", ORIGIN)
                .header("Referer", "$ORIGIN/recherche-horaires")
                .post(body.toRequestBody(JSON))
                .build()
            val error = try {
                val response = client.awaitResponse(request)
                // A host can return a webpage with HTTP 200 instead of the expected JSON.
                val envelope = JSONObject(response)
                if (envelope.optJSONObject("head") == null) {
                    throw IOException("Unexpected train data response")
                }
                ScheduleParser.checkEnvelope(envelope)
                if (envelope.optJSONObject("body")?.optJSONArray(entries) == null) {
                    throw IOException("Missing $entries in train data")
                }
                return response
            } catch (e: IOException) {
                e
            } catch (e: JSONException) {
                IOException("Train data response was not JSON", e)
            } catch (e: OncfApiException) {
                e
            }
            val firstFailure = failure
            if (firstFailure == null) failure = error
            else firstFailure.addSuppressed(error)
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
                        val body = r.body ?: throw IOException("ONCF sent an empty response")
                        val source = body.source()
                        // Stop at the first chunk of a captive portal or a rejected HTML page.
                        if (source.request(1) && source.buffer[0].toInt() == '<'.code) {
                            throw IOException("Train data response was HTML")
                        }
                        if (source.request(MAX_RESPONSE_BYTES + 1)) throw IOException("Train data too large")
                        body.string()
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

        private const val MAX_RESPONSE_BYTES = 512 * 1024L
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** Shared by every call in the process: keeps connections alive and avoids extra threads. */
        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .retryOnConnectionFailure(true)
                .build()
        }

        private data class Connection(
            val network: Network,
            val useBackupDns: Boolean,
            val client: OkHttpClient,
        )
        private var lastConnection: Connection? = null

        /** Reuse open HTTPS connections only while the scheduler's network and DNS policy match. */
        @Synchronized
        internal fun onNetwork(hosts: List<String>, network: Network?, allowBackupDns: Boolean): OncfApi {
            if (network == null) return OncfApi(hosts)
            val useBackupDns = allowBackupDns && COMMUNITY_BACKUP in hosts
            val previous = lastConnection
            if (previous != null && previous.network == network && previous.useBackupDns == useBackupDns) {
                return OncfApi(hosts, previous.client)
            }
            val client = networkClient(network, useBackupDns)
            lastConnection = Connection(network, useBackupDns, client)
            return OncfApi(hosts, client)
        }

        private fun networkClient(network: Network, useBackupDns: Boolean): OkHttpClient {
            val networkDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = network.getAllByName(hostname).toList()
            }
            val transport = sharedClient.newBuilder()
                .socketFactory(network.socketFactory)
                .dns(networkDns)
                .build()
            if (!useBackupDns) return transport

            val encryptedDns = DnsOverHttps.Builder()
                .client(transport.newBuilder().callTimeout(5, TimeUnit.SECONDS).build())
                .url("https://dns.google/dns-query".toHttpUrl())
                .bootstrapDnsHosts(InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8)), InetAddress.getByName("2001:4860:4860::8888"))
                .build()
            val backupHost = COMMUNITY_BACKUP.toHttpUrl().host
            return transport.newBuilder().dns(BackupFeedDns(networkDns, encryptedDns, backupHost)).build()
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

/** Share successful fallback lookups briefly, without pinning a failed lookup to the network. */
internal class BackupFeedDns(
    private val system: Dns,
    private val encrypted: Dns,
    private val backupHost: String,
    private val nanoTime: () -> Long = System::nanoTime,
) : Dns {
    private var answer: List<InetAddress>? = null
    private var resolvedAt = 0L

    @Synchronized
    private fun backupAnswer(): List<InetAddress> {
        answer?.let { if (nanoTime() - resolvedAt < TimeUnit.SECONDS.toNanos(30)) return it }
        return encrypted.lookup(backupHost).also {
            resolvedAt = nanoTime()
            answer = it
        }
    }

    override fun lookup(hostname: String): List<InetAddress> = try {
        system.lookup(hostname)
    } catch (original: UnknownHostException) {
        if (hostname != backupHost) throw original
        try {
            backupAnswer()
        } catch (fallbackError: Exception) {
            original.addSuppressed(fallbackError)
            throw original
        }
    }
}
