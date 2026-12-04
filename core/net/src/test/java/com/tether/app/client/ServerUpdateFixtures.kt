package com.tether.app.client

/** Documents shaped as tether lib/server/update-http.ts builds them (`document()`, `projectStatus`). */
object ServerUpdateFixtures {
    const val SHA_NEW = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    const val SHA_OLD = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"

    fun deploy(id: String = "tether-update-v0.2.7-abc", state: String = "running", phase: String = "building", index: Int = 1, message: String = "Building v0.2.7.", extra: String = "") =
        """{"id":"$id","state":"$state","phase":"$phase","phaseIndex":$index,"phaseCount":6,"version":"v0.2.7","fromSha":"$SHA_OLD","toSha":"$SHA_NEW","startedAt":"2026-12-04T08:00:00.000Z","updatedAt":"2026-12-04T08:00:20.000Z","endedAt":null,"reason":null,"message":"$message","productionTouched":false,"release":null,"releaseUrl":null,"logPath":"/x/log","drain":null$extra}"""

    fun doc(
        enabled: Boolean = true,
        pending: String = "true",
        current: String = "v0.2.6",
        latest: String = "v0.2.7",
        deployAvailable: Boolean = true,
        installedAhead: Boolean = false,
        deploy: String = "null",
        notes: String = """["Faster resume.","Fewer restarts."]""",
    ) =
        """{"enabled":$enabled,"current":{"version":"$current","sha":"$SHA_OLD"},"latest":{"sha":"$SHA_NEW","version":"$latest"},"pending":$pending,"checkedAt":1764835200000,"installedAhead":$installedAhead,"deployAvailable":$deployAvailable,"notes":$notes,"versions":[{"version":"$latest","groups":[{"category":"whats-new","title":"What's new","notes":["Faster resume."]}]}],"moreVersions":0,"moreUrl":null,"deploy":$deploy}"""

    const val OWNER_403 = """{"error":"This needs an owner sign-in (password, passkey, the SSO gateway or the paired Tether app)."}"""
}
