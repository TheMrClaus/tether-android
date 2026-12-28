package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the server-update sentences that became one template per case. */
class ServerUpdateCopyPinTest {
    @Test fun busySessionCounts() {
        fun detail(n: Int) = ServerUpdateCopy.detail(UpdateView.Running(2, 6, "draining", null, n, null, null, "u1"))
        assertEquals("0 busy sessions are finishing background work.", detail(0))
        assertEquals("1 busy session is finishing background work.", detail(1))
        assertEquals("2 busy sessions are finishing background work.", detail(2))
        assertEquals("1500 busy sessions are finishing background work.", detail(1500))
    }

    @Test fun updatedSentences() {
        assertEquals("Updated to v0.2.7", ServerUpdateCopy.updated("v0.2.7"))
        assertEquals("Updated to the new version", ServerUpdateCopy.updated(null))
    }

    @Test fun failureSentences() {
        fun failed(state: String, current: String?): UpdateView.Failed {
            val doc = ServerUpdateJson.document(
                200,
                FixedRouteHttp.parseObject(ServerUpdateFixtures.doc(deploy = ServerUpdateFixtures.deploy(id = "u1", state = state, message = "It broke")))!!,
            )!!.copy(currentVersion = current)
            return ServerUpdateRules.derive(doc, UpdateMemory(trackedId = "u1"), 0L) as UpdateView.Failed
        }
        assertEquals("Update failed", failed("failed", "v0.2.6").title)
        assertEquals("It broke. Nothing changed; still on v0.2.6.", failed("failed", "v0.2.6").line)
        assertEquals("It broke. Nothing changed.", failed("failed", null).line)
        assertEquals("Update failed, rolled back to v0.2.6", failed("rolled-back", "v0.2.6").title)
        assertEquals("Update failed, rolled back to the previous version", failed("rolled-back", null).title)
        assertEquals("It broke.", failed("rolled-back", null).line)
    }

    @Test fun silentLaunchSentences() {
        fun line(current: String?): String {
            val doc = ServerUpdateJson.document(200, FixedRouteHttp.parseObject(ServerUpdateFixtures.doc())!!)!!.copy(currentVersion = current)
            val memory = UpdateMemory(launched = UpdateMemory.Launch("u1", 0L))
            return (ServerUpdateRules.derive(doc, memory, ServerUpdateRules.LAUNCH_SILENT_MS) as UpdateView.Failed).line
        }
        assertEquals("The update did not report back. Nothing changed; still on v0.2.6.", line("v0.2.6"))
        assertEquals("The update did not report back. Nothing changed.", line(null))
    }
}
