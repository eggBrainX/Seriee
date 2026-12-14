package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class MalXmlParserTest {

    private val sampleXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <myanimelist>
          <myinfo><user_name>tester</user_name></myinfo>
          <anime>
            <entry>
              <series_animedb_id>21</series_animedb_id>
              <series_title><![CDATA[One Piece]]></series_title>
              <series_type>TV</series_type>
              <series_episodes>1000</series_episodes>
              <my_watched_episodes>42</my_watched_episodes>
              <my_score>8</my_score>
              <my_status>Watching</my_status>
              <series_image>https://img/op.jpg</series_image>
              <my_tags>Action, Adventure</my_tags>
              <my_comments><![CDATA[Great &amp; fun]]></my_comments>
            </entry>
          </anime>
          <anime>
            <entry>
              <series_animedb_id>9</series_animedb_id>
              <series_title>A &amp; B</series_title>
              <series_type>Movie</series_type>
              <series_episodes>0</series_episodes>
              <my_watched_episodes>0</my_watched_episodes>
              <my_score>0</my_score>
              <my_status>On-Hold</my_status>
              <series_image></series_image>
              <my_tags></my_tags>
              <my_comments></my_comments>
            </entry>
          </anime>
        </myanimelist>
    """.trimIndent()

    @Test
    fun `parses entries with CDATA and entities`() {
        val entries = MalXmlParser.parseBytes(sampleXml.toByteArray(Charsets.UTF_8))

        assertEquals(2, entries.size)

        val first = entries[0]
        assertEquals("21", first.id)
        assertEquals("One Piece", first.title)
        assertEquals("TV", first.type)
        assertEquals(1000, first.totalEpisodes)
        assertEquals(42, first.watchedEpisodes)
        assertEquals(8, first.score)
        assertEquals("Watching", first.status)
        assertEquals("https://img/op.jpg", first.image)
        assertEquals(listOf("Action", "Adventure"), first.tags)
        assertEquals("Great & fun", first.comments)

        val second = entries[1]
        assertEquals("A & B", second.title)
        assertEquals("Movie", second.type)
        assertEquals(0, second.totalEpisodes)
        assertEquals("On-Hold", second.status)
    }

    @Test
    fun `parses a real MAL export shape - fields under anime, numeric status`() {
        // Shape of an actual myanimelist.net export: no <entry> wrapper,
        // my_status is a numeric code, my_score may be decimal.
        val xml = """
            <?xml version="1.0" encoding="UTF-8" ?>
            <myanimelist>
              <myinfo>
                <user_id>12345</user_id>
                <user_name>tester</user_name>
                <user_export_type>1</user_export_type>
              </myinfo>
              <anime>
                <series_animedb_id>21</series_animedb_id>
                <series_title><![CDATA[One Piece]]></series_title>
                <series_type>TV</series_type>
                <series_episodes>0</series_episodes>
                <series_status>1</series_status>
                <series_start>1999-10-20</series_start>
                <series_end>0000-00-00</series_end>
                <series_image>https://cdn.myanimelist.net/images/anime/6/73245.jpg</series_image>
                <my_id>0</my_id>
                <my_watched_episodes>1100</my_watched_episodes>
                <my_start_date>0000-00-00</my_start_date>
                <my_finish_date>0000-00-00</my_finish_date>
                <my_rated></my_rated>
                <my_score>9</my_score>
                <my_storage></my_storage>
                <my_storage_value>0.00</my_storage_value>
                <my_status>1</my_status>
                <my_comments><![CDATA[]]></my_comments>
                <my_times_watched>0</my_times_watched>
                <my_rewatch_value>0</my_rewatch_value>
                <my_priority>LOW</my_priority>
                <my_tags><![CDATA[]]></my_tags>
                <my_rewatching>0</my_rewatching>
                <my_rewatching_ep>0</my_rewatching_ep>
                <my_discuss>1</my_discuss>
                <my_sns>default</my_sns>
                <update_on_import>0</update_on_import>
              </anime>
              <anime>
                <series_animedb_id>199</series_animedb_id>
                <series_title><![CDATA[Spirited Away]]></series_title>
                <series_type>Movie</series_type>
                <series_episodes>1</series_episodes>
                <series_image>https://cdn.myanimelist.net/images/anime/6/79597.jpg</series_image>
                <my_watched_episodes>1</my_watched_episodes>
                <my_score>8.50</my_score>
                <my_status>2</my_status>
                <my_tags><![CDATA[favorite]]></my_tags>
                <my_comments><![CDATA[]]></my_comments>
                <update_on_import>0</update_on_import>
              </anime>
              <anime>
                <series_animedb_id>5114</series_animedb_id>
                <series_title><![CDATA[Fullmetal Alchemist: Brotherhood]]></series_title>
                <series_type>TV</series_type>
                <series_episodes>64</series_episodes>
                <series_image></series_image>
                <my_watched_episodes>0</my_watched_episodes>
                <my_score>0</my_score>
                <my_status>6</my_status>
                <my_tags><![CDATA[]]></my_tags>
                <my_comments><![CDATA[]]></my_comments>
                <update_on_import>0</update_on_import>
              </anime>
            </myanimelist>
        """.trimIndent()

        val entries = MalXmlParser.parseBytes(xml.toByteArray(Charsets.UTF_8))
        assertEquals(3, entries.size)
        assertEquals("21", entries[0].id)
        assertEquals("One Piece", entries[0].title)
        assertEquals(1100, entries[0].watchedEpisodes)
        assertEquals(9, entries[0].score)
        assertEquals("1", entries[0].status)
        assertEquals(9, entries[1].score) // 8.50 rounds
        assertEquals(listOf("favorite"), entries[1].tags)

        val mapped = ImportMapper.fromMal(entries)
        assertEquals(WatchStatus.Watching, mapped[0].status)
        assertEquals(WatchStatus.Completed, mapped[1].status)
        assertEquals(MediaType.Movie, mapped[1].type)
        assertEquals(WatchStatus.PlanToWatch, mapped[2].status)
    }

    @Test
    fun `reads gzip exports`() {
        val gz = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(sampleXml.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        assertTrue(MalXmlParser.isGzip(gz))
        assertEquals(2, MalXmlParser.parseBytes(gz).size)
    }

    @Test
    fun `decodes numeric entities`() {
        val xml = """
            <myanimelist><anime><entry>
              <series_animedb_id>1</series_animedb_id>
              <series_title>Pok&#233;mon</series_title>
              <series_type>TV</series_type>
              <series_episodes>10</series_episodes>
              <my_watched_episodes>1</my_watched_episodes>
              <my_score>0</my_score>
              <my_status>Watching</my_status>
            </entry></anime></myanimelist>
        """.trimIndent()
        assertEquals("Pokémon", MalXmlParser.parseBytes(xml.toByteArray()).single().title)
    }

    @Test
    fun `keeps malformed numeric entities instead of crashing`() {
        val xml = """
            <myanimelist><anime><entry>
              <series_animedb_id>1</series_animedb_id>
              <series_title>Bad &#xD800; and &#x110000; and &#99999999999;</series_title>
              <series_type>TV</series_type>
              <series_episodes>10</series_episodes>
              <my_watched_episodes>1</my_watched_episodes>
              <my_score>0</my_score>
              <my_status>Watching</my_status>
            </entry></anime></myanimelist>
        """.trimIndent()

        val title = MalXmlParser.parseBytes(xml.toByteArray()).single().title
        assertEquals("Bad &#xD800; and &#x110000; and &#99999999999;", title)
    }

    @Test
    fun `parses a gzip export from a stream`() {
        val gz = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(sampleXml.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        assertEquals(2, MalXmlParser.parse(ByteArrayInputStream(gz)).size)
    }

    @Test
    fun `rejects a gzip that expands past the size cap`() {
        // Highly compressible payload generated in memory: a small archive
        // whose decompressed size crosses the cap must be refused while it is
        // being read, not after it has been fully expanded.
        val oversized = ByteArray((MalXmlParser.MAX_BYTES + 1024 * 1024).toInt())
        val gz = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(oversized) }
        }.toByteArray()

        val error = runCatching { MalXmlParser.parseBytes(gz) }.exceptionOrNull()

        assertTrue(error is ImportException)
        assertEquals(ImportError.FileInvalid, (error as ImportException).error)
    }

    @Test
    fun `rejects a raw stream past the size cap`() {
        val oversized = ByteArrayInputStream(ByteArray((MalXmlParser.MAX_BYTES + 1).toInt()))

        val error = runCatching { MalXmlParser.parse(oversized) }.exceptionOrNull()

        assertTrue(error is ImportException)
        assertEquals(ImportError.FileInvalid, (error as ImportException).error)
    }

    @Test
    fun `rejects files that are not MAL exports`() {
        val error = runCatching {
            MalXmlParser.parseBytes("just some text".toByteArray())
        }.exceptionOrNull()

        assertTrue(error is ImportException)
        assertEquals(ImportError.FileInvalid, (error as ImportException).error)
    }

    @Test
    fun `rejects blank files`() {
        val error = runCatching {
            MalXmlParser.parseBytes(ByteArray(0))
        }.exceptionOrNull()

        assertTrue(error is ImportException)
    }

    @Test
    fun `empty but valid export returns no entries`() {
        val empty = "<myanimelist><anime></anime></myanimelist>"
        assertTrue(MalXmlParser.parseBytes(empty.toByteArray()).isEmpty())
    }

    @Test
    fun `rejects exports past the entry cap`() {
        val entry = "<anime><entry><series_title>T</series_title></entry></anime>"
        val xml = "<myanimelist>" + entry.repeat(MalXmlParser.MAX_ENTRIES + 1) + "</myanimelist>"

        val error = runCatching { MalXmlParser.parseBytes(xml.toByteArray()) }.exceptionOrNull()

        assertTrue(error is ImportException)
        assertEquals(ImportError.FileInvalid, (error as ImportException).error)
    }

    @Test
    fun `blank entries count toward the entry cap`() {
        val entry = "<anime><entry></entry></anime>"
        val xml = "<myanimelist>" + entry.repeat(MalXmlParser.MAX_ENTRIES + 1) + "</myanimelist>"

        val error = runCatching { MalXmlParser.parseBytes(xml.toByteArray()) }.exceptionOrNull()

        assertTrue(error is ImportException)
    }

    @Test
    fun `export at the entry cap still parses`() {
        val entry = "<anime><entry><series_title>T</series_title></entry></anime>"
        val xml = "<myanimelist>" + entry.repeat(MalXmlParser.MAX_ENTRIES) + "</myanimelist>"

        assertEquals(MalXmlParser.MAX_ENTRIES, MalXmlParser.parseBytes(xml.toByteArray()).size)
    }

    @Test
    fun `flood of unclosed anime tags does not hang or crash`() {
        // The old DOTALL regex rescanned to EOF for every unclosed <anime>;
        // the index scanner pairs the first open with the only close and
        // finishes in one pass.
        val xml = "<myanimelist>" + "<anime>".repeat(100_000) + "</anime></myanimelist>"

        assertTrue(MalXmlParser.parseBytes(xml.toByteArray()).isEmpty())
    }

    @Test
    fun `entries after unclosed junk still parse`() {
        val xml = """
            <myanimelist>
              <anime><entry><series_title>Kept</series_title></entry></anime>
              <anime><anime><entry><series_title>Nested</series_title></entry></anime>
            </myanimelist>
        """.trimIndent()

        assertEquals(listOf("Kept", "Nested"), MalXmlParser.parseBytes(xml.toByteArray()).map { it.title })
    }

    @Test
    fun `tag scan does not match longer tag names sharing a prefix`() {
        val xml = """
            <myanimelist><anime><entry>
              <series_title_extra>Wrong</series_title_extra>
              <series_title>Right</series_title>
            </entry></anime></myanimelist>
        """.trimIndent()

        assertEquals("Right", MalXmlParser.parseBytes(xml.toByteArray()).single().title)
    }

    @Test
    fun `opening tags with attributes still parse`() {
        val xml = """
            <myanimelist><anime id="1"><entry>
              <series_title lang="en">Attributed</series_title>
            </entry></anime></myanimelist>
        """.trimIndent()

        assertEquals("Attributed", MalXmlParser.parseBytes(xml.toByteArray()).single().title)
    }

    @Test
    fun `field lengths are capped`() {
        val longTitle = "T".repeat(5_000)
        val longComment = "C".repeat(20_000)
        val xml = """
            <myanimelist><anime>
            <series_animedb_id>1</series_animedb_id>
            <series_title>$longTitle</series_title>
            <series_type>TV</series_type>
            <series_episodes>12</series_episodes>
            <my_watched_episodes>1</my_watched_episodes>
            <my_score>8</my_score><my_status>1</my_status>
            <series_image>https://cdn.myanimelist.net/${"x".repeat(5_000)}.jpg</series_image>
            <my_tags>${(1..50).joinToString(",") { "tag$it" }}</my_tags>
            <my_comments>$longComment</my_comments>
            </anime></myanimelist>
        """.trimIndent()
        val entry = MalXmlParser.parseBytes(xml.toByteArray(Charsets.UTF_8)).single()
        assertEquals(500, entry.title.length)
        assertEquals(4_000, entry.comments.length)
        assertEquals(2_048, entry.image.length)
        assertEquals(20, entry.tags.size)
    }

}
