package com.tether.app.protocol.office

import com.tether.app.protocol.i18n.tr
import java.io.ByteArrayOutputStream
import java.net.URLEncoder

// Port of the URL half of lib/office-view.ts (andpar-ref 83ac0ea5, lines 499-594 and 657-700) and of dashboardViewUrl (lib/dashboard-view.ts:90-101): the
// Office's route state is the web's query string, carried per ViewHistory entry. Pure data, no shell wiring.

/** `URLSearchParams`: ordered pairs, form-urlencoded in and out (a "+" is a space; the output encodes everything but `*-._` and alphanumerics). */
class UrlQuery private constructor(private val pairs: MutableList<Pair<String, String>>) {
    constructor(search: String) : this(parse(search))

    fun has(name: String) = pairs.any { it.first == name }
    fun get(name: String): String? = pairs.firstOrNull { it.first == name }?.second
    fun delete(name: String) { pairs.removeAll { it.first == name } }
    fun set(name: String, value: String) {
        val i = pairs.indexOfFirst { it.first == name }
        if (i < 0) { pairs.add(name to value); return }
        pairs[i] = name to value
        var j = i + 1
        while (j < pairs.size) if (pairs[j].first == name) pairs.removeAt(j) else j++
    }
    fun copy() = UrlQuery(pairs.toMutableList())
    override fun toString() = pairs.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }

    companion object {
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        private fun decode(s: String): String {
            val out = ByteArrayOutputStream()
            val bytes = s.replace('+', ' ').toByteArray(Charsets.UTF_8)
            var i = 0
            while (i < bytes.size) {
                val b = bytes[i].toInt()
                val hi = if (b == '%'.code && i + 2 < bytes.size) Character.digit(bytes[i + 1].toInt().toChar(), 16) else -1
                val lo = if (hi >= 0) Character.digit(bytes[i + 2].toInt().toChar(), 16) else -1
                if (hi >= 0 && lo >= 0) { out.write(hi * 16 + lo); i += 3 } else { out.write(b); i++ }
            }
            return String(out.toByteArray(), Charsets.UTF_8)
        }

        private fun parse(search: String): MutableList<Pair<String, String>> {
            val s = if (search.startsWith("?")) search.substring(1) else search
            val out = ArrayList<Pair<String, String>>()
            for (part in s.split("&")) {
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                out.add(if (eq < 0) decode(part) to "" else decode(part.substring(0, eq)) to decode(part.substring(eq + 1)))
            }
            return out
        }
    }
}

/** `encodeURIComponent`: everything but `A-Za-z0-9-_.!~*'()` is percent-encoded as UTF-8. */
fun encodeUriComponent(s: String): String {
    val sb = StringBuilder()
    for (b in s.toByteArray(Charsets.UTF_8)) {
        val c = (b.toInt() and 0xff).toChar()
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-_.!~*'()") sb.append(c) else sb.append('%').append("%02X".format(b.toInt() and 0xff))
    }
    return sb.toString()
}

data class OfficeEntry(val href: String, val name: String, val label: String)

private val ENTRY_PARAMS = listOf("view", "session", "harness", "from", "zoom", "group", "ws", "fit", "fitBack")
internal fun count(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"

private fun urlOf(search: String, set: List<Pair<String, String>>, pathname: String): String {
    val q = UrlQuery(search)
    for (k in ENTRY_PARAMS) q.delete(k)
    for ((k, v) in set) q.set(k, v)
    return "$pathname?$q"
}

/** V1h: the entry from a FIT ALL page carries `fitBack=1` in place of `fit`. */
private fun fitBackOf(search: String) = if (UrlQuery(search).get("fit") == "all") listOf("fitBack" to "1") else emptyList()

/** V1h: the way back from a harness or workspace view entered from FIT ALL restores `fit=all`. */
private fun fitBackIn(search: String) = if (UrlQuery(search).get("fitBack") == "1") listOf("fit" to "all") else emptyList()

/** lib/dashboard-view.ts:90 for the office view: `view` and `session` dropped, `view=office` set last. */
private fun dashboardOfficeUrl(query: UrlQuery, pathname: String): String {
    val q = query.copy()
    q.delete("view"); q.delete("session")
    q.set("view", "office")
    return "$pathname?$q"
}

/** office-view.ts:518 */
fun officeFitState(search: String, fixedView: Boolean): String? = if (!fixedView && UrlQuery(search).get("fit") == "all") "all" else null

/** office-view.ts:523: `fit=all` on, no `fit` off, every other param kept. */
fun officeFitUrl(search: String, on: Boolean, pathname: String = "/"): String {
    val q = UrlQuery(search)
    if (on) q.set("fit", "all") else q.delete("fit")
    val text = q.toString()
    return if (text.isEmpty()) pathname else "$pathname?$text"
}

/** office-view.ts:532: the harness office entry. */
fun officeEntry(search: String, harness: String, harnessLabel: String, from: String, accounts: Int, pathname: String = "/") = OfficeEntry(
    href = urlOf(search, listOf("view" to "office", "harness" to harness, "from" to from) + fitBackOf(search), pathname),
    name = "Open the $harnessLabel office (${count(accounts, "account")})",
    label = "$harnessLabel office ›",
)

data class OfficeWorkspaceParams(val workspace: Boolean, val ws: String?)

/** office-view.ts:541: `ws` is read with has("ws"), never by truthiness (the Root room is `ws=`). */
fun officeWorkspaceParams(search: String): OfficeWorkspaceParams {
    val q = UrlQuery(search)
    return OfficeWorkspaceParams(q.get("group") == "workspace", if (q.has("ws")) (q.get("ws") ?: "") else null)
}

/** office-view.ts:547: the workspace view entry; [key] null adds no `ws` (the Root room's key is ""). */
fun officeWorkspaceEntry(search: String, workspaces: Int, key: String? = null, pathname: String = "/"): OfficeEntry {
    val base = urlOf(search, listOf("view" to "office", "group" to "workspace") + fitBackOf(search), pathname)
    return OfficeEntry(
        href = if (key == null) base else "$base&ws=${encodeUriComponent(key)}",
        name = "Open the workspace view (${count(workspaces, "workspace")})",
        label = tr("Workspaces"),
    )
}

/** office-view.ts:557 */
fun officeWorkspaceBack(search: String, pathname: String = "/") = urlOf(search, listOf("view" to "office", "from" to "workspaces") + fitBackIn(search), pathname)

/** office-view.ts:562: the current URL plus `from=<room key>` (the plate tap's replace). */
fun officeFromUrl(search: String, from: String, pathname: String = "/"): String {
    val q = UrlQuery(search)
    q.set("from", from)
    return "$pathname?$q"
}

/** office-view.ts:569: `from` is the URL's own, else the harness's first room key. */
fun officeBackHref(search: String, firstKey: String?, pathname: String = "/"): String {
    val from = UrlQuery(search).get("from") ?: firstKey
    val set = ArrayList<Pair<String, String>>()
    set.add("view" to "office")
    if (from != null) set.add("from" to from)
    return urlOf(search, set + fitBackIn(search), pathname)
}

/** office-view.ts:577: the top bar's Office opens the whole office. */
fun officeTopBarHref(search: String, pathname: String = "/"): String {
    val q = UrlQuery(search)
    for (k in listOf("harness", "from", "zoom", "group", "ws", "fit", "fitBack")) q.delete(k)
    return dashboardOfficeUrl(q, pathname)
}

/** office-view.ts:590: nothing to do when the whole office is already open. */
fun officeTopBarIdle(search: String, officeOpen: Boolean): Boolean {
    val q = UrlQuery(search)
    return officeOpen && !q.has("harness") && !q.has("from") && !q.has("zoom") && !q.has("fit") && !q.has("fitBack") && q.get("group") != "workspace" && !q.has("ws")
}

/** office-view.ts:596 */
fun officeEscape(popoverOpen: Boolean, harnessView: Boolean, workspaceView: Boolean = false): String =
    if (popoverOpen) "close" else if (harnessView || workspaceView) "back" else "none"

/** office-view.ts:661: the zoom the URL carries (1, 2 or 3). */
fun officeZoom(search: String, harnessView: Boolean): Int {
    val q = UrlQuery(search)
    if (q.get("fit") == "all" && !harnessView) return 1
    val z = q.get("zoom")
    if (z == "3") return 3
    return if (z == "1" && !harnessView) 1 else 2
}

/** office-view.ts:670: [action] is "in", "out" or "fit". */
fun officeZoomStep(zoom: Int, action: String, harnessView: Boolean): Int {
    val low = if (harnessView) 2 else 1
    fun clamp(n: Int) = if (n >= 3) 3 else if (n <= low) low else 2
    if (action == "in") return clamp(zoom + 1)
    if (action == "out") return clamp(zoom - 1)
    if (harnessView) return clamp(zoom)
    return if (zoom == 1) 2 else 1
}

data class OfficeZoomControls(val outDisabled: Boolean, val inDisabled: Boolean, val fitPressed: Boolean, val fitDisabled: Boolean)

/** office-view.ts:687 */
fun officeZoomControls(zoom: Int, harnessView: Boolean) = OfficeZoomControls(zoom <= (if (harnessView) 2 else 1), zoom >= 3, !harnessView && zoom == 1, harnessView)

/** office-view.ts:692: 2x deletes `zoom` and `fit`, 1x writes `fit=all`, 3x writes `zoom=3`. A zoom is a REPLACE, never a new entry. */
fun officeZoomUrl(search: String, zoom: Int, pathname: String = "/"): String {
    val q = UrlQuery(search)
    q.delete("zoom"); q.delete("fit")
    if (zoom == 1) q.set("fit", "all") else if (zoom == 3) q.set("zoom", "3")
    val text = q.toString()
    return if (text.isEmpty()) pathname else "$pathname?$text"
}

/** office-view.ts:1392 */
fun officeScopeKey(harness: String?, workspaceView: Boolean) = if (workspaceView) "workspace" else if (harness == null) "office" else "harness:$harness"

/** office-view.ts:1397 */
fun officeScrollReset(previousScope: String?, scope: String) = previousScope != null && previousScope != scope

/** office-view.ts:608: the top bar's plain-click rule: a primary-button click with no modifier; any other is left alone. */
fun isPlainClick(button: Int, metaKey: Boolean, ctrlKey: Boolean, shiftKey: Boolean, altKey: Boolean) = button == 0 && !metaKey && !ctrlKey && !shiftKey && !altKey
