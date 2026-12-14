package com.seriee.app.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.buildSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.serializer

/**
 * Shared JSON config for network responses (tech-stack upgrade Phase 3).
 *
 * Tolerance mirrors what the previous `org.json` `opt*` reads accepted:
 * unknown keys are ignored, numbers-as-strings and other lenient shapes are
 * accepted, and JSON nulls coerce to DTO defaults instead of failing. The
 * depth cap still runs before decoding (see [decodeNetworkJson]) because a
 * bracket bomb must be rejected before any recursive parser sees it; input
 * size is bounded earlier by `readBoundedText`.
 */
internal object NetworkJson {
    val instance: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }
}

/**
 * Stops [HttpURLConnection] from following redirects on a
 * credential-bearing request. A redirect would replay the request —
 * Authorization/api-key headers, or a URL carrying the key — against a
 * server-chosen target; instead the 3xx surfaces to the caller, whose
 * existing non-2xx handling treats it as an error.
 */
internal fun HttpURLConnection.disableRedirects(): HttpURLConnection {
    instanceFollowRedirects = false
    return this
}

/**
 * True for URLs that carry a credential (TMDB `api_key`, OMDb
 * `apikey`) or hit a credentialed API host (AniList GraphQL).
 * Credential-free metadata hosts (e.g. TVMaze) keep following
 * redirects so normal metadata loading is unaffected.
 */
internal fun isCredentialBearingUrl(urlStr: String): Boolean = runCatching {
    val url = URL(urlStr)
    url.host.lowercase() in setOf(
        "graphql.anilist.co",
        "api.themoviedb.org",
        "www.omdbapi.com",
    ) || url.query.orEmpty().split('&').any {
        it.startsWith("api_key=") || it.startsWith("apikey=")
    }
}.getOrDefault(true)

/** Depth-checks [text], then decodes it as [T] with [NetworkJson]. */
internal inline fun <reified T> decodeNetworkJson(text: String): T {
    requireJsonDepthWithinCap(text)
    return NetworkJson.instance.decodeFromString(text)
}

/** Top-level list twin of [decodeNetworkJson]: malformed elements are skipped (see [LenientListSerializer]). */
internal inline fun <reified T> decodeNetworkJsonList(text: String): List<T> {
    requireJsonDepthWithinCap(text)
    return NetworkJson.instance.decodeFromString(LenientListSerializer(serializer<T>()), text)
}

/** Encodes a GraphQL POST body with [NetworkJson] (compact, field order = declaration order). */
internal inline fun <reified V> encodeGraphQlRequest(query: String, variables: V): String =
    NetworkJson.instance.encodeToString(
        GraphQlRequest.serializer(serializer<V>()),
        GraphQlRequest(query, variables),
    )

/**
 * List serializer with the former org.json tolerance: a non-array value
 * decodes as an empty list, and elements that fail to decode (JSON null,
 * wrong-type entries) are skipped instead of failing the whole response.
 * Encoding is the ordinary JSON array.
 */
@OptIn(kotlinx.serialization.InternalSerializationApi::class)
internal class LenientListSerializer<T>(
    private val elementSerializer: KSerializer<T>,
) : KSerializer<List<T>> {

    override val descriptor: SerialDescriptor =
        buildSerialDescriptor("LenientList", StructureKind.LIST) {
            element("element", elementSerializer.descriptor)
        }

    override fun deserialize(decoder: Decoder): List<T> {
        val jsonDecoder = decoder as? JsonDecoder ?: return emptyList()
        val tree = jsonDecoder.decodeJsonElement()
        val array = tree as? JsonArray ?: return emptyList()
        val json = jsonDecoder.json
        return array.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement(elementSerializer, element) }.getOrNull()
        }
    }

    override fun serialize(encoder: Encoder, value: List<T>) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("LenientListSerializer can only be used with JSON")
        jsonEncoder.encodeJsonElement(
            JsonArray(value.map { jsonEncoder.json.encodeToJsonElement(elementSerializer, it) })
        )
    }

    companion object {
        operator fun <T> invoke(elementSerializer: KSerializer<T>): KSerializer<List<T>> =
            LenientListSerializer(elementSerializer)
    }
}

/** Int matching `Number.intValue()` tolerance: quoted numbers and floats (truncated) decode; anything else fails. */
internal object LenientIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("LenientInt", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("LenientIntSerializer can only be used with JSON")
        val element = jsonDecoder.decodeJsonElement()
        val text = (element as? JsonPrimitive)?.content
            ?: throw SerializationException("Expected a number for Int, got: $element")
        return text.toIntOrNull()
            ?: text.toDoubleOrNull()?.toInt()
            ?: throw SerializationException("Expected a number for Int, got: $text")
    }

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}

/** Long twin of [LenientIntSerializer]. */
internal object LenientLongSerializer : KSerializer<Long> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("LenientLong", PrimitiveKind.LONG)

    override fun deserialize(decoder: Decoder): Long {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("LenientLongSerializer can only be used with JSON")
        val element = jsonDecoder.decodeJsonElement()
        val text = (element as? JsonPrimitive)?.content
            ?: throw SerializationException("Expected a number for Long, got: $element")
        return text.toLongOrNull()
            ?: text.toDoubleOrNull()?.toLong()
            ?: throw SerializationException("Expected a number for Long, got: $text")
    }

    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)
}

/** AniList GraphQL POST envelope ({query, variables}) shared by the AniList clients. */
@Serializable
internal data class GraphQlRequest<V>(
    val query: String,
    val variables: V,
)
