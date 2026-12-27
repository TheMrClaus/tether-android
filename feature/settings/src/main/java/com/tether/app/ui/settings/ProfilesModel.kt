package com.tether.app.ui.settings

import com.tether.app.client.LabelText
import com.tether.app.client.Profile
import com.tether.app.client.ProfileEdit
import com.tether.app.client.ProfileLimits
import com.tether.app.client.ProvidersList
import com.tether.app.client.ProvidersPatch
import com.tether.app.client.ProvidersWrite
import com.tether.app.client.ProvidersBuild
import com.tether.app.client.ProvidersWriteStatus
import com.tether.app.client.ProvidersRefusal
import com.tether.app.protocol.i18n.tr

/**
 * ta-q6p: where the Custom providers editor sends its writes. The app's is the client
 * ([com.tether.app.client.TetherClient.setProviders]), which sends a write only on a socket opened
 * for [origin]; ta-coik.17 r2: one write at a time, an edit made meanwhile queued and sent once the
 * last is answered ([com.tether.app.client.ProvidersOutbox]). Null: sent or queued.
 */
interface ProvidersWriter {
    fun setProviders(write: ProvidersWrite, origin: String): ProvidersRefusal?

    /**
     * r4: what became of the last write (the client's own in-flight guard, the one source of
     * truth: waiting, overdue, saved or not saved).
     */
    fun status(): ProvidersWriteStatus = ProvidersWriteStatus.Idle

    /** No client (previews, a signed-out frame): nothing is ever sent. */
    object None : ProvidersWriter {
        override fun setProviders(write: ProvidersWrite, origin: String) = ProvidersRefusal.NotConnected
    }
}

/** ta-q6p r2: what became of an editor action. */
sealed interface ProvidersSend {
    data object Sent : ProvidersSend
    data object NoChange : ProvidersSend
    data class Refused(val reason: ProvidersRefusal) : ProvidersSend
}

/**
 * ta-q6p: what the Custom providers editor draws and where its writes go, for ONE server
 * ([origin]). [list] is the last `providers` frame (null until the server replies). Nothing here
 * is persisted; the env values it holds live in the client's last frame, which the client drops on
 * a server switch, a sign-out and an auth-required state, and the editor draws nothing without an
 * [origin].
 *
 * Every write is built when it is sent, from [latest]: the client's NEWEST list ([fresh]), not the
 * composed one (which may be a frame behind), so an edit made while another client's broadcast
 * landed applies to that broadcast and never undoes it. ta-coik.17 r2: a write while the last one
 * still waits for its answer is queued by the client (shown at once in its list, sent after), never
 * refused ([ProvidersWriter.status] says what became of the last one).
 */
data class ProvidersBinding(
    val list: ProvidersList?,
    val origin: String?,
    val writer: ProvidersWriter = ProvidersWriter.None,
    /** The client's newest list, read when a write is built. Null: [list] is the newest (tests, previews). */
    val fresh: (() -> ProvidersList?)? = null,
) {
    /** The newest list of this binding's server, or null without one. */
    fun latest(): ProvidersList? = if (origin == null) null else fresh?.invoke() ?: list

    /** A plain edit, applied to the newest list and sent to this binding's server. */
    fun send(edit: ProfileEdit): ProvidersSend {
        val newest = latest()
        return deliver(ProvidersPatch.build(newest, edit), newest)
    }

    private fun deliver(build: ProvidersBuild, newest: ProvidersList?): ProvidersSend {
        val o = origin ?: return ProvidersSend.Refused(ProvidersRefusal.NotConnected)
        val write = when (build) {
            is ProvidersBuild.Ready -> build.write
            ProvidersBuild.NoChange -> return ProvidersSend.NoChange
            is ProvidersBuild.Refused -> return ProvidersSend.Refused(build.reason)
        }
        ProvidersPatch.refusal(write, newest)?.let { return ProvidersSend.Refused(it) }
        writer.setProviders(write, o)?.let { return ProvidersSend.Refused(it) }
        return ProvidersSend.Sent
    }

    companion object {
        val None = ProvidersBinding(null, null)
    }
}

/** The Custom providers section (settings-dialog.tsx 887c222 :621-1000 `ProfilesEditor`), the web's words verbatim. */
object ProfileRows {
    val TITLE: String get() = tr("Custom profiles")

    // :640 the caption, with its code spans.
    val CAPTION_1: String get() = tr("Declarative profiles extending the built-in engines — different credentials, binaries, or (later) model lists and tool allowlists per profile. Every entry needs an ")
    val CAPTION_2: String get() = tr(" (lowercase, hyphens), an ")
    val CAPTION_3: String get() = tr(" engine, and a label. ")
    val CAPTION_4: String get() = tr(" values are stored in plaintext in ")
    val CAPTION_5: String get() = tr(" (0600); prefer a dedicated home dir for credential isolation where the CLI reads its own config. Changes apply to future launches.")

    val EMPTY: String get() = tr("No custom profiles configured. Sessions use the built-in engine setup.")
    val ADD: String get() = tr("Add custom profile")
    val REMOVE: String get() = tr("Remove profile")
    val CONFIRM_REMOVE: String get() = tr("Confirm remove")

    /** settings-dialog.tsx:993: the key's label; the visible label is the accessible name (the web has no aria-label). */
    fun removeLabel(armed: Boolean): String = if (armed) CONFIRM_REMOVE else REMOVE

    /** sd.tsx:458, :825-826: the retired Reasonix engine is offered only to a profile that already extends it. */
    fun extendsChoices(current: String): List<String> = ProfileLimits.EXTENDS.filter { it != "reasonix" || it == current }
    val LOADING: String get() = tr("Loading the custom providers…")

    val LABEL: String get() = tr("Profile name")
    val LABEL_CAPTION: String get() = tr("Display name in engine and session choices")
    val ID: String get() = tr("Profile ID")
    val ID_CAPTION: String get() = tr("Stable registry key used by sessions and routes")
    val EXTENDS: String get() = tr("Engine")
    val EXTENDS_CAPTION: String get() = tr("Which built-in engine this profile runs on")
    val COMMAND: String get() = tr("Command and arguments")
    val COMMAND_CAPTION: String get() = tr("Binary + arguments (space-separated), e.g. {example}. Claude uses the SDK-bundled CLI path — no command.")
    const val COMMAND_EXAMPLE = "gemini --acp"
    val HOME: String get() = tr("Home directory")
    val HOME_ACP: String get() = tr("Required — the profile's dedicated credential home")
    val HOME_OPTIONAL: String get() = tr("Optional — defaults to the engine's dedicated home")
    const val HOME_PLACEHOLDER = "/path/to/home"
    val ENV: String get() = tr("Environment variable name/value")
    val ENV_CAPTION: String get() = tr("Key/value overrides applied to the child environment (stored in plaintext in providers.json; prefer a dedicated home for credentials)")
    const val ENV_NAME_PLACEHOLDER = "NAME"
    val ENV_VALUE_PLACEHOLDER: String get() = tr("value")
    val ENV_NAME: String get() = tr("Environment variable name")
    val ENV_NEW_NAME: String get() = tr("New environment variable name")
    val ENV_NEW_VALUE: String get() = tr("New environment variable value")
    val ADD_ENV: String get() = tr("Add")
    val DROP_ENV: String get() = tr("Removed environment prefixes")
    val DROP_ENV_CAPTION: String get() = tr("Comma-separated variable-name prefixes removed from the inherited environment (e.g. {example} strips your shell's ANTHROPIC_API_KEY)")
    const val DROP_ENV_EXAMPLE = "ANTHROPIC"
    val TOOLS: String get() = tr("Blocked tools")
    val TOOLS_PLACEHOLDER: String get() = tr("WebSearch, Task")
    val ORDER: String get() = tr("Sort order")
    val ORDER_CAPTION: String get() = tr("New-session picker sorts ascending; empty sorts last")
    val VERIFIED: String get() = tr("Verified through version")
    val VERIFIED_CAPTION: String get() = tr("Approval-gate watermark — the build {command} last passed at")
    const val VERIFIED_CAPTION_CODE = "npm run gate:profile-approval"
    const val VERIFIED_PLACEHOLDER = "0.43.0"
    val MODELS: String get() = tr("Models")
    val MODELS_CAPTION: String get() = tr("Replaces the engine's live-discovered list entirely for this profile. Empty = inherit live discovery + legacy catalog.")
    val ADDITIONAL: String get() = tr("Additional models")
    val ADDITIONAL_CAPTION: String get() = tr("Merges with the live list by id — a matching id relabels the discovered model, a new id appends. Empty = no merge.")
    val MODEL_ID: String get() = tr("Model id")
    val MODEL_LABEL_PLACEHOLDER: String get() = tr("Display name (defaults to the id)")
    val MODEL_NEW_LABEL: String get() = tr("Display name for the new model")
    val MODEL_DISCARD: String get() = tr("Discard the new model row")
    val MODEL_NEW_DEFAULT: String get() = tr("New model is default (name the row first)")
    val DEFAULT: String get() = tr("Default")
    val ADD_MODEL: String get() = tr("Add model")

    /** :794 the disallowed tools' caption, by engine. */
    fun toolsCaption(extends: String) =
        if (extends == "claude") {
            tr("Comma-separated tool names denied before you are asked. UX policy, not a sandbox — the model could still act via another tool or path.")
        } else {
            tr("Comma-separated tool names denied before you are asked. Not yet supported on this engine — the field is disabled for {extends} profiles.", "extends" to extends)
        }

    /** The card's name (:651 `profile.label || profile.id`), by the label rule. */
    fun name(p: Profile): String = LabelText.label(p.label.ifEmpty { p.id }).ifEmpty { LabelText.visibleValue(p.id) }

    /** A field's accessible name (the web's `aria-label`, `${profile.id} label`). */
    fun field(p: Profile, what: String) = "${LabelText.visibleValue(p.id)} $what"

    fun switchLabel(p: Profile) = tr("Enable {name}", "name" to name(p))
    fun valueLabel(key: String) = tr("Value for {visibleValue}", "visibleValue" to LabelText.visibleValue(key))
    fun removeLabel(what: String) = tr("Remove {what}", "what" to LabelText.visibleValue(what))
    fun defaultLabel(rowId: String) = tr("{visibleValue} is default", "visibleValue" to LabelText.visibleValue(rowId))
    fun labelFor(rowId: String) = tr("Label for {visibleValue}", "visibleValue" to LabelText.visibleValue(rowId))

    /** `.provider-glyph`'s letter (:645). */
    fun glyph(extends: String) = extends.take(1).uppercase()

    /** A command row's field text (:708): the parts joined by a space. */
    fun commandText(p: Profile) = (p.command ?: emptyList()).joinToString(" ")

    // ---- r2 (security F4): refused writes are never silent --------------------------------------

    val NOT_SAVED_CHANGED: String get() = tr("Not saved: the list changed. Try again.")
    val NOT_SAVED_OFFLINE: String get() = tr("Not saved: not connected to the server. Try again.")
    val UNCONFIRMED: String get() = tr("The server hasn't confirmed the last change. Check the list before you edit again.")
    val LAST_NOT_SAVED: String get() = tr("The last change wasn't saved: the server didn't take it. Check the list and try again.")

    fun notSaved(reason: ProvidersRefusal): String = when (reason) {
        ProvidersRefusal.NotConnected -> NOT_SAVED_OFFLINE
        ProvidersRefusal.NoList, ProvidersRefusal.Gone -> NOT_SAVED_CHANGED
    }

    /** A field's outcome for an editor action. */
    fun outcome(send: ProvidersSend): CommitOutcome = when (send) {
        ProvidersSend.Sent -> CommitOutcome.Sent
        ProvidersSend.NoChange -> CommitOutcome.Nothing
        is ProvidersSend.Refused -> CommitOutcome.Refused(notSaved(send.reason))
    }
}
