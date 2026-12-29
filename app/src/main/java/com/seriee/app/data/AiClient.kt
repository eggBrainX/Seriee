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
    fun chat(config: AiConfig, apiKey: String, systemPrompt: String, userMessage: String): String {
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
                            putJsonArray("parts") { add(buildJsonObject { put("text", userMessage) }) }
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
                            put("content", userMessage)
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
                            put("content", userMessage)
                        })
                    }
                }.toString()
            )
        }

        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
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
                // Status only: provider error bodies can echo request
                // details, and the key must never reach UI or logs.
                throw AiException("http-$status")
            }
            return extractReply(config.provider, responseText)
                ?: throw AiException("empty-reply")
        } finally {
            connection.disconnect()
        }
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
