package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the handover sentences that became one template per case. */
class HandoverCopyPinTest {
    @Test fun alreadyHandedOff() {
        assertEquals("Already handed off to Lead.", Handover.reasonCopy("already_handed_off", "Lead"))
        assertEquals("Already handed off to another session.", Handover.reasonCopy("already_handed_off"))
        assertEquals("Already handed off to another session.", Handover.reasonCopy("already_handed_off", ""))
    }

    @Test fun refusedByWhatWasSent() {
        val tail = " can\u2019t wait for a handover. Stop handover first, or send text \u2014 it goes to the new session."
        assertEquals("Commands$tail", Handover.underwayCopy("command"))
        assertEquals("A delegation$tail", Handover.underwayCopy("delegate"))
        assertEquals("Attachments$tail", Handover.underwayCopy("attachments"))
    }
}
