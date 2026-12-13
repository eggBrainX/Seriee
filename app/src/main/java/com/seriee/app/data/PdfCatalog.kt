package com.seriee.app.data

import java.util.Locale

/**
 * Pure planning logic for the PDF collection catalog (issue #454): which
 * titles a scope includes, how they group into status sections, and how
 * section headers and rows paginate. The Android renderer in
 * `ui/PdfExport.kt` only draws what this file plans, so ordering, scoping
 * and page breaks are unit-tested without a PdfDocument.
 */

/** What one PDF catalog export covers. */
sealed interface PdfCatalogScope {
    /** The whole library. */
    data object All : PdfCatalogScope

    /** Only titles in one [WatchStatus]. */
    data class Status(val status: WatchStatus) : PdfCatalogScope

    /** Only titles in the custom list named [name] (exact match). */
    data class CustomList(val name: String) : PdfCatalogScope
}

/** One status section of the catalog, titles already in print order. */
data class PdfCatalogSection(
    val status: WatchStatus,
    val items: List<MediaItem>
)

/** Titles included by [scope], in library order (sorting happens later). */
fun pdfCatalogItems(items: List<MediaItem>, scope: PdfCatalogScope): List<MediaItem> =
    when (scope) {
        PdfCatalogScope.All -> items
        is PdfCatalogScope.Status -> items.filter { it.status == scope.status }
        is PdfCatalogScope.CustomList -> items.filter { scope.name in it.lists }
    }

/**
 * Groups the scoped titles into one section per status present, sections in
 * [WatchStatus] declaration order and titles alphabetical inside a section.
 * Lowercasing pins [Locale.ROOT] so the print order never depends on the
 * device locale (same discipline as the CSV export, issue #372).
 */
fun pdfCatalogSections(
    items: List<MediaItem>,
    scope: PdfCatalogScope
): List<PdfCatalogSection> =
    pdfCatalogItems(items, scope)
        .groupBy { it.status }
        .entries
        .sortedBy { it.key.ordinal }
        .map { (status, sectionItems) ->
            PdfCatalogSection(
                status = status,
                items = sectionItems.sortedBy { it.title.lowercase(Locale.ROOT) }
            )
        }

/**
 * The scopes worth offering for [items], each with its title count: the
 * whole library first, then every status present, then every custom list
 * (alphabetical). Empty scopes are never offered.
 */
fun pdfScopeOptions(items: List<MediaItem>): List<Pair<PdfCatalogScope, Int>> {
    val options = mutableListOf<Pair<PdfCatalogScope, Int>>()
    options += PdfCatalogScope.All to items.size
    WatchStatus.entries.forEach { status ->
        val count = items.count { it.status == status }
        if (count > 0) options += PdfCatalogScope.Status(status) to count
    }
    items.flatMap { it.lists }
        .distinct()
        .sortedBy { it.lowercase(Locale.ROOT) }
        .forEach { name ->
            options += PdfCatalogScope.CustomList(name) to items.count { name in it.lists }
        }
    return options
}

/** One drawable element of a planned catalog page. */
sealed interface PdfCatalogElement {
    /**
     * A status section header band. [continued] marks a header repeated at
     * the top of a page because the section started on an earlier page.
     */
    data class SectionHeader(
        val status: WatchStatus,
        val itemCount: Int,
        val continued: Boolean
    ) : PdfCatalogElement

    /** One title row. */
    data class Row(val item: MediaItem) : PdfCatalogElement
}

/**
 * Greedy pagination in abstract height units (the renderer passes points).
 * The first page holds less because the cover header sits on it. A section
 * header is never orphaned at the bottom of a page: it moves with its first
 * row, and a section that splits across pages repeats its header with
 * [PdfCatalogElement.SectionHeader.continued] set. An empty catalog still
 * plans exactly one (empty) page so the cover header prints.
 */
fun planPdfCatalogPages(
    sections: List<PdfCatalogSection>,
    firstPageCapacity: Int,
    pageCapacity: Int,
    headerCost: Int,
    rowCost: Int
): List<List<PdfCatalogElement>> {
    require(firstPageCapacity > 0 && pageCapacity > 0) { "page capacity must be positive" }
    require(headerCost > 0 && rowCost > 0) { "element cost must be positive" }
    require(headerCost + rowCost <= pageCapacity) { "a header plus one row must fit a page" }

    val pages = mutableListOf<MutableList<PdfCatalogElement>>()
    var page = mutableListOf<PdfCatalogElement>()
    var remaining = firstPageCapacity

    fun newPage() {
        pages += page
        page = mutableListOf()
        remaining = pageCapacity
    }

    sections.forEach { section ->
        var index = 0
        var continued = false
        while (index < section.items.size) {
            // Header plus at least one row, or start the section fresh.
            if (remaining < headerCost + rowCost) newPage()
            page += PdfCatalogElement.SectionHeader(section.status, section.items.size, continued)
            remaining -= headerCost
            while (index < section.items.size && remaining >= rowCost) {
                page += PdfCatalogElement.Row(section.items[index])
                remaining -= rowCost
                index++
            }
            continued = true
            if (index < section.items.size) newPage()
        }
    }
    pages += page
    return pages
}
