package com.tether.app.protocol.office

/** The server protocol that first carries the Office wire (v174: `activeWithinMs`, card `subagents` / `backgroundWork`; lib/protocol.ts:1150-1162). */
const val OFFICE_MIN_PROTOCOL = 174

/** The Office version gate: shown only when the server's protocol is known and at least 174 (`null` = not yet known / before hello = hidden; the `xSupported(serverProtocol)` pattern). */
fun officeSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= OFFICE_MIN_PROTOCOL

/**
 * Office is a remembered view (lib/dashboard-view.ts: `DASHBOARD_VIEWS` includes "office"). An older server's web has no "office" in that list, so a stored
 * "office" normalises to null there: against a protocol below 174 (or before hello) the remembered view falls through exactly like an unknown key. Pure: the
 * caller (L8b's navigation) applies [fallback] and never subscribes while this returns false.
 * @return [remembered] when it may be restored, else [fallback] (existing install -> Sessions, else Overview, decided by the caller).
 */
fun rememberedViewKey(remembered: String?, serverProtocol: Int?, fallback: String?): String? =
    if (remembered == "office" && !officeSupported(serverProtocol)) fallback else remembered
