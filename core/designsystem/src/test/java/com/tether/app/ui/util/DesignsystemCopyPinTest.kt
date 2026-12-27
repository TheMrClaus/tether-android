package com.tether.app.ui.util

import com.tether.app.client.Freshness
import com.tether.app.client.SessionSync
import com.tether.app.ui.components.FreshnessCopy
import com.tether.app.ui.components.expandToggleLabel
import com.tether.app.ui.text.SafeText
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of this module's counted and merged sentences. */
class DesignsystemCopyPinTest {

    private val day = 24 * 60 * 60_000L

    @Test
    fun ageInDays() {
        // Zero days is never worded: under a day the age is in hours.
        assertEquals("23 hr ago", FreshnessCopy.age(0L, day - 1))
        assertEquals("1 day ago", FreshnessCopy.age(0L, day))
        assertEquals("2 days ago", FreshnessCopy.age(0L, 2 * day))
        assertEquals("1500 days ago", FreshnessCopy.age(0L, 1500 * day))
    }

    @Test
    fun savedCopyWithItsAge() {
        val sync = SessionSync(Freshness.Saved, lastVerifiedAt = 0L)
        assertEquals("Saved copy · updated just now", FreshnessCopy.sessionLabel(sync, 0L))
        assertEquals("Saved copy · updated 1 day ago", FreshnessCopy.sessionLabel(sync, day))
        assertEquals("Saved copy · updated 2 days ago", FreshnessCopy.sessionLabel(sync, 2 * day))
        assertEquals("Saved copy · updated 1500 days ago", FreshnessCopy.sessionLabel(sync, 1500 * day))
        assertEquals("Saved copy", FreshnessCopy.sessionLabel(SessionSync(Freshness.Saved, null), day))
    }

    @Test
    fun copyNotice() {
        assertEquals("Copied text has 0 hidden control characters, drawn as ⟨U+…⟩", SafeText.copyNotice(0))
        assertEquals("Copied text has 1 hidden control character, drawn as ⟨U+…⟩", SafeText.copyNotice(1))
        assertEquals("Copied text has 2 hidden control characters, drawn as ⟨U+…⟩", SafeText.copyNotice(2))
        assertEquals("Copied text has 1500 hidden control characters, drawn as ⟨U+…⟩", SafeText.copyNotice(1500))
    }

    @Test
    fun showMoreLines() {
        assertEquals("Show more", expandToggleLabel(false, 0, Locale.US))
        assertEquals("Show 1 more line", expandToggleLabel(false, 1, Locale.US))
        assertEquals("Show 2 more lines", expandToggleLabel(false, 2, Locale.US))
        assertEquals("Show 1,500 more lines", expandToggleLabel(false, 1500, Locale.US))
    }

    @Test
    fun tokens() {
        assertEquals("0 tokens", tokenLabel(0))
        assertEquals("1 token", tokenLabel(1))
        assertEquals("2 tokens", tokenLabel(2))
        assertEquals("1.5K tokens", tokenLabel(1500))
    }
}
