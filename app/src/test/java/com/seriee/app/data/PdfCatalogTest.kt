package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfCatalogTest {

    private fun item(
        title: String,
        status: WatchStatus = WatchStatus.Watching,
        lists: List<String> = emptyList()
    ) = MediaItem(
        id = title,
        title = title,
        type = MediaType.Series,
        status = status,
        poster = "",
        lists = lists
    )

    private val library = listOf(
        item("zeta Show", WatchStatus.Completed, lists = listOf("Favorites")),
        item("Alpha Show", WatchStatus.Watching, lists = listOf("Favorites", "Weekend")),
        item("beta Show", WatchStatus.Watching),
        item("Gamma Film", WatchStatus.PlanToWatch, lists = listOf("Weekend"))
    )

    @Test
    fun `scopes filter by status and custom list`() {
        assertEquals(4, pdfCatalogItems(library, PdfCatalogScope.All).size)
        assertEquals(
            listOf("Alpha Show", "beta Show"),
            pdfCatalogItems(library, PdfCatalogScope.Status(WatchStatus.Watching)).map { it.title }
        )
        assertEquals(
            listOf("zeta Show", "Alpha Show"),
            pdfCatalogItems(library, PdfCatalogScope.CustomList("Favorites")).map { it.title }
        )
        assertTrue(pdfCatalogItems(library, PdfCatalogScope.CustomList("Missing")).isEmpty())
    }

    @Test
    fun `sections follow status order with alphabetical titles`() {
        val sections = pdfCatalogSections(library, PdfCatalogScope.All)
        assertEquals(
            listOf(WatchStatus.Watching, WatchStatus.Completed, WatchStatus.PlanToWatch),
            sections.map { it.status }
        )
        assertEquals(listOf("Alpha Show", "beta Show"), sections[0].items.map { it.title })
        assertEquals(listOf("zeta Show"), sections[1].items.map { it.title })
    }

    @Test
    fun `scope options list whole library then present statuses then lists with counts`() {
        val options = pdfScopeOptions(library)
        assertEquals(PdfCatalogScope.All to 4, options.first())
        assertEquals(
            listOf(
                PdfCatalogScope.Status(WatchStatus.Watching) to 2,
                PdfCatalogScope.Status(WatchStatus.Completed) to 1,
                PdfCatalogScope.Status(WatchStatus.PlanToWatch) to 1,
                PdfCatalogScope.CustomList("Favorites") to 2,
                PdfCatalogScope.CustomList("Weekend") to 2
            ),
            options.drop(1)
        )
        // An empty library offers only the whole-library scope.
        assertEquals(listOf(PdfCatalogScope.All to 0), pdfScopeOptions(emptyList()))
    }

    @Test
    fun `pagination repeats a continued header when a section splits`() {
        val section = PdfCatalogSection(
            WatchStatus.Watching,
            (1..5).map { item("Show $it") }
        )
        // First page: header + 2 rows; later pages: header + 3 rows.
        val pages = planPdfCatalogPages(
            sections = listOf(section),
            firstPageCapacity = 3,
            pageCapacity = 4,
            headerCost = 1,
            rowCost = 1
        )
        assertEquals(2, pages.size)
        assertEquals(
            listOf(false, true),
            pages.map { (it.first() as PdfCatalogElement.SectionHeader).continued }
        )
        assertEquals(
            listOf("Show 1", "Show 2", "Show 3", "Show 4", "Show 5"),
            pages.flatten()
                .filterIsInstance<PdfCatalogElement.Row>()
                .map { it.item.title }
        )
    }

    @Test
    fun `a section header is never orphaned at the bottom of a page`() {
        val sections = listOf(
            PdfCatalogSection(WatchStatus.Watching, listOf(item("A"), item("B"))),
            PdfCatalogSection(WatchStatus.Completed, listOf(item("C")))
        )
        // Page 1 fits header + 2 rows exactly; the next header must move.
        val pages = planPdfCatalogPages(
            sections = sections,
            firstPageCapacity = 3,
            pageCapacity = 3,
            headerCost = 1,
            rowCost = 1
        )
        assertEquals(2, pages.size)
        assertTrue(pages[0].last() is PdfCatalogElement.Row)
        assertEquals(
            WatchStatus.Completed,
            (pages[1].first() as PdfCatalogElement.SectionHeader).status
        )
    }

    @Test
    fun `an empty catalog still plans one page for the cover header`() {
        val pages = planPdfCatalogPages(
            sections = emptyList(),
            firstPageCapacity = 10,
            pageCapacity = 10,
            headerCost = 1,
            rowCost = 1
        )
        assertEquals(listOf(emptyList<PdfCatalogElement>()), pages)
    }
}
