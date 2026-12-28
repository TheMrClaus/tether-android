package com.tether.app.client

import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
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
    val NO_VISITOR_ADDRESS: String get() = tr("Your proxy isn't sending the visitor's address, so limits are shared.")

    /** client-ip-copy.ts:37-38. */
    val TOOLTIP: String get() = tr(
        "Where Tether reads each visitor's address for sign-in limits. A forwarded address is only accepted from a proxy on this machine or network, never from a visitor connecting directly. Applies immediately. TETHER_TRUSTED_PROXY overrides it.")

    /** [proxyName] is the proxy's own name inside a sentence, where [label] names the row. */
    class Choice(val value: String, val label: String, val instruction: String, val proxyName: String = label)

    /** client-ip-copy.ts:15-23: the dialog's rows, in order ("auto" is not a row). */
    val CHOICES: List<Choice> by perLanguage { listOf(
        Choice("cloudflare", "Cloudflare Tunnel", tr("Nothing to do. Cloudflare passes on each visitor's address."), proxyName = "Cloudflare"),
        Choice("traefik", "Traefik", tr("Nothing to do. Traefik passes it on by default.")),
        Choice("caddy", "Caddy", tr("Nothing to do. Caddy passes it on by default.")),
        Choice("nginx", "nginx", tr("Needs one line in your nginx config. It's under Technical details.")),
        Choice("apache", "Apache", tr("Nothing to do when Apache proxies to Tether.")),
        Choice("custom", tr("Something else"), tr("Your proxy must pass on each visitor's address. Name how below.")),
        Choice("none", tr("Nothing — Tether is reached directly"), tr("Nothing to do. Tether sees each visitor itself.")),
    ) }

    class Option(val value: String, val label: String)

    /** client-ip-copy.ts:26-35: Settings' select (none reads "No proxy"). */
    val SETTINGS_OPTIONS: List<Option> by perLanguage { listOf(
        Option("auto", tr("Auto (recommended)")),
        Option("cloudflare", "Cloudflare Tunnel"),
        Option("traefik", "Traefik"),
        Option("caddy", "Caddy"),
        Option("nginx", "nginx"),
        Option("apache", "Apache"),
        Option("custom", tr("Something else")),
        Option("none", tr("No proxy")),
    ) }

    /** client-ip-copy.ts:41-49: the instruction line; the settings surface carries nginx's line inline (backtick = code). */
    fun instruction(source: String?, settings: Boolean = false): String {
        if (settings && source == "nginx") return tr("Needs one line in your nginx config: `{line}`", "line" to NGINX_REAL_IP_LINE)
        return CHOICES.firstOrNull { it.value == source }?.instruction.orEmpty()
    }

    private val SOURCE_LABELS by perLanguage { mapOf(
        "cloudflare" to "Cloudflare", "traefik" to "Traefik", "caddy" to "Caddy", "nginx" to "nginx",
        "apache" to "Apache", "custom" to tr("your proxy"), "none" to tr("direct"),
    ) }

    /** client-ip-copy.ts:52-65. */
    fun sourceLabel(source: String?): String = if (source == "auto") tr("Auto") else SOURCE_LABELS[source] ?: tr("Auto")

    /** client-ip-copy.ts:68-71: the one formatter of the status line and the Settings description. */
    fun formatSignInLimits(perVisitor: Boolean?, label: String?): String = when {
        perVisitor == null -> tr("checking…")
        perVisitor && !label.isNullOrEmpty() -> tr("per visitor ({label})", "label" to label)
        perVisitor -> tr("per visitor")
        else -> tr("shared by all visitors")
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
        "cloudflare" -> tr("Point the tunnel straight at Tether so nothing in between replaces Cloudflare's address field.")
        "nginx" -> tr("Add `{line}` to the block that proxies Tether, then reload nginx.", "line" to NGINX_REAL_IP_LINE)
        "traefik", "caddy", "apache" -> tr("Check that nothing in your proxy config strips the forwarded address.")
        "custom" -> tr("Make your proxy add the header you named, set to the visitor's address.")
        "override" -> tr("Check that the proxy named by TETHER_TRUSTED_PROXY adds the visitor's address.")
        else -> tr("Pick your proxy under Client IP source.")
    }

    /** client-ip-copy.ts:117-128: the header(s) each choice reads, for the technical details only. */
    fun preferredHeaders(source: String?, header: String): String = when (source) {
        "cloudflare" -> "CF-Connecting-IP"
        "traefik" -> tr("X-Forwarded-For (right-most), then X-Real-IP")
        "caddy", "apache" -> tr("X-Forwarded-For (right-most)")
        "nginx" -> tr("X-Real-IP, then X-Forwarded-For")
        "custom" -> header.ifEmpty { tr("(name the header)") }
        "none" -> tr("none — the connecting address is the visitor")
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
