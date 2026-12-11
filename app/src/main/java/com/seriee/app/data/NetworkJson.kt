package com.seriee.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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

/** Depth-checks [text], then decodes it as [T] with [NetworkJson]. */
internal inline fun <reified T> decodeNetworkJson(text: String): T {
    requireJsonDepthWithinCap(text)
    return NetworkJson.instance.decodeFromString(text)
}

/** Encodes a GraphQL POST body with [NetworkJson] (compact, field order = declaration order). */
internal inline fun <reified V> encodeGraphQlRequest(query: String, variables: V): String =
    NetworkJson.instance.encodeToString(
        GraphQlRequest.serializer(serializer<V>()),
        GraphQlRequest(query, variables),
    )

/** AniList GraphQL POST envelope ({query, variables}) shared by the AniList clients. */
@Serializable
internal data class GraphQlRequest<V>(
    val query: String,
    val variables: V,
)
