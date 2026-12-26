package com.tether.app.ui.shell

import org.junit.rules.ExternalResource

/** The Office is switched off in the app ([OfficeSwitch]); its own tests turn it on for their run. */
class OfficeOn : ExternalResource() {
    private var before = false

    override fun before() {
        before = OfficeSwitch.enabled
        OfficeSwitch.enabled = true
    }

    override fun after() {
        OfficeSwitch.enabled = before
    }
}
