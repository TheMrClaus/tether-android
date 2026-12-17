package com.tether.app.ui.prefs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull

/**
 * PK-4: what this phone remembers about the "add a passkey" offer for one server origin, the web's
 * lib/passkey-offer.ts `OfferState` plus the app's [quiet] mark.
 *
 * - [hasPasskey]: this phone holds a passkey for the server (added from the offer, or the
 *   authenticator said it already holds one, or a passkey sign-in here).
 * - [dontAsk]: "Don't ask again".
 * - [snoozedUntil]: "Not now" (or a closed prompt) until this time, epoch milliseconds.
 * - [quiet]: Credential Manager failed once for this server (on a self-hosted host Google cannot
 *   reach, its assetlinks check fails every time), so the offer is not made again.
 */
data class PasskeyOfferState(
    val hasPasskey: Boolean = false,
    val dontAsk: Boolean = false,
    val snoozedUntil: Long = 0L,
    val quiet: Boolean = false,
) {
    internal fun toJson(): JsonObject = buildJsonObject {
        if (hasPasskey) put("hasPasskey", JsonPrimitive(true))
        if (dontAsk) put("dontAsk", JsonPrimitive(true))
        if (snoozedUntil > 0L) put("snoozedUntil", JsonPrimitive(snoozedUntil))
        if (quiet) put("quiet", JsonPrimitive(true))
    }

    internal companion object {
        /** `{ origin: state }`, fail-soft: unreadable JSON is no record, an unreadable field its default. */
        fun allFromJson(value: String?): Map<String, PasskeyOfferState> {
            val root = value?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() } as? JsonObject ?: return emptyMap()
            return root.mapNotNull { (origin, v) ->
                val o = v as? JsonObject ?: return@mapNotNull null
                fun flag(name: String) = (o[name] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
                val snoozed = (o["snoozedUntil"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: 0L
                origin to PasskeyOfferState(flag("hasPasskey"), flag("dontAsk"), snoozed.coerceAtLeast(0L), flag("quiet"))
            }.toMap()
        }

        fun allToJson(all: Map<String, PasskeyOfferState>): String =
            buildJsonObject { for ((origin, state) in all) put(origin, state.toJson()) }.toString()
    }
}

/** PK-4: where the offer's per-origin state lives ([UiPrefs] in the app, a map in tests). */
interface PasskeyOfferStore {
    suspend fun passkeyOffer(origin: String): PasskeyOfferState

    suspend fun setPasskeyOffer(origin: String, state: PasskeyOfferState)
}
