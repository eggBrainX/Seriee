package com.seriee.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Minimal chat client for the AI assistant (issue #611).
 *
 * One request shape per provider family: Gemini generateContent,
 * Anthropic messages, and OpenAI-compatible chat/completions (OpenAI,
 * OpenRouter and custom endpoints). The user's key travels only in
 * the provider's auth header; it is never logged, never put in a URL
 * and never echoed in an error. Redirects are never followed — a 3xx
 * is an error, so a compromised or open-redirect endpoint cannot
 * bounce the key (custom headers are not stripped cross-host) or the
 * library snapshot to another host (hunt9 data H2). Endpoints must
 * be HTTPS without userinfo/query/fragment; plain HTTP is accepted
 * only for a loopback custom endpoint (a local model), which the
 * network security config also permits for loopback only.
 */
class AiException(message: String) : Exception(message)

/** One prior chat turn sent for context (hunt9 M10). */
data class AiChatTurn(val fromUser: Boolean, val text: String)

object AiClient {

    private const val MAX_RESPONSE_BYTES = 1_000_000
    private const val MAX_MODEL_PAGES = 5

    /** True when [endpoint] may receive the user's key and snapshot. */
    fun isEndpointAllowed(endpoint: String): Boolean {
        val url = runCatching { URL(endpoint.trim()) }.getOrNull() ?: return false
        if (url.host.isNullOrBlank()) return false
        if (!url.userInfo.isNullOrBlank()) return false
        if (!url.query.isNullOrBlank()) return false
        if (!url.ref.isNullOrBlank()) return false
        if (url.protocol.equals("https", ignoreCase = true)) return true
        if (!url.protocol.equals("http", ignoreCase = true)) return false
        val host = url.host.lowercase().trim('[', ']')
        return host == "localhost" || host == "127.0.0.1" || host == "::1"
    }

    /**
     * Normalises a user endpoint: trims, drops a trailing slash and a
     * pasted full path suffix (`.../v1/chat/completions`) so the
     * per-provider path is appended exactly once (hunt9 M7).
     */
    internal fun normalizeEndpoint(endpoint: String): String {
        var base = endpoint.trim().trimEnd('/')
        for (suffix in listOf("/chat/completions", "/messages", "/models")) {
            if (base.endsWith(suffix, ignoreCase = true)) {
                base = base.dropLast(suffix.length).trimEnd('/')
                break
            }
        }
        return base
    }

    private fun encodePathSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8")
            .replace("+", "%20")
            .replace("%2F", "%2F")

    /**
     * Sends one chat turn (with bounded prior-turn history) and
     * returns the model's text reply. Blocking — call from IO.
     */
    fun chat(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        userMessage: String,
        attachment: AiAttachment? = null,
        history: List<AiChatTurn> = emptyList()
    ): String {
        if (attachment != null &&
            !aiProviderSupports(config.provider, attachment.kind)
        ) {
            throw AiException("media-unsupported-${attachment.kind.name.lowercase()}")
        }
        if (attachment != null && !aiMimeAllowed(config.provider, attachment)) {
            throw AiException("media-unsupported-mime")
        }
        val endpoint = normalizeEndpoint(config.effectiveEndpoint)
        val model = config.effectiveModel
        if (apiKey.isBlank()) throw AiException("missing-key")
        if (model.isBlank()) throw AiException("missing-model")
        if (!isEndpointAllowed(endpoint)) throw AiException("endpoint-not-https")
        val turns = history.takeLast(10).map {
            it.copy(text = it.text.take(2_000))
        }

        val (url, headers, body) = when (config.provider) {
            AiProvider.Gemini -> Triple(
                "$endpoint/models/${encodePathSegment(model)}:generateContent",
                mapOf("x-goog-api-key" to apiKey),
                buildJsonObject {
                    putJsonObject("systemInstruction") {
                        putJsonArray("parts") {
                            add(buildJsonObject { put("text", systemPrompt) })
                        }
                    }
                    putJsonArray("contents") {
                        turns.forEach { turn ->
                            add(buildJsonObject {
                                put("role", if (turn.fromUser) "user" else "model")
                                putJsonArray("parts") {
                                    add(buildJsonObject { put("text", turn.text) })
                                }
                            })
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            putJsonArray("parts") {
                                add(buildJsonObject { put("text", userMessage) })
                                if (attachment != null) {
                                    add(buildJsonObject {
                                        putJsonObject("inlineData") {
                                            put("mimeType", attachment.mimeType)
                                            put("data", attachment.base64)
                                        }
                                    })
                                }
                            }
                        })
                    }
                }.toString()
            )
            AiProvider.Claude -> Triple(
                "$endpoint/messages",
                mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01"),
                buildJsonObject {
                    put("model", model)
                    put("max_tokens", 2048)
                    put("system", systemPrompt)
                    putJsonArray("messages") {
                        turns.forEach { turn ->
                            add(buildJsonObject {
                                put(
                                    "role",
                                    if (turn.fromUser) "user" else "assistant"
                                )
                                put("content", turn.text)
                            })
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            if (attachment == null) {
                                put("content", userMessage)
                            } else {
                                putJsonArray("content") {
                                    add(buildJsonObject {
                                        put("type", "image")
                                        putJsonObject("source") {
                                            put("type", "base64")
                                            put("media_type", attachment.mimeType)
                                            put("data", attachment.base64)
                                        }
                                    })
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", userMessage)
                                    })
                                }
                            }
                        })
                    }
                }.toString()
            )
            AiProvider.OpenAi, AiProvider.OpenRouter, AiProvider.Custom -> Triple(
                "$endpoint/chat/completions",
                mapOf("Authorization" to "Bearer $apiKey"),
                buildJsonObject {
                    put("model", model)
                    putJsonArray("messages") {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        turns.forEach { turn ->
                            add(buildJsonObject {
                                put(
                                    "role",
                                    if (turn.fromUser) "user" else "assistant"
                                )
                                put("content", turn.text)
                            })
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            if (attachment == null) {
                                put("content", userMessage)
                            } else {
                                putJsonArray("content") {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", userMessage)
                                    })
                                    add(buildJsonObject {
                                        put("type", "image_url")
                                        putJsonObject("image_url") {
                                            put(
                                                "url",
                                                "data:${attachment.mimeType};base64," +
                                                    attachment.base64
                                            )
                                        }
                                    })
                                }
                            }
                        })
                    }
                }.toString()
            )
        }

        val responseText = request(url, headers, body, apiKey)
        replyBlockReason(config.provider, responseText)?.let {
            throw AiException(it)
        }
        return extractReply(config.provider, responseText)
            ?: throw AiException("empty-reply")
    }

    /**
     * Lists model ids the key can use, following pagination (Gemini
     * nextPageToken, Claude has_more/last_id) up to a page cap.
     * Blocking — call from an IO dispatcher.
     */
    fun listModels(config: AiConfig, apiKey: String): List<String> {
        val endpoint = normalizeEndpoint(config.effectiveEndpoint)
        if (apiKey.isBlank()) throw AiException("missing-key")
        if (!isEndpointAllowed(endpoint)) throw AiException("endpoint-not-https")
        val headers = when (config.provider) {
            AiProvider.Gemini -> mapOf("x-goog-api-key" to apiKey)
            AiProvider.Claude -> mapOf(
                "x-api-key" to apiKey, "anthropic-version" to "2023-06-01"
            )
            AiProvider.OpenAi, AiProvider.OpenRouter, AiProvider.Custom ->
                mapOf("Authorization" to "Bearer $apiKey")
        }
        val ids = mutableListOf<String>()
        var pageToken: String? = null
        var afterId: String? = null
        repeat(MAX_MODEL_PAGES) {
            val url = when (config.provider) {
                AiProvider.Gemini -> "$endpoint/models?pageSize=1000" +
                    (pageToken?.let {
                        "&pageToken=" + URLEncoder.encode(it, "UTF-8")
                    } ?: "")
                AiProvider.Claude -> "$endpoint/models?limit=1000" +
                    (afterId?.let {
                        "&after_id=" + URLEncoder.encode(it, "UTF-8")
                    } ?: "")
                AiProvider.OpenAi, AiProvider.OpenRouter, AiProvider.Custom ->
                    "$endpoint/models"
            }
            val text = request(url, headers, null, apiKey)
            val pageIds = parseModelIds(config.provider, text)
            if (pageIds.isEmpty() && ids.isEmpty()) {
                // A 200 with no recognisable model list is not a
                // working connection (hunt9 M6).
                throw AiException("empty-model-list")
            }
            ids += pageIds
            val root = runCatching {
                Json.parseToJsonElement(text) as? JsonObject
            }.getOrNull()
            pageToken = (root?.get("nextPageToken") as? JsonPrimitive)
                ?.contentOrNull?.takeIf { it.isNotBlank() }
            val hasMore = (root?.get("has_more") as? JsonPrimitive)
                ?.contentOrNull?.toBooleanStrictOrNull() == true
            afterId = if (hasMore) {
                (root.get("last_id") as? JsonPrimitive)?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            if (pageToken == null && afterId == null) {
                return ids.distinct()
            }
        }
        return ids.distinct()
    }

    /**
     * Verifies key + model without spending a chat turn: the model
     * list must load, be non-empty and contain the effective model.
     * Returns how many models the key can see. Blocking.
     */
    fun testConnection(config: AiConfig, apiKey: String): Int {
        val models = listModels(config, apiKey)
        val model = config.effectiveModel
        if (model.isBlank()) throw AiException("missing-model")
        if (model !in models) throw AiException("model-not-found: $model")
        return models.size
    }

    /** Model ids from each provider's /models shape; type-safe (H3). */
    internal fun parseModelIds(
        provider: AiProvider,
        responseText: String
    ): List<String> {
        val root = runCatching {
            Json.parseToJsonElement(responseText) as? JsonObject
        }.getOrNull() ?: return emptyList()
        val ids = when (provider) {
            AiProvider.Gemini -> (root["models"] as? JsonArray)?.mapNotNull { entry ->
                val obj = entry as? JsonObject ?: return@mapNotNull null
                val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                    ?.mapNotNull {
                        (it as? JsonPrimitive)?.contentOrNull
                    }
                if (methods != null && "generateContent" !in methods) {
                    return@mapNotNull null
                }
                (obj["name"] as? JsonPrimitive)?.contentOrNull
                    ?.removePrefix("models/")
            }
            AiProvider.Claude, AiProvider.OpenAi,
            AiProvider.OpenRouter, AiProvider.Custom ->
                (root["data"] as? JsonArray)?.mapNotNull { entry ->
                    ((entry as? JsonObject)?.get("id") as? JsonPrimitive)
                        ?.contentOrNull
                }
        }
        return ids.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    /**
     * One HTTP request; [body] null means GET. Redirects are refused
     * (3xx is an error, never followed with the key attached) and a
     * response over the cap is an explicit error, not a silent
     * truncation (hunt9 M6, data H2). On non-2xx the provider's own
     * error message is surfaced sanitised.
     */
    private fun request(
        url: String,
        headers: Map<String, String>,
        body: String?,
        apiKey: String
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = if (body == null) "GET" else "POST"
            connectTimeout = 30_000
            readTimeout = 90_000
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            if (body != null) {
                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }
            val status = connection.responseCode
            if (status in 300..399) {
                throw AiException("redirect-refused-$status")
            }
            val stream = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val bytes = stream?.use { input ->
                val buffer = ByteArray(MAX_RESPONSE_BYTES + 1)
                var read = 0
                while (read < buffer.size) {
                    val n = input.read(buffer, read, buffer.size - read)
                    if (n < 0) break
                    read += n
                }
                if (read > MAX_RESPONSE_BYTES) {
                    throw AiException("response-too-large")
                }
                buffer.copyOf(read)
            } ?: ByteArray(0)
            val responseText = String(bytes, Charsets.UTF_8)
            if (status !in 200..299) {
                throw AiException(providerErrorMessage(status, responseText, apiKey))
            }
            return responseText
        } finally {
            connection.disconnect()
        }
    }

    /**
     * "http-400: API key not valid…" Extracts error.message plus a
     * machine reason, redacts the key and anything key-shaped, caps
     * length. Type-safe against odd shapes; never returns raw body.
     */
    internal fun providerErrorMessage(
        status: Int,
        responseText: String,
        apiKey: String
    ): String {
        val root = runCatching {
            Json.parseToJsonElement(responseText) as? JsonObject
        }.getOrNull()
        val error = root?.get("error") as? JsonObject
        fun prim(obj: JsonObject?, key: String): String? =
            (obj?.get(key) as? JsonPrimitive)?.contentOrNull
        val message = prim(error, "message") ?: prim(root, "message")
        val reason = (error?.get("details") as? JsonArray)
            ?.firstNotNullOfOrNull { detail ->
                prim(detail as? JsonObject, "reason")
            }
            ?: prim(error, "status")
            ?: prim(error, "type")
            ?: prim(error, "code")
        val parts = listOfNotNull(
            message?.takeIf { it.isNotBlank() },
            reason?.takeIf { it.isNotBlank() && message?.contains(it) != true }
                ?.let { "($it)" }
        )
        if (parts.isEmpty()) return "http-$status"
        var text = parts.joinToString(" ")
        if (apiKey.isNotBlank()) text = text.replace(apiKey, "***")
        text = text.replace(Regex("AIza[0-9A-Za-z_\\-]{10,}"), "***")
            .replace(Regex("sk-[0-9A-Za-z_\\-]{10,}"), "***")
            .replace(Regex("AQ\\.[0-9A-Za-z_\\-]{10,}"), "***")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(300)
        return "http-$status: $text"
    }

    /**
     * Safety block / refusal / truncation is its own error, not an
     * "empty reply" (hunt9 M6). Returns an error code or null.
     */
    internal fun replyBlockReason(
        provider: AiProvider,
        responseText: String
    ): String? {
        val root = runCatching {
            Json.parseToJsonElement(responseText) as? JsonObject
        }.getOrNull() ?: return null
        fun prim(obj: JsonObject?, key: String): String? =
            (obj?.get(key) as? JsonPrimitive)?.contentOrNull
        return when (provider) {
            AiProvider.Gemini -> {
                val blocked = prim(
                    root["promptFeedback"] as? JsonObject, "blockReason"
                )
                val finish = prim(
                    (root["candidates"] as? JsonArray)
                        ?.firstOrNull() as? JsonObject,
                    "finishReason"
                )
                when {
                    !blocked.isNullOrBlank() -> "blocked-safety"
                    finish == "SAFETY" || finish == "PROHIBITED_CONTENT" ->
                        "blocked-safety"
                    finish == "MAX_TOKENS" -> "reply-truncated"
                    else -> null
                }
            }
            AiProvider.Claude -> when (prim(root, "stop_reason")) {
                "refusal" -> "blocked-safety"
                "max_tokens" -> "reply-truncated"
                else -> null
            }
            AiProvider.OpenAi, AiProvider.OpenRouter, AiProvider.Custom -> {
                val finish = prim(
                    (root["choices"] as? JsonArray)
                        ?.firstOrNull() as? JsonObject,
                    "finish_reason"
                )
                when (finish) {
                    "content_filter" -> "blocked-safety"
                    "length" -> "reply-truncated"
                    else -> null
                }
            }
        }
    }

    /** Pulls the assistant text out of each provider's shape. */
    internal fun extractReply(provider: AiProvider, responseText: String): String? {
        val root = runCatching {
            Json.parseToJsonElement(responseText) as? JsonObject
        }.getOrNull() ?: return null
        fun prim(obj: JsonObject?, key: String): String? =
            (obj?.get(key) as? JsonPrimitive)?.contentOrNull
        val text = when (provider) {
            AiProvider.Gemini -> {
                val parts = ((root["candidates"] as? JsonArray)
                    ?.firstOrNull() as? JsonObject)
                    ?.get("content")?.let { it as? JsonObject }
                    ?.get("parts") as? JsonArray
                parts?.mapNotNull { prim(it as? JsonObject, "text") }
                    ?.joinToString("")
            }
            AiProvider.Claude -> {
                (root["content"] as? JsonArray)?.mapNotNull { block ->
                    val obj = block as? JsonObject ?: return@mapNotNull null
                    if (prim(obj, "type") == "text") prim(obj, "text") else null
                }?.joinToString("")
            }
            AiProvider.OpenAi, AiProvider.OpenRouter, AiProvider.Custom -> {
                val message = ((root["choices"] as? JsonArray)
                    ?.firstOrNull() as? JsonObject)
                    ?.get("message") as? JsonObject
                prim(message, "content")
                    ?: (message?.get("content") as? JsonArray)
                        ?.mapNotNull { prim(it as? JsonObject, "text") }
                        ?.joinToString("")
            }
        }
        return text?.trim()?.takeIf { it.isNotEmpty() }
    }
}
