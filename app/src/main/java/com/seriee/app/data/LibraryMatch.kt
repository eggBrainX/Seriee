package com.seriee.app.data

/**
 * Finds the library entry [result] was added as, by (source, type, sourceId).
 * Type is part of the identity: TMDB movie and TV ids share the numeric
 * space, so owning movie 123 must not match TV 123.
 */
internal fun findLibraryItem(items: List<MediaItem>, result: MetadataResult): MediaItem? {
    if (result.sourceId.isBlank()) return null
    return items.firstOrNull {
        it.source == result.source && it.sourceId == result.sourceId && it.type == result.type
    }
}
