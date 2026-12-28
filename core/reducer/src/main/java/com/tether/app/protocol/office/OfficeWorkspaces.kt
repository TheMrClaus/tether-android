package com.tether.app.protocol.office

import com.tether.app.protocol.i18n.tr

// 1:1 port of lib/office-workspaces.ts (andpar-ref 83ac0ea5): the workspace view's pure helpers. No Android, no clock, no I/O.

const val PINNED_WORKSPACES_CAP = 32
const val WORKSPACE_LABEL_CHARS = 120

/** `new Intl.Collator("en", { sensitivity: "base", numeric: true })`; injected so this module stays pure JVM (Android: android.icu, tests: ICU4J). */
fun interface OfficeCollator {
    fun compare(a: String, b: String): Int
}

private val JS_WS = Regex("[\\t\\n\\u000B\\u000C\\r \\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+")
private fun isJsWs(c: Char) = c == '\t' || c == '\n' || c == '\u000B' || c == '\u000C' || c == '\r' || c == ' ' || c == '\u00a0' ||
    c == '\u1680' || c in '\u2000'..'\u200a' || c == '\u2028' || c == '\u2029' || c == '\u202f' || c == '\u205f' || c == '\u3000' || c == '\uFEFF'

/** JS `String.prototype.trim`. */
internal fun jsTrim(s: String): String = s.trim { isJsWs(it) }
private fun jsTrimEnd(s: String): String = s.trimEnd { isJsWs(it) }

internal fun capText(value: String, max: Int): String {
    val flat = jsTrim(JS_WS.replace(value, " "))
    if (flat.length <= max) return flat
    return jsTrimEnd(flat.substring(0, maxOf(0, max - 1))) + "…"
}

private fun segmentsOf(key: String): List<String> = key.split("/").filter { it != "" }

/** `workspaceFor(key, []).label`: the key's last path segment, "Root" when it has none, capped. */
fun workspaceLabel(key: String): String = capText(segmentsOf(key).lastOrNull() ?: "Root", WORKSPACE_LABEL_CHARS)

/** E2's plates, one per distinct key (insertion order = first occurrence). */
fun workspacePlates(keys: List<String>): Map<String, String> {
    val unique = LinkedHashSet(keys).toList()
    val byLabel = LinkedHashMap<String, MutableList<String>>()
    for (k in unique) byLabel.getOrPut(workspaceLabel(k)) { mutableListOf() }.add(k)
    val out = LinkedHashMap<String, String>()
    for ((label, group) in byLabel) {
        if (group.size == 1) {
            out[group[0]] = label
            continue
        }
        val parents = group.associateWith { segmentsOf(it).dropLast(1) }
        fun run(k: String, n: Int): String {
            val p = parents[k] ?: emptyList()
            return if (p.size >= n) p.takeLast(n).joinToString("/") else "/" + p.joinToString("/")
        }
        val maxN = (group.maxOf { parents[it]?.size ?: 0 }) + 1
        for (k in group) {
            var qualifier: String? = null
            if (k == "") qualifier = tr("no folder")
            else {
                var n = 1
                while (n <= maxN && qualifier == null) {
                    val mine = run(k, n)
                    if (group.all { o -> o == k || o == "" || run(o, n) != mine }) qualifier = mine
                    n++
                }
                if (qualifier == null) qualifier = run(k, maxN)
            }
            out[k] = "$label · ${capText(qualifier, WORKSPACE_LABEL_CHARS)}"
        }
    }
    val seen = HashMap<String, Int>()
    for (k in unique.sorted()) {
        val plate = out[k] ?: ""
        val n = (seen[plate] ?: 0) + 1
        seen[plate] = n
        if (n > 1) out[k] = "$plate ($n)"
    }
    return out
}

/** O-34: the part after the first " · " (the rest joined with a space), or the whole label. */
fun accountPart(label: String): String =
    if (label.contains(" · ")) label.split(" · ").drop(1).joinToString(" ") else label

private val NICK = Regex("^.+ \\((.+)\\)$")

/** O-36: the plate's text for an account room: the account's own name, or "Default". */
fun accountName(key: String, label0: String, harness: String, harnessLabel: String? = null): String {
    val label = jsTrim(label0)
    if (key.startsWith("harness:") || key == "claude-default") return "Default"
    if (label.contains(" · ")) return label.split(" · ").drop(1).joinToString(" ")
    fun same(a: String, b: String?) = b != null && a.lowercase() == jsTrim(b).lowercase()
    if (same(label, harnessLabel) || same(label, harness)) return "Default"
    val nick = NICK.matchEntire(label)
    if (nick != null) {
        val n = jsTrim(nick.groupValues[1])
        return if (n.lowercase() == "default") "Default" else n
    }
    return if (label == "") "Default" else label
}

/** JS `slice(from, to)` for non-negative arguments. */
internal fun jsSlice(s: String, from: Int, to: Int): String {
    val a = minOf(from, s.length)
    val b = minOf(to, s.length)
    return if (b <= a) "" else s.substring(a, b)
}

private val NON_LN = Regex("[^\\p{L}\\p{N}]")

/** E4's account tags over EVERY account in account order. */
fun accountTags(accounts: List<OfficeAccountRef>): Map<String, String> {
    val tags = LinkedHashMap<String, String>()
    val used = HashMap<String, MutableSet<String>>()
    for (a in accounts) {
        val part = accountPart(a.label)
        val stripped = NON_LN.replace(part, "")
        val name = if (stripped != "") stripped else NON_LN.replace(a.harness, "").ifEmpty { "Ac" }
        fun mk(n: Int): String = jsSlice(name, 0, 1).uppercase() + jsSlice(name, 1, n).lowercase()
        val taken = used.getOrPut(a.harness) { mutableSetOf() }
        var tag = mk(2)
        if (taken.contains(tag.lowercase())) tag = mk(3)
        var d = 2
        while (taken.contains(tag.lowercase()) && d <= 9) {
            tag = mk(1) + d.toString()
            d++
        }
        taken.add(tag.lowercase())
        tags[a.key] = tag
    }
    return tags
}

data class OfficeAccountRef(val key: String, val label: String, val harness: String)

@kotlinx.serialization.Serializable
data class WorkspaceOrderRoom(val key: String, val plate: String, val working: Boolean, val drawn: Int)

private fun firstOrder(rooms: List<WorkspaceOrderRoom>, collator: OfficeCollator): List<String> =
    rooms.sortedWith { a, b ->
        val c1 = (if (!a.working) 1 else 0) - (if (!b.working) 1 else 0)
        if (c1 != 0) return@sortedWith c1
        val c2 = b.drawn - a.drawn
        if (c2 != 0) return@sortedWith c2
        val c3 = collator.compare(a.plate, b.plate)
        if (c3 != 0) return@sortedWith c3
        a.key.compareTo(b.key)
    }.map { it.key }

/** E3's order: `prev` null or empty gives the first order; later calls keep places, append new keys, drop vanished ones. */
fun workspaceOrder(prev: List<String>?, rooms: List<WorkspaceOrderRoom>, collator: OfficeCollator): List<String> {
    if (prev == null || prev.isEmpty()) return firstOrder(rooms, collator)
    val present = rooms.map { it.key }.toSet()
    val kept = LinkedHashSet(prev).filter { it in present }
    val keptSet = kept.toSet()
    return kept + firstOrder(rooms.filter { it.key !in keptSet }, collator)
}

/** Client mirror of `normalizePinnedWorkspaces`: absolute, NUL-free, de-duplicated, capped; junk dropped. */
fun normalizeWorkspaceRoots(value: List<Any?>?): List<String> {
    if (value == null) return emptyList()
    val out = ArrayList<String>()
    for (entry in value) {
        if (entry !is String || !entry.startsWith("/") || entry.contains('\u0000')) continue
        if (out.contains(entry)) continue
        out.add(entry)
        if (out.size >= PINNED_WORKSPACES_CAP) break
    }
    return out
}

/** The hit labels of a view, by account key (a workspace view lists every account incl. `harness:` ones; an account view skips the default rooms). */
fun hitLabels(rooms: List<Pair<String, String>>, accounts: List<Pair<String, String>>? = null): Map<String, String> {
    val labels = LinkedHashMap<String, String>()
    if (accounts != null) {
        for ((k, l) in accounts) labels[k] = l
        return labels
    }
    for ((k, l) in rooms) if (!k.startsWith("harness:")) labels[k] = l
    return labels
}

/** N-12: the pills with no free D7 spot; every one kept and listed. */
fun blockedPills(placed: List<PlacedLabel>): List<PlacedLabel> = placed.filter { !it.free }
