package com.seriee.app.ui

import com.seriee.app.data.EpisodeFile
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Issue #163: the media form's initial signature must be a saveable string
 * that still distinguishes the opened form from any later edit, and a tag
 * typed but not yet committed must merge on save instead of being dropped.
 */
class MediaFormDiscardTest {

    private fun signature(
        title: String = "Show",
        tags: List<String> = listOf("Drama"),
        pendingTag: String = "",
        episodes: Map<Int, EpisodeFile> = mapOf(1 to EpisodeFile(1, "content://a", "ep1.mkv")),
    ): String = mediaFormSignature(
        listOf(
            title, "", MediaType.Series, WatchStatus.Watching, "", false,
            emptyList<String>(), "", "", "", "", "", null, false, tags, pendingTag,
            0, 0, false, false, null, null, null,
            listOf(listOf(1, "12", "3", episodes)),
        )
    )

    @Test
    fun `identical form state encodes identically`() {
        assertEquals(signature(), signature())
    }

    @Test
    fun `any field edit changes the signature`() {
        assertNotEquals(signature(), signature(title = "Show!"))
        assertNotEquals(signature(), signature(tags = listOf("Drama", "Comedy")))
    }

    @Test
    fun `typed but uncommitted tag counts as dirty`() {
        assertNotEquals(signature(), signature(pendingTag = "Comedy"))
    }

    @Test
    fun `separator-like user text cannot collide`() {
        // One tag containing a comma/space vs two separate tags, and titles
        // crafted to look like the encoding itself.
        assertNotEquals(
            signature(tags = listOf("a, b")),
            signature(tags = listOf("a", "b")),
        )
        assertNotEquals(
            signature(title = "S4:Show;"),
            signature(title = "Show"),
        )
    }

    @Test
    fun `episode file changes are detected regardless of map order`() {
        val a = mapOf(
            1 to EpisodeFile(1, "content://a", "ep1.mkv"),
            2 to EpisodeFile(2, "content://b", "ep2.mkv"),
        )
        val reordered = mapOf(
            2 to EpisodeFile(2, "content://b", "ep2.mkv"),
            1 to EpisodeFile(1, "content://a", "ep1.mkv"),
        )
        assertEquals(signature(episodes = a), signature(episodes = reordered))
        assertNotEquals(
            signature(episodes = a),
            signature(episodes = a + (2 to EpisodeFile(2, "content://c", "ep2.mkv"))),
        )
    }

    @Test
    fun `pending tag is committed on save with the field's cleanup`() {
        assertEquals(
            listOf("Drama", "Comedy"),
            mergePendingTag(listOf("Drama"), "  Comedy "),
        )
        // Commas separate tags (issue #285): pasting a list adds each one.
        assertEquals(
            listOf("Drama", "Sci", "Fi"),
            mergePendingTag(listOf("Drama"), "Sci,Fi"),
        )
        assertEquals(
            listOf("Action", "Drama", "Comedy"),
            mergePendingTag(emptyList(), "Action, Drama, Comedy"),
        )
    }

    @Test
    fun `blank or duplicate pending tag leaves tags untouched`() {
        val tags = listOf("Drama")
        assertSame(tags, mergePendingTag(tags, ""))
        assertSame(tags, mergePendingTag(tags, "   "))
        assertSame(tags, mergePendingTag(tags, "drama"))
    }
}
