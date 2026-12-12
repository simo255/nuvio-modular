package com.nuvio.tv.extensions

import android.content.Context
import com.nuvio.extensions.API_VERSION
import com.nuvio.extensions.Capability
import com.nuvio.extensions.ExtensionNetwork
import com.nuvio.extensions.MediaLibrary
import com.nuvio.extensions.LibraryItem
import com.nuvio.extensions.LibraryQuery
import com.nuvio.extensions.RuntimeReply
import com.nuvio.extensions.boundedJson
import com.nuvio.extensions.extensionJson
import com.nuvio.extensions.publicUrl
import com.nuvio.extensions.origin
import com.nuvio.extensions.validText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

internal interface ScriptSandbox : AutoCloseable {
    suspend fun evaluate(source: String): String
}

internal class ExtensionMedia(val url: String, val title: String, val format: String,
    val queue: List<LibraryItem> = emptyList(), val index: Int = 0)

internal class ExtensionSession(
    private val sandbox: ScriptSandbox,
    private val access: ExtensionAccess,
    private val registry: ExtensionRegistry,
    private val network: ExtensionNetwork,
    private val authorized: () -> Boolean,
    private val onMedia: (ExtensionMedia) -> Unit,
    private val onMessage: (String) -> Unit
) : AutoCloseable {
    private val manifest = access.extension.manifest
    private val networkRequests = ArrayDeque<Long>()
    private var lastLog = 0L
    private var lastNotification = 0L
    private var catalogWrites = 0
    private var library: MediaLibrary? = null

    suspend fun start(context: Context) {
        val bootstrap = withContext(Dispatchers.IO) {
            context.assets.open("nuvio-extension-bootstrap.js").bufferedReader().use { it.readText() }
        }
        withTimeout(4_000) {
            sandbox.evaluate(bootstrap)
            sandbox.evaluate(access.extension.script + "\n;\"\";")
        }
        val publicMetadata = buildJsonObject {
            put("id", manifest.id)
            put("version", manifest.version)
            put("name", manifest.name)
            put("apiVersion", API_VERSION)
        }
        val capabilities = buildJsonObject {
            Capability.entries.filter { it.permission == null || it.permission in manifest.permissions }
                .forEach { put(it.id, API_VERSION) }
        }
        dispatch("activate", "", buildJsonObject {
            put("metadata", publicMetadata)
            put("capabilities", capabilities)
        })
    }

    suspend fun dispatch(kind: String, id: String, argument: JsonElement = JsonNull): JsonElement =
        withTimeout(16_000) {
            check(authorized()) { "Extension is no longer active" }
            sandbox.evaluate("__nuvioHost.start(${JsonPrimitive(kind)}, ${JsonPrimitive(id)}, $argument)")
            var calls = 0
            var sequence = 0
            var mediaRequested = false
            while (true) {
                check(authorized()) { "Extension is no longer active" }
                val message = withTimeout(2_500) { sandbox.evaluate("__nuvioHost.poll()") }
                val reply = extensionJson.decodeFromString<RuntimeReply>(boundedJson(message, 90 * 1024))
                when (reply.state) {
                    "done" -> return@withTimeout reply.result ?: JsonNull
                    "pending" -> delay(16)
                    "error" -> error("Extension handler failed")
                    "request" -> {
                        require(++calls <= 24) { "Capability request quota exceeded" }
                        val requestId = requireNotNull(reply.sequence)
                        require(requestId > sequence && requestId <= 10_000) { "Invalid capability request" }
                        sequence = requestId
                        val method = requireNotNull(reply.method)
                        val response = try {
                            val canPlay = kind == "event" && !mediaRequested
                            if (method == "player.play" || method == "library.play") mediaRequested = true
                            dispatchCapability(method, reply.argument, canPlay)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            sandbox.evaluate("__nuvioHost.respond($requestId, false, ${JsonPrimitive(
                                if (failure is SecurityException) "PERMISSION_DENIED" else "REQUEST_FAILED"
                            )})")
                            continue
                        }
                        check(authorized()) { "Extension is no longer active" }
                        sandbox.evaluate("__nuvioHost.respond($requestId, true, $response)")
                    }
                    else -> error("Invalid extension response")
                }
            }
            @Suppress("UNREACHABLE_CODE")
            JsonNull
        }

    private suspend fun dispatchCapability(method: String, raw: JsonElement?, canPlay: Boolean): JsonElement {
        val argument = raw as? JsonObject ?: error("Invalid capability parameters")
        return when (method) {
            "library.list", "library.play" -> {
                requireGrant("library.read")
                val data = library ?: registry.library(access).also { library = it }
                val query = extensionJson.decodeFromJsonElement<LibraryQuery>(argument.getValue("query"))
                if (method == "library.list") {
                    withContext(Dispatchers.Default) {
                        extensionJson.encodeToJsonElement(data.page(query, System.currentTimeMillis() / 1000))
                    }
                } else {
                    requireGrant("player.play")
                    require(canPlay)
                    val id = argument.string("id", 32)
                    val queue = data.select(query)
                    val index = queue.indexOfFirst { it.id == id }
                    val item = queue[index]
                    onMedia(ExtensionMedia(item.url, item.title, item.format, queue, index))
                    JsonNull
                }
            }
            "catalog.publish" -> {
                requireGrant("catalog.publish")
                require(++catalogWrites <= 32)
                registry.publishCatalog(access, extensionJson.decodeFromJsonElement(argument.getValue("items")))
                JsonNull
            }
            "storage.get", "storage.set", "storage.remove" -> {
                requireGrant("storage")
                val value = if (method == "storage.set") argument.string("value", 12 * 1024, allowEmpty = true) else null
                registry.storage(access, argument.string("key", 64), value, method != "storage.get")
                    ?.let(::JsonPrimitive) ?: JsonNull
            }
            "http.get" -> {
                requireGrant("network")
                val now = android.os.SystemClock.elapsedRealtime()
                while (networkRequests.firstOrNull()?.let { now - it >= 60_000 } == true) networkRequests.removeFirst()
                require(networkRequests.size < 12) { "Network request quota exceeded" }
                networkRequests.addLast(now)
                val url = publicUrl(argument.string("url", 2048))
                val result = withContext(Dispatchers.IO) { network.get(url, 96 * 1024, manifest.network.allowedOrigins.toSet()) }
                buildJsonObject {
                    put("status", result.status)
                    put("text", result.bytes.decodeToString(throwOnInvalidSequence = true))
                }
            }
            "player.play" -> {
                requireGrant("player.play")
                require(canPlay) { "Playback requires a user action" }
                val url = publicUrl(argument.string("url", 2048))
                val title = argument.string("title", 100)
                val format = argument.string("format", 16)
                require(url.origin() in manifest.network.allowedOrigins && format in setOf("hls", "progressive"))
                onMedia(ExtensionMedia(url.toString(), title, format))
                JsonNull
            }
            "notifications.show" -> {
                requireGrant("notifications")
                val now = android.os.SystemClock.elapsedRealtime()
                if (lastNotification == 0L || now - lastNotification >= 5_000) {
                    lastNotification = now
                    onMessage(argument.string("text", 140))
                }
                JsonNull
            }
            "logger.log" -> {
                // Local diagnostics record the event without including extension-controlled data.
                argument.string("text", 200)
                val now = android.os.SystemClock.elapsedRealtime()
                if (lastLog == 0L || now - lastLog >= 1_000) {
                    lastLog = now
                    android.util.Log.d("NuvioExtensions", "SDK log event from ${manifest.id}")
                }
                JsonNull
            }
            else -> throw SecurityException("Unknown capability")
        }
    }

    private fun requireGrant(permission: String) {
        if (!authorized() || permission !in manifest.permissions || permission !in access.approval.grants.permissions) {
            throw SecurityException("Capability is unavailable")
        }
    }

    private fun JsonObject.string(key: String, max: Int, allowEmpty: Boolean = false): String {
        val value = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("Invalid parameter")
        require(if (allowEmpty) value.length <= max else validText(value, max)) { "Invalid parameter" }
        return value
    }

    override fun close() = sandbox.close()
}
