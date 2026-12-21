package com.nuvio.app.features.addons

import android.content.Context
import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.core.diagnostics.SentryNetworkBreadcrumbInterceptor
import com.nuvio.app.core.network.API_RESPONSE_MAX_BYTES
import com.nuvio.app.core.network.IPv4FirstDns
import com.nuvio.app.core.network.NetworkErrorInterceptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.IOException
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.net.Proxy
import java.io.File
import kotlin.text.Charsets
import java.util.concurrent.TimeUnit

internal object AddonHttpClientProvider {
    private const val cacheSizeBytes = 50L * 1024L * 1024L
    private var client = buildAddonHttpClient()

    fun initialize(context: Context) {
        if (client.cache != null) return
        client = buildAddonHttpClient(
            cache = Cache(
                directory = File(context.cacheDir, "addon_http"),
                maxSize = cacheSizeBytes,
            ),
        )
    }

    fun get(): OkHttpClient = client
}

private fun buildAddonHttpClient(cache: Cache? = null): OkHttpClient =
    OkHttpClient.Builder()
        .dns(IPv4FirstDns())
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val request = chain.request()
            if (request.header("User-Agent") == null) {
                chain.proceed(
                    request.newBuilder()
                        .header(
                            "User-Agent",
                            "Nuvio/${AppVersionConfig.VERSION_NAME.ifBlank { "dev" }}",
                        )
                        .build(),
                )
            } else {
                chain.proceed(request)
            }
        }
        .addInterceptor(NetworkErrorInterceptor())
        .addInterceptor(SentryNetworkBreadcrumbInterceptor())
        .proxy(Proxy.NO_PROXY)
        .apply {
            if (cache != null) {
                cache(cache)
            }
        }
        .build()

internal actual suspend fun executeTextRequest(
    url: String,
    headers: Map<String, String>,
    body: String?,
): String = withContext(Dispatchers.IO) {
    val request = buildAddonRequest(
        method = if (body == null) "GET" else "POST",
        url = url,
        headers = addonJsonHeaders(body) + headers,
        body = body.orEmpty(),
    )
    AddonHttpClientProvider.get().newCall(request).execute().use { response ->
        checkedAddonText(response.code, readResponseBodyLimited(response.body, API_RESPONSE_MAX_BYTES))
    }
}

actual suspend fun httpRequestRaw(
    method: String,
    url: String,
    headers: Map<String, String>,
    body: String,
    followRedirects: Boolean,
    maxResponseBodyBytes: Int,
    bodyBytes: ByteArray?,
): RawHttpResponse =
    withContext(Dispatchers.IO) {
        val request = buildAddonRequest(method, url, headers, body, bodyBytes)

        val client = if (followRedirects) {
            AddonHttpClientProvider.get()
        } else {
            AddonHttpClientProvider.get().newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        val call = client.newCall(request)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }
        try {
            call.execute().use { response ->
                val contentType = response.body?.contentType()
                val readResult = response.body?.byteStream()?.use { stream ->
                    readAtMostBytes(stream, maxResponseBodyBytes.coerceAtLeast(0))
                } ?: LimitedReadResult(ByteArray(0), truncated = false)
                val charset = contentType?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                val decoded = runCatching { String(readResult.bytes, charset) }
                    .getOrElse { String(readResult.bytes, Charsets.UTF_8) }
                RawHttpResponse(
                    status = response.code,
                    statusText = response.message,
                    url = response.request.url.toString(),
                    body = if (readResult.truncated) "$decoded\n...[truncated]" else decoded,
                    bodyBytes = readResult.bytes,
                    headers = response.headers.toMultimap().mapValues { (_, values) ->
                        values.joinToString(",")
                    }.mapKeys { (name, _) ->
                        name.lowercase()
                    },
                )
            }
        } catch (error: IOException) {
            if (call.isCanceled()) throw CancellationException("Cancelled HTTP request", error)
            throw error
        } finally {
            cancelHandle?.dispose()
        }
    }
