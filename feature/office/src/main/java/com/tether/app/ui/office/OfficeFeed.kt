package com.tether.app.ui.office

import com.tether.app.protocol.model.OverviewFilters
import com.tether.app.protocol.office.OFFICE_ACTIVE_WITHIN_MS
import com.tether.app.protocol.overview.OverviewSubscription

/** The Office's feed (office-view.tsx:25-29, ov.tsx:30): `overview-subscribe {filters:{activeWithinMs: 12 h}}`; the server forces the page size to 200. */
object OfficeFeed {
    val subscription = OverviewSubscription(filters = OverviewFilters(activeWithinMs = OFFICE_ACTIVE_WITHIN_MS.toLong()))

    /** ov.tsx:306: only the Office set (page size 200) is drawn; the Overview's own 24-card page may still sit in the client state until the Office snapshot lands. */
    fun isOfficeSet(pageSize: Int?): Boolean = pageSize == com.tether.app.protocol.office.OFFICE_PAGE_SIZE
}
