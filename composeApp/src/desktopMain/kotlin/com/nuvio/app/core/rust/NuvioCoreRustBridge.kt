package com.nuvio.app.core.rust

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.LongByReference
import java.io.Closeable
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

internal interface NuvioHttpJnaCallback : Callback {
    fun invoke(requestJson: String, context: Pointer?): Pointer?
}

internal interface NuvioFreeJnaCallback : Callback {
    fun invoke(ptr: Pointer?, context: Pointer?)
}

// Rust extern "C" bool occupies one byte. JNA Boolean uses a four-byte Windows BOOL.
internal interface NuvioCoreNativeLib : Library {
    fun nuvio_free_string(ptr: Pointer?)
    fun nuvio_core_version(): Pointer?
    fun nuvio_format_device_link_code(value: String): Pointer?
    fun nuvio_format_device_name(manufacturer: String, model: String, fallback: String): Pointer?
    fun nuvio_is_episodic_type(value: String?, includeAnime: Byte): Byte
    fun nuvio_normalize_custom_theme_colors(encoded: String?): Pointer?
    fun nuvio_resolve_custom_poster_url(
        pattern: String,
        metaId: String,
        explicitImdbId: String?,
        mediaType: String,
        shape: String,
    ): Pointer?
    fun nuvio_resolve_discovery_url(input: String): Pointer?
    fun nuvio_route_deep_link_json(
        url: String,
        protocol: String,
        authority: String,
        segmentsJson: String,
        paramsJson: String,
    ): Pointer?

    // Runtime
    fun nuvio_runtime_new(): Pointer?
    fun nuvio_runtime_free(ptr: Pointer?)

    // Deep-link router
    fun nuvio_url_router_new(): Pointer?
    fun nuvio_url_router_free(ptr: Pointer?)
    fun nuvio_url_router_handle_url(ptr: Pointer?, url: String?)
    fun nuvio_url_router_pending_json(ptr: Pointer?): Pointer?
    fun nuvio_url_router_mark_consumed(ptr: Pointer?, deepLinkJson: String?)

    // Network / retry / session / discovery / API
    fun nuvio_classify_session_issue_json(status: Int, description: String?): Pointer?
    fun nuvio_is_retryable_backend_response(statusCode: Short): Byte
    fun nuvio_should_apply_backend_cooldown(statusCode: Short, retryAfter: String?): Byte
    fun nuvio_is_safe_backend_retry_request(method: String?, encodedPath: String?): Byte
    fun nuvio_retry_delay_with_jitter_ms(
        retryCount: Int,
        retryAfter: String?,
        nowEpochMs: Long,
        jitterMs: Long,
    ): Long
    fun nuvio_is_public_server_host(url: String?): Byte
    fun nuvio_parse_discovery_document_json(discoveryUrl: String, document: String): Pointer?
    fun nuvio_discover_server_blocking_json(
        runtime: Pointer?,
        input: String,
        officialSupabaseUrl: String?,
        appVersion: String?,
        httpCallback: NuvioHttpJnaCallback,
        freeCallback: NuvioFreeJnaCallback,
        context: Pointer?,
    ): Pointer?
    fun nuvio_api_request_blocking_json(
        runtime: Pointer?,
        serverJson: String,
        method: String,
        path: String,
        bodyJson: String?,
        bearerToken: String?,
        appVersion: String?,
        httpCallback: NuvioHttpJnaCallback,
        freeCallback: NuvioFreeJnaCallback,
        context: Pointer?,
    ): Pointer?
    fun nuvio_backend_cooldown_new(): Pointer?
    fun nuvio_backend_cooldown_free(ptr: Pointer?)
    fun nuvio_backend_cooldown_record(ptr: Pointer?, retryAfter: String?)
    fun nuvio_backend_cooldown_clear(ptr: Pointer?)
    fun nuvio_backend_cooldown_await_blocking(runtime: Pointer?, ptr: Pointer?)

    // Sync / storage helpers
    fun nuvio_profile_scoped_key(baseKey: String?, profileId: Int): Pointer?
    fun nuvio_is_valid_sync_client_id(clientId: String?): Byte
    fun nuvio_without_profile_credentials_json(feature: String, payloadJson: String): Pointer?
    fun nuvio_preserve_local_profile_credentials_json(
        feature: String,
        remoteJson: String,
        localJson: String,
    ): Pointer?

    // Time helpers
    fun nuvio_parse_iso_calendar_date(raw: String?): Pointer?
    fun nuvio_parse_zoned_iso_datetime_epoch_ms(raw: String?, outEpochMs: LongByReference): Byte
    fun nuvio_iso_epoch_day(date: String?, outEpochDay: LongByReference): Byte
    fun nuvio_iso_date_from_epoch_day(epochDay: Long): Pointer?
    fun nuvio_iso_utc_timestamp(epochMs: Long): Pointer?
    fun nuvio_extract_release_year(raw: String?): Int
}

internal class RustRuntime internal constructor(
    internal val lib: NuvioCoreNativeLib,
    internal val handle: Pointer,
) : Closeable {
    private val allocations = ConcurrentHashMap<Long, Memory>()

    override fun close() {
        lib.nuvio_runtime_free(handle)
        allocations.clear()
    }

    fun discoverServer(
        input: String,
        officialSupabaseUrl: String = "",
        appVersion: String = "0.1.0",
        httpHandler: (String) -> String?,
    ): String? {
        val (cb, free) = createCallbacks(httpHandler)
        val ptr = lib.nuvio_discover_server_blocking_json(
            handle,
            input,
            officialSupabaseUrl,
            appVersion,
            cb,
            free,
            null,
        )
        return NuvioCoreRustBridge.readAndFree(lib, ptr)
    }

    fun apiRequest(
        serverJson: String,
        method: String,
        path: String,
        bodyJson: String? = null,
        bearerToken: String? = null,
        appVersion: String = "0.1.0",
        httpHandler: (String) -> String?,
    ): String? {
        val (cb, free) = createCallbacks(httpHandler)
        val ptr = lib.nuvio_api_request_blocking_json(
            handle,
            serverJson,
            method,
            path,
            bodyJson,
            bearerToken,
            appVersion,
            cb,
            free,
            null,
        )
        return NuvioCoreRustBridge.readAndFree(lib, ptr)
    }

    private fun createCallbacks(
        httpHandler: (String) -> String?,
    ): Pair<NuvioHttpJnaCallback, NuvioFreeJnaCallback> {
        val cb = object : NuvioHttpJnaCallback {
            override fun invoke(requestJson: String, context: Pointer?): Pointer? {
                val response = httpHandler(requestJson) ?: return null
                val bytes = response.toByteArray(StandardCharsets.UTF_8)
                val mem = Memory((bytes.size + 1).toLong())
                mem.write(0, bytes, 0, bytes.size)
                mem.setByte(bytes.size.toLong(), 0)
                allocations[Pointer.nativeValue(mem)] = mem
                return mem
            }
        }
        val free = object : NuvioFreeJnaCallback {
            override fun invoke(ptr: Pointer?, context: Pointer?) {
                if (ptr != null) {
                    allocations.remove(Pointer.nativeValue(ptr))
                }
            }
        }
        return cb to free
    }
}

internal class RustUrlRouter internal constructor(
    private val lib: NuvioCoreNativeLib,
    private val handle: Pointer,
) : Closeable {
    fun handleUrl(url: String) = lib.nuvio_url_router_handle_url(handle, url)
    fun pendingJson(): String? = NuvioCoreRustBridge.readAndFree(lib, lib.nuvio_url_router_pending_json(handle))
    fun markConsumed(deepLinkJson: String) = lib.nuvio_url_router_mark_consumed(handle, deepLinkJson)
    override fun close() = lib.nuvio_url_router_free(handle)
}

internal class RustBackendCooldown internal constructor(
    private val lib: NuvioCoreNativeLib,
    private val handle: Pointer,
) : Closeable {
    fun record(retryAfter: String?) = lib.nuvio_backend_cooldown_record(handle, retryAfter)
    fun clear() = lib.nuvio_backend_cooldown_clear(handle)
    fun awaitPermission(runtime: RustRuntime) = lib.nuvio_backend_cooldown_await_blocking(runtime.handle, handle)
    override fun close() = lib.nuvio_backend_cooldown_free(handle)
}

internal object NuvioCoreRustBridge {
    private const val BUNDLED_DLL_RESOURCE = "/native/windows/nuvio_core_ffi.dll"

    private val library: NuvioCoreNativeLib? by lazy {
        runCatching { loadLibrary() }.getOrNull()
    }

    val isAvailable: Boolean
        get() = library != null

    fun createRuntime(): RustRuntime? =
        library?.let { lib -> lib.nuvio_runtime_new()?.let { RustRuntime(lib, it) } }

    fun createUrlRouter(): RustUrlRouter? =
        library?.let { lib -> lib.nuvio_url_router_new()?.let { RustUrlRouter(lib, it) } }

    fun createBackendCooldown(): RustBackendCooldown? =
        library?.let { lib -> lib.nuvio_backend_cooldown_new()?.let { RustBackendCooldown(lib, it) } }

    fun version(): String? = library?.let { lib -> readAndFree(lib, lib.nuvio_core_version()) }

    fun formatDeviceLinkCode(value: String): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_format_device_link_code(value)) }

    fun formatDeviceName(manufacturer: String, model: String, fallback: String): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_format_device_name(manufacturer, model, fallback)) }

    fun isEpisodicType(value: String?, includeAnime: Boolean = true): Boolean? =
        library?.nuvio_is_episodic_type(value, if (includeAnime) 1 else 0)?.let { it.toInt() != 0 }

    fun normalizeCustomThemeColors(encoded: String?): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_normalize_custom_theme_colors(encoded)) }

    fun resolveCustomPosterUrl(
        pattern: String,
        metaId: String,
        explicitImdbId: String? = null,
        mediaType: String,
        shape: String = "poster",
    ): String? =
        library?.let { lib ->
            readAndFree(lib, lib.nuvio_resolve_custom_poster_url(pattern, metaId, explicitImdbId, mediaType, shape))
        }

    fun resolveDiscoveryUrl(input: String): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_resolve_discovery_url(input)) }

    fun routeDeepLinkJson(
        url: String,
        protocol: String,
        authority: String,
        segmentsJson: String = "[]",
        paramsJson: String = "{}",
    ): String? =
        library?.let { lib ->
            readAndFree(lib, lib.nuvio_route_deep_link_json(url, protocol, authority, segmentsJson, paramsJson))
        }

    fun classifySessionIssueJson(status: Int?, description: String): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_classify_session_issue_json(status ?: 0, description)) }

    fun isRetryableBackendResponse(statusCode: Int): Boolean? =
        library?.nuvio_is_retryable_backend_response(statusCode.toShort())?.let { it.toInt() != 0 }

    fun shouldApplyBackendCooldown(statusCode: Int, retryAfter: String?): Boolean? =
        library?.nuvio_should_apply_backend_cooldown(statusCode.toShort(), retryAfter)?.let { it.toInt() != 0 }

    fun isSafeBackendRetryRequest(method: String, encodedPath: String): Boolean? =
        library?.nuvio_is_safe_backend_retry_request(method, encodedPath)?.let { it.toInt() != 0 }

    fun retryDelayWithJitterMs(
        retryCount: Int,
        retryAfter: String?,
        nowEpochMs: Long,
        jitterMs: Long,
    ): Long? =
        library?.nuvio_retry_delay_with_jitter_ms(retryCount, retryAfter, nowEpochMs, jitterMs)

    fun isPublicServerHost(url: String): Boolean? =
        library?.nuvio_is_public_server_host(url)?.let { it.toInt() != 0 }

    fun parseDiscoveryDocumentJson(discoveryUrl: String, document: String): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_parse_discovery_document_json(discoveryUrl, document)) }

    fun profileScopedKey(baseKey: String, profileId: Int): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_profile_scoped_key(baseKey, profileId)) }

    fun isValidSyncClientId(clientId: String): Boolean? =
        library?.nuvio_is_valid_sync_client_id(clientId)?.let { it.toInt() != 0 }

    fun withoutProfileCredentialsJson(feature: String, payloadJson: String): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_without_profile_credentials_json(feature, payloadJson)) }

    fun preserveLocalProfileCredentialsJson(
        feature: String,
        remoteJson: String,
        localJson: String,
    ): String? =
        library?.let { lib ->
            readAndFree(lib, lib.nuvio_preserve_local_profile_credentials_json(feature, remoteJson, localJson))
        }

    fun parseIsoCalendarDate(raw: String?): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_parse_iso_calendar_date(raw)) }

    fun parseZonedIsoDateTimeEpochMs(raw: String): Long? = library?.let { lib ->
        val out = LongByReference()
        if (lib.nuvio_parse_zoned_iso_datetime_epoch_ms(raw, out).toInt() != 0) out.value else null
    }

    fun isoEpochDay(date: String): Long? = library?.let { lib ->
        val out = LongByReference()
        if (lib.nuvio_iso_epoch_day(date, out).toInt() != 0) out.value else null
    }

    fun isoDateFromEpochDay(epochDay: Long): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_iso_date_from_epoch_day(epochDay)) }

    fun isoUtcTimestamp(epochMs: Long): String? =
        library?.let { lib -> readAndFree(lib, lib.nuvio_iso_utc_timestamp(epochMs)) }

    fun extractReleaseYear(raw: String): Int? = library?.let { lib ->
        val year = lib.nuvio_extract_release_year(raw)
        year.takeIf { it >= 0 }
    }

    internal fun readAndFree(lib: NuvioCoreNativeLib, ptr: Pointer?): String? {
        if (ptr == null) return null
        return try {
            ptr.getString(0, "UTF-8")
        } finally {
            lib.nuvio_free_string(ptr)
        }
    }

    private fun loadLibrary(): NuvioCoreNativeLib {
        val explicitPath = System.getProperty("nuvio.core.lib")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(::File)
            ?.takeIf(File::isFile)
        if (explicitPath != null) {
            return Native.load(explicitPath.absolutePath, NuvioCoreNativeLib::class.java)
        }

        val resourceStream = NuvioCoreRustBridge::class.java.getResourceAsStream(BUNDLED_DLL_RESOURCE)
            ?: error("Bundled $BUNDLED_DLL_RESOURCE not found on classpath")
        val tempFile = Files.createTempFile("nuvio_core_ffi-", ".dll").toFile()
        tempFile.deleteOnExit()
        resourceStream.use { input ->
            Files.copy(input, tempFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        return Native.load(tempFile.absolutePath, NuvioCoreNativeLib::class.java)
    }
}
