package com.tether.app.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tether.app.client.CredentialManagerPasskeys
import com.tether.app.client.TetherClient
import com.tether.app.client.serverOrigin
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tether.app.client.DeviceSecuritySource
import com.tether.app.client.PasskeyAuthenticator
import com.tether.app.client.PasskeyOfferInput
import com.tether.app.client.PasskeyOfferRules
import com.tether.app.client.PasskeyRegistered
import com.tether.app.client.PasskeyRegistration
import com.tether.app.client.SecurityResult
import com.tether.app.client.SignInMethod
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherDialog
import com.tether.app.ui.components.TetherDialogSurface
import com.tether.app.ui.components.TetherDialogText
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.prefs.PasskeyOfferStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ─────────────────────────────────────────────────────────────────────────────
// PK-4: after a password sign-in, offer to add a passkey on this phone (the web's PK-1 offer,
// lib/passkey-offer.ts). A feature, never a gate: the console is already open behind it, and any
// choice (Add, Not now, Don't ask again, Back) only closes it. Owner rulings: an explicit offer only,
// never a passkey created without asking (C4 = A). The app's own mark: after one Credential Manager
// failure for a server (on a self-hosted host Google cannot reach, the assetlinks check fails every
// time) the offer is never made again for that server. Never after a pairing or a passkey sign-in.
// ─────────────────────────────────────────────────────────────────────────────

object PasskeyOfferCopy {
    val TITLE: String get() = tr("Add a passkey?")
    val BODY: String get() = tr("Next time, sign in to this console with your phone's screen lock instead of the password.")
    val ADD: String get() = tr("Add passkey")
    val ADDING: String get() = tr("Waiting for your passkey…")
    val NOT_NOW: String get() = tr("Not now")
    val DONT_ASK: String get() = tr("Don't ask again")
    val CLOSE: String get() = tr("Close")
    val ADDED: String get() = tr("Passkey added. Next time, continue with your passkey.")
    val ALREADY: String get() = tr("This phone already has a passkey for this console.")
    val FAILED: String get() = tr("This phone could not create a passkey for this console, so Tether will not offer it again here. " +
        "You can still add one in Settings.")
    val ORPHANED: String get() = tr("The passkey was created on this phone but not saved on the server; you can remove it from your passkey manager.")
    val SERVER_FAILED: String get() = tr("The passkey could not be added. You can add one later in Settings.")
    const val DEFAULT_LABEL = "Passkey"
}

object PasskeyOfferTags {
    const val Panel = "passkey-offer"
    const val Add = "passkey-offer-add"
    const val NotNow = "passkey-offer-not-now"
    const val DontAsk = "passkey-offer-dont-ask"
    const val Close = "passkey-offer-close"
    const val Line = "passkey-offer-line"
    const val Title = "passkey-offer-title"
}

/** What the offer shows: the question ([line] null), the ceremony running ([busy]), or how it ended ([line]). */
data class PasskeyOfferPanel(val busy: Boolean = false, val line: String? = null, val error: Boolean = false)

/**
 * The offer's state and actions. [consider] runs once per sign-in (the host keys it on the client's
 * [com.tether.app.client.TetherClient.signInMethod] and server); every answer is written to [store] per
 * origin before the panel changes, so a process death never brings back an answered offer.
 */
class PasskeyOfferModel(
    private val source: DeviceSecuritySource,
    authenticator: PasskeyAuthenticator,
    private val store: PasskeyOfferStore,
    private val scope: CoroutineScope,
    private val label: String = PasskeyOfferCopy.DEFAULT_LABEL,
    private val now: () -> Long = System::currentTimeMillis,
) {
    var panel by mutableStateOf<PasskeyOfferPanel?>(null)
        private set

    /**
     * This activity's Credential Manager: the host sets it again after a rotation (the model outlives the
     * activity, [PasskeyOfferHolder]); a ceremony already running keeps the one it started with.
     */
    var authenticator: PasskeyAuthenticator = authenticator
        internal set

    /** The origin the panel on screen is for. */
    private var origin: String? = null

    /**
     * A sign-in in force ([method], to [origin]): show the offer when [PasskeyOfferRules.shouldOffer] says
     * so. A passkey sign-in marks this phone as holding one (the web's rule). No server call is made unless
     * the method, the phone and the stored state already allow an offer.
     */
    suspend fun consider(method: SignInMethod?, origin: String?) {
        // r3 (security Low 1): only the question closes when the sign-in changes. A ceremony running and
        // the line it ended on are about this phone, not the sign-in: an Orphaned passkey is always reported.
        val asking = panel?.let { !it.busy && it.line == null } ?: false
        if (asking && (method != SignInMethod.Password || this.origin != origin)) close()
        if (panel != null) return
        if (method == SignInMethod.Passkey && origin != null) {
            val state = store.passkeyOffer(origin)
            if (!state.hasPasskey) store.setPasskeyOffer(origin, state.copy(hasPasskey = true))
            return
        }
        if (!PasskeyOfferRules.mayAsk(method, origin, authenticator.available) || origin == null) return
        if (!PasskeyOfferRules.stateAllows(store.passkeyOffer(origin), now())) return
        val view = source.passkeys(origin) as? SecurityResult.Ok ?: return
        if (view.origin != origin) return
        val input = PasskeyOfferInput(method, origin, authenticator.available, view.value.passkeysUsable, view.value.passkeys.size, now())
        if (!PasskeyOfferRules.shouldOffer(input, store.passkeyOffer(origin))) return
        this.origin = origin
        panel = PasskeyOfferPanel()
    }

    /**
     * "Add passkey": the ceremony, then the state for its outcome, then the line (a closed prompt just
     * closes). r3 (security Low 2): [scope] outlives a rotation ([PasskeyOfferHolder]), and once the
     * ceremony has an outcome its state is written even if that scope is cancelled meanwhile.
     */
    fun add() {
        val o = origin ?: return
        val shown = panel ?: return
        if (shown.busy || shown.line != null) return
        panel = shown.copy(busy = true)
        val passkeys = authenticator
        scope.launch {
            val outcome = try {
                PasskeyRegistration.register(source, passkeys, o, label, current = { r -> r.origin == null || r.origin == o }, addedFrom = com.tether.app.client.PASSKEY_SOURCE_SIGNIN_OFFER)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PasskeyRegistered.Failed
            }
            withContext(NonCancellable) {
                store.setPasskeyOffer(o, PasskeyOfferRules.after(store.passkeyOffer(o), outcome, now()))
            }
            if (origin != o) return@launch
            panel = when (outcome) {
                is PasskeyRegistered.Added -> PasskeyOfferPanel(line = PasskeyOfferCopy.ADDED)
                PasskeyRegistered.Duplicate -> PasskeyOfferPanel(line = PasskeyOfferCopy.ALREADY)
                PasskeyRegistered.Dismissed, PasskeyRegistered.Stale -> null
                is PasskeyRegistered.OptionsRefused -> PasskeyOfferPanel(line = PasskeyOfferCopy.SERVER_FAILED, error = true)
                is PasskeyRegistered.Orphaned -> PasskeyOfferPanel(line = PasskeyOfferCopy.ORPHANED, error = true)
                PasskeyRegistered.Unsupported, PasskeyRegistered.Failed, PasskeyRegistered.WrongRelyingParty ->
                    PasskeyOfferPanel(line = PasskeyOfferCopy.FAILED, error = true)
            }
            if (panel == null) origin = null
        }
    }

    /** "Not now" (and Back, or a tap outside, on the question): ask again after 30 days. */
    fun notNow() = answer { state -> state.copy(snoozedUntil = now() + PasskeyOfferRules.SNOOZE_MS) }

    /** "Don't ask again" on this phone for this server. */
    fun dontAsk() = answer { state -> state.copy(dontAsk = true) }

    /** Closes the panel; on the question this is "Not now", after an outcome the state is already written. */
    fun dismiss() {
        val shown = panel ?: return
        if (shown.busy) return
        if (shown.line == null) notNow() else close()
    }

    private fun answer(change: (com.tether.app.ui.prefs.PasskeyOfferState) -> com.tether.app.ui.prefs.PasskeyOfferState) {
        val o = origin ?: return
        val shown = panel ?: return
        if (shown.busy || shown.line != null) return
        close()
        scope.launch { store.setPasskeyOffer(o, change(store.passkeyOffer(o))) }
    }

    private fun close() {
        panel = null
        origin = null
    }
}

/**
 * The offer over the console, for the host's shell: one model per client, [PasskeyOfferModel.consider]
 * on every change of the sign-in in force. [passkeys] null = this activity's Credential Manager.
 */
@Composable
fun PasskeyOfferHost(client: TetherClient, store: PasskeyOfferStore, passkeys: PasskeyAuthenticator? = null) {
    val context = LocalContext.current
    val authenticator = passkeys ?: remember(context) {
        val activity = context.findActivity()
        CredentialManagerPasskeys { activity }
    }
    val label = remember { Build.MODEL?.takeIf { it.isNotBlank() } ?: PasskeyOfferCopy.DEFAULT_LABEL }
    // r3 (security Low 2): the model and its ceremony live in a ViewModel, so a rotation neither cancels
    // the ceremony nor loses its outcome or the panel; only the Credential Manager is this activity's.
    val holder: PasskeyOfferHolder = viewModel()
    val model = holder.model(client, store, label)
    model.authenticator = authenticator
    val method by client.signInMethod.collectAsStateWithLifecycle()
    val serverUrl by client.serverUrl.collectAsStateWithLifecycle()
    val origin = serverOrigin(serverUrl)
    LaunchedEffect(model, method, origin) { model.consider(method, origin) }
    PasskeyOfferDialog(model)
}

/**
 * The offer's [PasskeyOfferModel] for this activity, kept across a rotation; its ceremonies run in
 * [viewModelScope]. One client per process, so the first one the host passes stays.
 */
class PasskeyOfferHolder : ViewModel() {
    private var model: PasskeyOfferModel? = null

    fun model(client: TetherClient, store: PasskeyOfferStore, label: String): PasskeyOfferModel =
        model ?: PasskeyOfferModel(client.deviceSecurity, PasskeyAuthenticator.None, store, viewModelScope, label).also { model = it }
}

/** The offer as a modal over the console. */
@Composable
fun PasskeyOfferDialog(model: PasskeyOfferModel) {
    val panel = model.panel ?: return
    // s3j7-1 (the web's tth-s3j7): the question opens with focus on its title, never on "Add passkey", so the
    // password's Enter (held or repeated on a hardware keyboard) cannot press it and open a passkey prompt the
    // operator did not ask for. The keys are one Tab away.
    val titleFocus = remember { FocusRequester() }
    TetherDialog(
        onDismiss = model::dismiss,
        title = PasskeyOfferCopy.TITLE,
        titleModifier = Modifier.testTag(PasskeyOfferTags.Title).focusRequester(titleFocus).focusable(),
    ) {
        val asking = panel.line == null
        LaunchedEffect(asking) { if (asking) titleFocus.requestFocus() }
        PasskeyOfferBody(panel, onAdd = model::add, onNotNow = model::notNow, onDontAsk = model::dontAsk, onClose = model::dismiss)
    }
}

/** The offer's card on its own (the screenshot draws this; [PasskeyOfferDialog] hosts the same body). */
@Composable
fun PasskeyOfferCard(panel: PasskeyOfferPanel, modifier: Modifier = Modifier) {
    TetherDialogSurface(modifier = modifier, title = PasskeyOfferCopy.TITLE) {
        PasskeyOfferBody(panel, onAdd = {}, onNotNow = {}, onDontAsk = {}, onClose = {})
    }
}

@Composable
private fun PasskeyOfferBody(
    panel: PasskeyOfferPanel,
    onAdd: () -> Unit,
    onNotNow: () -> Unit,
    onDontAsk: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.testTag(PasskeyOfferTags.Panel)) {
        val line = panel.line
        if (line == null) {
            TetherDialogText(PasskeyOfferCopy.BODY)
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TetherKey(
                    onClick = onAdd,
                    modifier = Modifier.fillMaxWidth().testTag(PasskeyOfferTags.Add),
                    classes = KeyClasses.ButtonPrimary,
                    label = if (panel.busy) PasskeyOfferCopy.ADDING else PasskeyOfferCopy.ADD,
                    enabled = !panel.busy,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TetherKey(
                        onClick = onNotNow,
                        modifier = Modifier.weight(1f).testTag(PasskeyOfferTags.NotNow),
                        classes = KeyClasses.ButtonSecondary,
                        label = PasskeyOfferCopy.NOT_NOW,
                        enabled = !panel.busy,
                    )
                    TetherKey(
                        onClick = onDontAsk,
                        modifier = Modifier.weight(1f).testTag(PasskeyOfferTags.DontAsk),
                        classes = KeyClasses.ButtonSecondary,
                        label = PasskeyOfferCopy.DONT_ASK,
                        enabled = !panel.busy,
                    )
                }
            }
        } else {
            TetherDialogText(line, Modifier.testTag(PasskeyOfferTags.Line).semantics { liveRegion = LiveRegionMode.Polite })
            TetherKey(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag(PasskeyOfferTags.Close),
                classes = KeyClasses.ButtonSecondary,
                label = PasskeyOfferCopy.CLOSE,
            )
        }
    }
}
