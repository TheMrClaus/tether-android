package com.tether.app.client

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** D3-08 / D3-09 (hooks/use-sign-in-security.ts:212-251): the tolerant reads of the lockouts and activity bodies. */
class SignInAuditJsonTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun aLockoutNeedsAnIpAndOffencesAreAtLeastOne() {
        val v = DeviceSecurityJson.lockouts(
            obj(
                """{"enabled":true,"lockouts":[{"ip":"10.0.0.9","endsAt":1000,"offences":3},{"ip":"10.0.0.8","endsAt":"x","offences":0},{"ip":"10.0.0.7"},{"endsAt":5},{"ip":""},7],"clientIp":null}""",
            ),
        )!!
        assertEquals(listOf("10.0.0.9", "10.0.0.8", "10.0.0.7"), v.lockouts.map { it.ip })
        assertEquals(listOf(3, 1, 1), v.lockouts.map { it.offences })
        assertEquals(listOf(1000L, 0L, 0L), v.lockouts.map { it.endsAt })
        assertTrue(v.enabled)
        assertNull(v.clientIp)
    }

    /** use-sign-in-security.ts:215 readPausedUntil: a positive finite number, else null (an older server sends nothing). */
    @Test fun passwordPausedUntilIsAPositiveNumberElseNull() {
        fun until(body: String) = DeviceSecurityJson.lockouts(obj(body))!!.passwordPausedUntil
        assertEquals(1_800_000_000_000L, until("""{"lockouts":[],"passwordPausedUntil":1800000000000}"""))
        assertNull(until("""{"lockouts":[]}"""))
        assertNull(until("""{"lockouts":[],"passwordPausedUntil":null}"""))
        assertNull(until("""{"lockouts":[],"passwordPausedUntil":0}"""))
        assertNull(until("""{"lockouts":[],"passwordPausedUntil":-5}"""))
        assertNull(until("""{"lockouts":[],"passwordPausedUntil":"1800000000000"}"""))
    }

    @Test fun enabledIsAnythingButFalseAndTheStatusNeedsItsTwoStrings() {
        assertFalse(DeviceSecurityJson.lockouts(obj("""{"enabled":false,"lockouts":[]}"""))!!.enabled)
        assertTrue(DeviceSecurityJson.lockouts(obj("""{"lockouts":[]}"""))!!.enabled)
        assertNull(DeviceSecurityJson.lockouts(obj("""{"enabled":true}""")))
        val ok = DeviceSecurityJson.lockouts(obj("""{"lockouts":[],"clientIp":{"mode":"nginx","statusText":"Sign-in limits: per visitor (proxy)","warning":"no_visitor_address"}}"""))!!
        assertNotNull(ok.clientIp)
        assertNull(DeviceSecurityJson.lockouts(obj("""{"lockouts":[],"clientIp":{"mode":"nginx"}}"""))!!.clientIp)
    }

    @Test fun anActivityRowNeedsAnEventAndAFiniteTimestamp() {
        val rows = DeviceSecurityJson.activity(
            obj(
                """{"events":[
                  {"ts":10,"event":"signin","result":"success","method":"password","ip":"1.2.3.4","ua":"Firefox","count":3,"lastTs":20},
                  {"ts":"x","event":"signin"},{"event":"signin"},{"ts":5,"event":7},
                  {"ts":6,"event":"signin_refused","result":"refused","reason":"bad_credentials","count":1},
                  {"ts":7,"event":"logout","ua":"","reason":"","count":2.5},5
                ]}""",
            ),
        )!!
        assertEquals(listOf("signin", "signin_refused", "logout"), rows.map { it.event })
        val a = rows[0]
        assertEquals(3, a.count)
        assertEquals(20L, a.lastTs)
        assertEquals("Firefox", a.ua)
        val b = rows[1]
        assertEquals("unknown", b.method)
        assertEquals("unknown", b.ip)
        assertNull("count 1 is not shown", b.count)
        assertEquals("bad_credentials", b.reason)
        val c = rows[2]
        assertNull(c.ua)
        assertNull(c.reason)
        assertNull("a non-integer count is dropped", c.count)
    }

    @Test fun stringsAndRowsAreBounded() {
        val ip = "9".repeat(400)
        val v = DeviceSecurityJson.lockouts(obj("""{"lockouts":[{"ip":"$ip","offences":1}]}"""))!!
        assertTrue(v.lockouts.single().ip.length <= DeviceSecurityJson.MAX_IP + 1)
        val many = (1..500).joinToString(",") { """{"ts":$it,"event":"signin"}""" }
        assertEquals(DeviceSecurityJson.MAX_EVENTS, DeviceSecurityJson.activity(obj("""{"events":[$many]}"""))!!.size)
        assertNull(DeviceSecurityJson.activity(obj("""{"nope":1}""")))
    }
}
