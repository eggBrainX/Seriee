package com.seriee.app.ui

/**
 * Bottom-nav layout (issue #601): five visual slots — Progress, Library,
 * Add (+, center), Insights, Discover — over a four-page pager. The Add
 * slot is an action (it opens the add form), never a page, so pager
 * indices and nav slots differ from Insights onward:
 *
 *   slot:  0 Progress   1 Library   2 Add   3 Insights   4 Discover
 *   page:  0            1           —       2            3
 *
 * Calendar is not a tab any more; it opens full-screen from the top bar.
 * Everything that translates between the two spaces (tab taps, the
 * sliding indicator, TalkBack next/previous, deep links) goes through
 * here so the mapping lives in exactly one place.
 */
internal object NavMapping {
    const val PAGE_PROGRESS = 0
    const val PAGE_LIBRARY = 1
    const val PAGE_INSIGHTS = 2
    const val PAGE_DISCOVER = 3
    const val PAGE_COUNT = 4

    const val SLOT_ADD = 2
    const val SLOT_COUNT = 5

    /** Nav slot showing pager [page]; the Add slot is never returned. */
    fun slotForPage(page: Int): Int = when (page.coerceIn(0, PAGE_COUNT - 1)) {
        PAGE_PROGRESS -> 0
        PAGE_LIBRARY -> 1
        PAGE_INSIGHTS -> 3
        else -> 4
    }

    /** Pager page behind nav [slot], or null for the Add action slot. */
    fun pageForSlot(slot: Int): Int? = when (slot) {
        0 -> PAGE_PROGRESS
        1 -> PAGE_LIBRARY
        SLOT_ADD -> null
        3 -> PAGE_INSIGHTS
        4 -> PAGE_DISCOVER
        else -> null
    }

    /**
     * Indicator position in slot space for a pager position in page
     * space (fractional while swiping). Library (page 1) to Insights
     * (page 2) crosses the Add slot, so the pill slides over it; it
     * never rests there because no page maps to the Add slot.
     */
    fun slotPosition(pagePosition: Float): Float {
        val pos = pagePosition.coerceIn(0f, (PAGE_COUNT - 1).toFloat())
        return when {
            pos <= PAGE_LIBRARY.toFloat() -> pos
            // Library -> Insights crosses the Add slot: slope 2 so the
            // pill passes over Add's center halfway through the swipe.
            pos <= PAGE_INSIGHTS.toFloat() -> 1f + (pos - 1f) * 2f
            else -> pos + 1f
        }
    }

    /** TalkBack "next tab" target page, clamped at Discover. */
    fun nextPage(page: Int): Int = (page + 1).coerceAtMost(PAGE_COUNT - 1)

    /** TalkBack "previous tab" target page, clamped at Progress. */
    fun previousPage(page: Int): Int = (page - 1).coerceAtLeast(PAGE_PROGRESS)
}
