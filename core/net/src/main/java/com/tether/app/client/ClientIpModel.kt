package com.tether.app.client

import com.tether.app.protocol.i18n.tr
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * The pure model of the "Confirm how visitors arrive." dialog (web components/client-ip-confirm.tsx:23-80,
 * `surface="dialog"`, phase "ready"), and the one place the Overview question's `set-server-settings`
 * patches are built. Pure: nothing here sends, and [initialChoice] only PRESELECTS (never a silent save, cic:73).
 */
object ClientIpModel {
    /** What the server already knows (the item), not a new fetch (client-ip-items.tsx:55-62). */
    class Detection(val detected: String, val suggestedSource: String?, val candidates: List<String>)

    /** The answer state; [source] is a CHOICES value (never "auto"). [editing]: "No, change it" was pressed. */
    data class Answer(val source: String? = null, val header: String = "", val editing: Boolean = false)

    enum class Variant { Confirm, Found, Nothing, Ambiguous }

    fun detection(askKind: String?, suggestedSource: String?): Detection = Detection(
        detected = if (askKind == "confirm") {
            when (suggestedSource) { "cloudflare" -> "cloudflare"; "none" -> "direct"; else -> "forwarded-for" }
        } else {
            "none-yet"
        },
        suggestedSource = suggestedSource,
        candidates = listOfNotNull(suggestedSource),
    )

    /** cic:46-54 (phase ready). */
    fun variant(detection: Detection, answer: Answer): Variant = when {
        answer.editing -> Variant.Ambiguous
        detection.suggestedSource != null && detection.suggestedSource != "auto" -> Variant.Confirm
        detection.detected == "forwarded-for" || detection.detected == "real-ip" -> Variant.Found
        detection.detected == "unknown" -> Variant.Nothing
        else -> Variant.Ambiguous
    }

    /** cic:56-60. */
    fun answerReady(answer: Answer): Boolean {
        val source = answer.source ?: return false
        return source != "custom" || answer.header.trim().isNotEmpty()
    }

    /** cic:62-64. */
    fun primaryLabel(variant: Variant): String = if (variant == Variant.Confirm) tr("Yes, that's right") else tr("Save")

    /** cic:68-75: the first answer to preselect. */
    fun initialChoice(detection: Detection): String? {
        val suggested = detection.suggestedSource
        if (suggested != null && suggested != "auto") return suggested
        return if (detection.detected == "unknown") "none" else null
    }

    fun initialAnswer(detection: Detection) = Answer(source = initialChoice(detection))

    /** The confirm intro's label (cic:185): the choice's proxy name, "a proxy" for an unlisted source. */
    fun proxyLabel(suggestedSource: String?, choices: List<ClientIpCopy.Choice> = ClientIpCopy.CHOICES): String =
        choices.firstOrNull { it.value == suggestedSource }?.proxyName ?: tr("a proxy")

    /** client-ip-items.tsx:107-112 `save`: the source, the TRIMMED header when custom, and confirmed, in ONE frame. */
    fun savePatch(answer: Answer): JsonObject? {
        val source = answer.source ?: return null
        return buildJsonObject {
            put("clientIpSource", JsonPrimitive(source))
            if (source == "custom") put("clientIpHeader", JsonPrimitive(answer.header.trim()))
            put("clientIpSourceConfirmed", JsonPrimitive(true))
        }
    }

    /** client-ip-items.tsx:150 Skip. */
    fun skipPatch(): JsonObject = buildJsonObject { put("clientIpSourceConfirmed", JsonPrimitive(true)) }
}
