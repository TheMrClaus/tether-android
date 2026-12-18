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

/**
 * lib/history-paging.ts:90-101 (keepLoadedTurns): of the turns a snapshot sends as stubs (the first [trimmedBefore] ids of
 * `turnOrder`), the held bodies that stay. Walk back from the LAST stub; the first turn with no held body, or whose held
 * body is not [sameFinalTurn] as its stub, ends the walk, and it and every stub before it stay stubs. The kept bodies are
 * therefore one run that ends right before the first whole turn, so "Load earlier" (which fetches the leading stubs) never
 * leaves an empty turn behind a body.
 */
fun keptFinalRun(state: JsObj, trimmedBefore: Int?, held: (String) -> JsObj?): Set<String> {
    if (trimmedBefore == null || trimmedBefore <= 0) return emptySet()
    val order = (state["turnOrder"] as? JsArr)?.mapNotNull { (it as? JsStr)?.value }?.take(trimmedBefore) ?: return emptySet()
    val stubs = state["turnsById"] as? JsObj ?: return emptySet()
    val kept = LinkedHashSet<String>()
    for (id in order.asReversed()) {
        val body = held(id) ?: break
        val stub = stubs[id] as? JsObj ?: break
        if (!sameFinalTurn(body, stub)) break
        kept += id
    }
    return kept
}
