package com.seriee.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal chat client for the AI assistant (issue #611).
 *
 * One request shape per provider family: Gemini generateContent,
 * Anthropic messages, and OpenAI-compatible chat/completions (OpenAI,
 * OpenRouter and custom endpoints). The user's key travels only in
 * the provider's auth header; it is never logged, never put in a URL
 * and never echoed in an error. Endpoints must be HTTPS — plain HTTP
 * is accepted only for a loopback custom endpoint (a local model on
 * the same device/network the user controls).
 */
class AiException(message: String) : Exception(message)

object AiClient {

    private const val MAX_RESPONSE_BYTES = 1_000_000

    /** True when [endpoint] may receive the user's key and library snapshot. */
    fun isEndpointAllowed(endpoint: String): Boolean {
        val url = runCatching { URL(endpoint.trim()) }.getOrNull() ?: return false
        if (url.protocol.equals("https", ignoreCase = true)) return true
        if (!url.protocol.equals("http", ignoreCase = true)) return false
        val host = url.host.lowercase()
        return host == "localhost" || host == "127.0.0.1" || host == "::1"
    }

    /**
     * Sends one chat turn and returns the model's text reply.
     * Blocking — call from an IO dispatcher.
     */
    fun chat(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        userMessage: String,
        attachment: AiAttachment? = null
    ): String {
        if (attachment != null &&
            !aiProviderSupports(config.provider, attachment.kind)
        ) {
            throw AiException("media-unsupported-${attachment.kind.name.lowercase()}")
        }
        val endpoint = config.effectiveEndpoint
        val model = config.effectiveModel
        if (apiKey.isBlank()) throw AiException("missing-key")
        if (model.isBlank()) throw AiException("missing-model")
        if (!isEndpointAllowed(endpoint)) throw AiException("endpoint-not-https")

        val (url, headers, body) = when (config.provider) {
            AiProvider.Gemini -> Triple(
                "$endpoint/models/$model:generateContent",
                mapOf("x-goog-api-key" to apiKey),
                buildJsonObject {
                    putJsonObject("systemInstruction") {
                        putJsonArray("parts") { add(buildJsonObject { put("text", systemPrompt) }) }
                    }
                    putJsonArray("contents") {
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
                                                "data:${attachment.mimeType};base64,${attachment.base64}"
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
        return extractReply(config.provider, responseText)
            ?: throw AiException("empty-reply")
    }

    /**
     * Lists model ids the key can use, for the model picker and the
     * Test connection button. Gemini: GET /models filtered to
     * generateContent-capable models; OpenAI-compatible and Claude:
     * GET /models. Blocking — call from an IO dispatcher.
     */
    fun listModels(config: AiConfig, apiKey: String): List<String> {
        val endpoint = config.effectiveEndpoint
        if (apiKey.isBlank()) throw AiException("missing-key")
        if (!isEndpointAllowed(endpoint)) throw AiException("endpoint-not-https")
        val (url, headers) = when (config.provider) {
            AiProvider.Gemini -> "$endpoint/models?pageSize=1000" to
                mapOf("x-goog-api-key" to apiKey)
            AiProvider.Claude -> "$endpoint/models?limit=1000" to
                mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01")
            AiProvider.OpenAi, AiProvider.OpenRouter, AiProvider.Custom ->
                "$endpoint/models" to mapOf("Authorization" to "Bearer $apiKey")
        }
        return parseModelIds(config.provider, request(url, headers, null, apiKey))
    }

    /**
     * Verifies key + model without spending a chat turn: the model
     * list must load and contain the effective model. Returns the
     * number of models the key can see. Blocking.
     */
    fun testConnection(config: AiConfig, apiKey: String): Int {
        val models = listModels(config, apiKey)
        val model = config.effectiveModel
        if (models.isNotEmpty() && model !in models) {
            throw AiException("model-not-found: $model")
        }
        return models.size
    }

    /** Model ids from each provider's /models response shape. */
    internal fun parseModelIds(provider: AiProvider, responseText: String): List<String> {
        val root = runCatching { Json.parseToJsonElement(responseText).jsonObject }
            .getOrNull() ?: return emptyList()
        val ids = when (provider) {
            AiProvider.Gemini -> (root["models"] as? JsonArray)?.mapNotNull { entry ->
                val obj = entry.jsonObject
                val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                if (methods != null && "generateContent" !in methods) return@mapNotNull null
                obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
            }
            AiProvider.Claude, AiProvider.OpenAi,
            AiProvider.OpenRouter, AiProvider.Custom ->
                (root["data"] as? JsonArray)?.mapNotNull { entry ->
                    entry.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                }
        }
        return ids.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    /**
     * One HTTP request; [body] null means GET. On a non-2xx the
     * provider's own error message is surfaced (sanitized, key
     * redacted, length-capped) instead of a bare status code — a
     * Gemini 400 alone cannot distinguish an invalid key from a bad
     * model or a malformed request.
     */
    private fun request(
        url: String,
        headers: Map<String, String>,
        body: String?,
        apiKey: String
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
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
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.use { input ->
                val buffer = ByteArray(MAX_RESPONSE_BYTES)
                var read = 0
                while (read < buffer.size) {
                    val n = input.read(buffer, read, buffer.size - read)
                    if (n < 0) break
                    read += n
                }
                String(buffer, 0, read, Charsets.UTF_8)
            }.orEmpty()
            if (status !in 200..299) {
                throw AiException(providerErrorMessage(status, responseText, apiKey))
            }
            return responseText
        } finally {
            connection.disconnect()
        }
    }

    /**
     * "http-400: API key not valid. Please pass a valid API key."
     * Extracts error.message (Gemini/OpenAI/Claude all use it) plus a
     * machine reason when present, redacts the key and anything that
     * looks like one, and caps the length. Never returns the raw body.
     */
    internal fun providerErrorMessage(status: Int, responseText: String, apiKey: String): String {
        val root = runCatching { Json.parseToJsonElement(responseText).jsonObject }.getOrNull()
        val error = root?.get("error")?.jsonObject
        val message = error?.get("message")?.jsonPrimitive?.contentOrNull
            ?: root?.get("message")?.jsonPrimitive?.contentOrNull
        val reason = (error?.get("details") as? JsonArray)
            ?.firstNotNullOfOrNull { detail ->
                detail.jsonObject["reason"]?.jsonPrimitive?.contentOrNull
            }
            ?: error?.get("status")?.jsonPrimitive?.contentOrNull
            ?: error?.get("type")?.jsonPrimitive?.contentOrNull
            ?: error?.get("code")?.jsonPrimitive?.contentOrNull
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

    /** Pulls the assistant text out of each provider's response shape. */
    internal fun extractReply(provider: AiProvider, responseText: String): String? {
        val root = runCatching { Json.parseToJsonElement(responseText).jsonObject }
            .getOrNull() ?: return null
        val text = when (provider) {
            AiProvider.Gemini -> {
                val parts = (root["candidates"] as? JsonArray)
                    ?.firstOrNull()?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("parts") as? JsonArray
                parts?.mapNotNull {
                    it.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                }?.joinToString("")
            }
            AiProvider.Claude -> {
                (root["content"] as? JsonArray)?.mapNotNull { block ->
                    val obj = block.jsonObject
                    if (obj["type"]?.jsonPrimitive?.contentOrNull == "text") {
                        obj["text"]?.jsonPrimitive?.contentOrNull
                    } else null
                }?.joinToString("")
            }
            AiProvider.OpenAi, AiProvider.OpenRouter, AiProvider.Custom -> {
                (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject
                    ?.get("content")?.jsonPrimitive?.contentOrNull
            }
        }
        return text?.trim()?.takeIf { it.isNotEmpty() }
    }
}
