package com.tether.app.client

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * The plain-language copy for "how do visitors reach Tether?", one source for the Overview question
 * and its dialog, Settings > Client IP source and the sign-in status line (web
 * components/client-ip-copy.ts, whole file), so the surfaces cannot drift. Pure; no header name is
 * drawn except in the technical details.
 */
object ClientIpCopy {
    /** client-ip-copy.ts:7. */
    val HEADER_SUGGESTIONS: List<String> = listOf("X-Forwarded-For", "X-Real-IP", "CF-Connecting-IP")

    /** The field placeholder: the first suggestion (client-ip-confirm.tsx:264, settings-dialog.tsx:376). */
    val HEADER_PLACEHOLDER: String get() = HEADER_SUGGESTIONS.first()

    /** client-ip-copy.ts:9. */
    const val NGINX_REAL_IP_LINE = "proxy_set_header X-Real-IP \$remote_addr;"

    /** client-ip-copy.ts:94. */
    const val NO_VISITOR_ADDRESS = "Your proxy isn't sending the visitor's address, so limits are shared."

    /** client-ip-copy.ts:37-38. */
    const val TOOLTIP =
        "Where Tether reads each visitor's address for sign-in limits. A forwarded address is only accepted from a proxy on this machine or network, never from a visitor connecting directly. Applies immediately. TETHER_TRUSTED_PROXY overrides it."

    /** [proxyName] is the proxy's own name inside a sentence, where [label] names the row. */
    class Choice(val value: String, val label: String, val instruction: String, val proxyName: String = label)

    /** client-ip-copy.ts:15-23: the dialog's rows, in order ("auto" is not a row). */
    val CHOICES: List<Choice> = listOf(
        Choice("cloudflare", "Cloudflare Tunnel", "Nothing to do. Cloudflare passes on each visitor's address.", proxyName = "Cloudflare"),
        Choice("traefik", "Traefik", "Nothing to do. Traefik passes it on by default."),
        Choice("caddy", "Caddy", "Nothing to do. Caddy passes it on by default."),
        Choice("nginx", "nginx", "Needs one line in your nginx config. It's under Technical details."),
        Choice("apache", "Apache", "Nothing to do when Apache proxies to Tether."),
        Choice("custom", "Something else", "Your proxy must pass on each visitor's address. Name how below."),
        Choice("none", "Nothing — Tether is reached directly", "Nothing to do. Tether sees each visitor itself."),
    )

    class Option(val value: String, val label: String)

    /** client-ip-copy.ts:26-35: Settings' select (none reads "No proxy"). */
    val SETTINGS_OPTIONS: List<Option> = listOf(
        Option("auto", "Auto (recommended)"),
        Option("cloudflare", "Cloudflare Tunnel"),
        Option("traefik", "Traefik"),
        Option("caddy", "Caddy"),
        Option("nginx", "nginx"),
        Option("apache", "Apache"),
        Option("custom", "Something else"),
        Option("none", "No proxy"),
    )

    /** client-ip-copy.ts:41-49: the instruction line; the settings surface carries nginx's line inline (backtick = code). */
    fun instruction(source: String?, settings: Boolean = false): String {
        if (settings && source == "nginx") return "Needs one line in your nginx config: `$NGINX_REAL_IP_LINE`"
        return CHOICES.firstOrNull { it.value == source }?.instruction.orEmpty()
    }

    private val SOURCE_LABELS = mapOf(
        "cloudflare" to "Cloudflare", "traefik" to "Traefik", "caddy" to "Caddy", "nginx" to "nginx",
        "apache" to "Apache", "custom" to "your proxy", "none" to "direct",
    )

    /** client-ip-copy.ts:52-65. */
    fun sourceLabel(source: String?): String = if (source == "auto") "Auto" else SOURCE_LABELS[source] ?: "Auto"

    /** client-ip-copy.ts:68-71: the one formatter of the status line and the Settings description. */
    fun formatSignInLimits(perVisitor: Boolean?, label: String?): String = when {
        perVisitor == null -> "checking…"
        perVisitor -> "per visitor" + (if (!label.isNullOrEmpty()) " ($label)" else "")
        else -> "shared by all visitors"
    }

    private val LEAD = Regex("^Sign-in limits:\\s*", RegexOption.IGNORE_CASE)

    /** client-ip-copy.ts:74-80. */
    fun signInLimitsFromStatus(status: ClientIpStatus?): String {
        if (status == null) return formatSignInLimits(null, null)
        val text = status.statusText.replace(LEAD, "").replace("(proxy)", "(your proxy)")
        return text.ifEmpty { formatSignInLimits(status.perVisitor, status.label) }
    }

    /** client-ip-copy.ts:97-114: the fix line per chosen option ([mode] is `ClientIpStatus.mode`; backtick = code). */
    fun fix(mode: String?): String = when (mode) {
        "cloudflare" -> "Point the tunnel straight at Tether so nothing in between replaces Cloudflare's address field."
        "nginx" -> "Add `$NGINX_REAL_IP_LINE` to the block that proxies Tether, then reload nginx."
        "traefik", "caddy", "apache" -> "Check that nothing in your proxy config strips the forwarded address."
        "custom" -> "Make your proxy add the header you named, set to the visitor's address."
        "override" -> "Check that the proxy named by TETHER_TRUSTED_PROXY adds the visitor's address."
        else -> "Pick your proxy under Client IP source."
    }

    /** client-ip-copy.ts:117-128: the header(s) each choice reads, for the technical details only. */
    fun preferredHeaders(source: String?, header: String): String = when (source) {
        "cloudflare" -> "CF-Connecting-IP"
        "traefik" -> "X-Forwarded-For (right-most), then X-Real-IP"
        "caddy", "apache" -> "X-Forwarded-For (right-most)"
        "nginx" -> "X-Real-IP, then X-Forwarded-For"
        "custom" -> header.ifEmpty { "(name the header)" }
        "none" -> "none — the connecting address is the visitor"
        else -> ""
    }

    /** One run of a line with backtick spans: [code] runs are drawn as code (client-ip-confirm.tsx:83-89: odd parts of a split on the backtick). */
    class Span(val text: String, val code: Boolean)

    fun spans(text: String): List<Span> =
        text.split("`").mapIndexed { i, part -> Span(part, code = i % 2 == 1) }.filter { it.text.isNotEmpty() }
}

/**
 * The server's live sign-in-limits status (`server-settings.settings.clientIpStatus`, uss.ts:224-229
 * keeps it only when `statusText` and `mode` are strings). Read-only: it is never written back.
 */
class ClientIpStatus(
    val mode: String,
    val statusText: String,
    val perVisitor: Boolean?,
    val label: String?,
    val warning: String?,
    /** `override`: TETHER_TRUSTED_PROXY pins the source. */
    val override: Boolean = false,
    /** `warningSince` (ms), when the server sent it. */
    val warningSince: Long? = null,
) {
    /** The warning this status carries (`no_visitor_address`). */
    val noVisitorAddress: Boolean get() = warning == WARNING_NO_VISITOR_ADDRESS

    companion object {
        const val WARNING_NO_VISITOR_ADDRESS = "no_visitor_address"

        /** Tolerant decode: null unless the element is an object with string `mode` and `statusText`. */
        fun decode(element: JsonElement?): ClientIpStatus? {
            val o = element as? JsonObject ?: return null
            val mode = (o["mode"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
            val text = (o["statusText"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
            fun str(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            fun bool(key: String) = (o[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
            return ClientIpStatus(
                mode = mode,
                statusText = text,
                perVisitor = bool("perVisitor"),
                label = str("label"),
                warning = str("warning"),
                override = bool("override") == true,
                warningSince = (o["warningSince"] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toDoubleOrNull()?.toLong(),
            )
        }
    }
}
