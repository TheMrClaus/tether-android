package com.tether.app.ui.office

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.office.UrlQuery
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** L8b R10/R26 (office-view.tsx:25-29, 281-306): the Office feed's subscription frame and the set it draws. */
class OfficeFeedTest {
    @Test fun theFrameAsksForTheTwelveHourSetWithNoStatuses() {
        val frame = ClientMessage.OverviewSubscribe(OfficeFeed.subscription.filters, null, null).toJsonObject()
        val filters = frame["filters"]!!.jsonObject
        assertEquals("43200000", filters["activeWithinMs"]!!.jsonPrimitive.content)
        assertFalse("statuses" in filters)
    }

    // Plant: accept any page size -> the Overview's 24-card page is drawn before the Office snapshot.
    @Test fun onlyThePageOf200IsTheOfficeSet() {
        assertTrue(OfficeFeed.isOfficeSet(200))
        assertFalse(OfficeFeed.isOfficeSet(24))
        assertFalse(OfficeFeed.isOfficeSet(null))
    }
}
