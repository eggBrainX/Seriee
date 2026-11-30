package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The share caption's pure helpers: hashtag building and line assembly. */
class ShareCaptionTest {

    @Test
    fun hashtagKeepsLettersAndDigitsOnly() {
        assertEquals("AngelBeats", titleHashtag("Angel Beats!"))
        assertEquals("ReZero", titleHashtag("Re:Zero"))
        assertEquals("SPYFAMILY", titleHashtag("SPY×FAMILY"))
        assertEquals("", titleHashtag("!!!"))
    }

    @Test
    fun captionWithEverything() {
        val caption = assembleShareCaption(
            title = "Angel Beats!",
            statusLine = "Watching · S1 Episode 0/13 • 0%",
            ratingLine = "★ 4/5",
            commentLine = "💬 “Amazing”",
            viaLine = "— via Seriee",
            hashtag = "AngelBeats"
        )
        assertEquals(
            "Angel Beats!\nWatching · S1 Episode 0/13 • 0%\n★ 4/5\n💬 “Amazing”\n— via Seriee\n#AngelBeats #Seriee",
            caption
        )
    }

    @Test
    fun captionOmitsMissingRatingAndComment() {
        val caption = assembleShareCaption(
            title = "Dune",
            statusLine = "Completed · Watched",
            ratingLine = null,
            commentLine = null,
            viaLine = "— via Seriee",
            hashtag = "Dune"
        )
        assertEquals("Dune\nCompleted · Watched\n— via Seriee\n#Dune #Seriee", caption)
    }

    @Test
    fun captionWithoutHashtagKeepsSerieeTag() {
        val caption = assembleShareCaption(
            title = "!!!",
            statusLine = "Watching · Episode 1/12 • 8%",
            ratingLine = null,
            commentLine = null,
            viaLine = "— via Seriee",
            hashtag = ""
        )
        assertEquals("!!!\nWatching · Episode 1/12 • 8%\n— via Seriee\n#Seriee", caption)
    }
}
