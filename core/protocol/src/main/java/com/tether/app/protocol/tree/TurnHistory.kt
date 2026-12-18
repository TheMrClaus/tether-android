package com.tether.app.protocol.tree

/**
 * lib/history-paging.ts `sameFinalTurn` (tth-7ekr.18, v184): a turn body fetched earlier ([held]) is still the server's final body
 * for the turn a new snapshot sent as a stub ([stub]) only while both are `done` and agree on `endedAt`, `runCount` and
 * `contentVersion` (absent = 0). Content that reached a finished turn while the app was away (a late sub-agent message, tool
 * progress, Antigravity media) bumps its contentVersion, so the old copy is dropped and the turn loads again on demand.
 */
fun sameFinalTurn(held: JsObj, stub: JsObj): Boolean {
    fun num(o: JsObj, key: String): Double? = (o[key] as? JsNum)?.value
    fun status(o: JsObj): String? = (o["status"] as? JsStr)?.value
    return status(held) == "done" && status(stub) == "done" &&
        num(held, "endedAt") == num(stub, "endedAt") &&
        num(held, "runCount") == num(stub, "runCount") &&
        (num(held, "contentVersion") ?: 0.0) == (num(stub, "contentVersion") ?: 0.0)
}
