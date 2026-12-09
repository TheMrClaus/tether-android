package com.tether.app.ui.settings

import com.tether.app.client.DeployState
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdateDeploy
import com.tether.app.client.UpdateDoc
import com.tether.app.client.UpdateNoteGroup
import com.tether.app.client.UpdatePending
import com.tether.app.client.UpdateVersion
import com.tether.app.client.UpdateView

/** The states the section and its goldens draw, built straight (no server). */
object ServerUpdateStates {
    private val deploy = UpdateDeploy(
        id = "u1", state = DeployState.Running, phase = "building", phaseIndex = 1, phaseCount = 6, version = "v0.2.7", toSha = "a".repeat(40),
        startedAt = 1_000L, updatedAt = 2_000L, endedAt = null, drainInFlight = null, drainDeadline = null, message = "", reason = null, productionTouched = false,
    )
    val doc = UpdateDoc(
        enabled = true, currentVersion = "v0.2.6", currentSha = "b".repeat(40), latestSha = "a".repeat(40), latestVersion = "v0.2.7", pending = UpdatePending.Yes,
        checkedAt = 1L, installedAhead = false, deployAvailable = true, notes = listOf("Faster session resume.", "Fewer restarts after an update."), deploy = null,
        versions = listOf(
            UpdateVersion(
                "v0.2.7",
                listOf(
                    UpdateNoteGroup("whats-new", "What's new", listOf("Faster session resume.")),
                    UpdateNoteGroup("bug-fixes", "Bug fixes", listOf("Fewer restarts after an update.")),
                ),
            ),
        ),
    )
    val available = ServerUpdateState(doc = doc, view = UpdateView.Pending(false))
    val upToDate = ServerUpdateState(doc = doc.copy(pending = UpdatePending.No), view = UpdateView.Idle)
    val running = ServerUpdateState(doc = doc.copy(deploy = deploy), view = UpdateView.Running(1, 6, "building", 1_000L, null, null, "v0.2.7", "u1"))
    val draining = ServerUpdateState(doc = doc.copy(deploy = deploy), view = UpdateView.Running(2, 6, "draining", 1_000L, 2, null, "v0.2.7", "u1"))
    val restarting = ServerUpdateState(doc = doc.copy(deploy = deploy), view = UpdateView.Running(3, 6, "restarting", 1_000L, null, null, "v0.2.7", "u1"), outage = true)
    val done = ServerUpdateState(doc = doc.copy(currentVersion = "v0.2.7", pending = UpdatePending.No), view = UpdateView.Done("v0.2.7", 190L, "u1"))
    val failed = ServerUpdateState(doc = doc, view = UpdateView.Failed("Update failed", "The build failed. Nothing changed; still on v0.2.6.", "u1"))
    val refused = ServerUpdateState(refusal = "This needs an owner sign-in (password, passkey, the SSO gateway or the paired Tether app).")
    /** An update is listed but this install runs unreleased code: the window says why and offers no Update key (plate `-ahead`). */
    val ahead = ServerUpdateState(doc = doc.copy(installedAhead = true, currentVersion = "v0.2.6+bc5dc2f"), view = UpdateView.Pending(false))
    val notActionable = ServerUpdateState(doc = doc.copy(deployAvailable = false), view = UpdateView.Pending(false))
    val hidden404 = ServerUpdateState(unsupported = true)
    /** No update; the running version's own notes (a server with `currentNotes`). */
    val currentWithNotes = ServerUpdateState(
        doc = doc.copy(
            currentVersion = "v0.2.7", latestVersion = "v0.2.7", pending = UpdatePending.No, notes = emptyList(),
            currentNotes = listOf(
                UpdateNoteGroup("whats-new", "What's new", listOf("Faster session list.")),
                UpdateNoteGroup("bug-fixes", "Bug fixes", listOf("Fixed a blank Usage page.")),
            ),
        ),
        view = UpdateView.Idle,
    )
    val disabled = ServerUpdateState(doc = doc.copy(enabled = false), view = UpdateView.Idle)
}
