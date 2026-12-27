package com.tether.app.ui.settings

import kotlin.math.roundToInt
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.client.PairedDevice
import com.tether.app.client.Passkey
import com.tether.app.client.SecuritySession
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherDialog
import com.tether.app.ui.components.TetherDialogText
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.util.elapsedLabel
import com.tether.app.ui.util.relativeTime
import kotlinx.coroutines.delay
import androidx.compose.runtime.saveable.rememberSaveable

/** Tags of the Devices panel's parts (below Notifications). */
object DevicesTags {
    const val Passkeys = "devices-passkeys"
    const val Sessions = "devices-sessions"
    const val Paired = "devices-paired"
    fun ownerNote(area: DevicesArea) = "devices-owner-note:${area.name}"
    fun checkAgain(area: DevicesArea) = "devices-check-again:${area.name}"
    fun line(area: DevicesArea) = "devices-line:${area.name}"
    const val DevicesChecking = "devices-checking"
    const val DevicesEmpty = "devices-empty"
    const val PasskeysChecking = "passkeys-checking"
    const val PasskeysEmpty = "passkeys-empty"
    const val PasskeysHttps = "passkeys-https"
    const val AddPasskey = "passkeys-add"
    const val PasskeyLabel = "passkeys-label"
    const val PasskeyUnavailable = "passkeys-unavailable"
    const val PasskeyNeedsHttps = "passkeys-needs-https"
    const val PasswordToggle = "passkeys-password"
    const val SessionsChecking = "sessions-checking"
    const val Blocked = "devices-blocked"
    const val Activity = "devices-activity"
    const val LimitsLine = "blocked-limits-line"
    const val PasswordPaused = "password-paused-notice"
    const val OfferToggle = "passkeys-offer"
    const val LockoutsChecking = "blocked-checking"
    const val LockoutsEmpty = "blocked-empty"
    const val LockoutsError = "blocked-error"
    const val ClearError = "blocked-clear-error"
    const val ClearNotice = "blocked-clear-notice"
    const val ActivityChecking = "activity-checking"
    const val ActivityEmpty = "activity-empty"
    const val ActivityError = "activity-error"
    const val ActivityToggle = "activity-toggle"
    const val ActivityRefresh = "activity-refresh"
    fun blockedRow(ip: String) = "blocked:$ip"
    fun blockedClear(ip: String) = "blocked-clear:$ip"
    fun activityRow(index: Int) = "activity-row:$index"
    const val SignOutOthers = "sessions-sign-out-others"
    const val Pair = "devices-pair"
    const val PairHint = "devices-pair-hint"
    const val CodeCard = "pairing-code-card"
    const val CodeShown = "pairing-code"
    const val CodeCopy = "pairing-code-copy"
    const val CodeExpiry = "pairing-code-expiry"
    const val ConfirmSheet = "devices-confirm"
    const val ConfirmCancel = "devices-confirm-cancel"
    const val ConfirmGo = "devices-confirm-go"
    fun device(id: String) = "device:$id"
    fun deviceSelf(id: String) = "device-self:$id"
    fun revoke(id: String) = "device-revoke:$id"
    fun passkey(id: String) = "passkey:$id"
    fun rename(id: String) = "passkey-rename:$id"
    fun renameField(id: String) = "passkey-rename-field:$id"
    fun remove(id: String) = "passkey-remove:$id"
    fun session(id: String) = "session:$id"
    fun sessionCurrent(id: String) = "session-current:$id"
    fun signOut(id: String) = "session-sign-out:$id"
}

/** A confirmation the panel is asking (the web's three `<dialog>`s, their words as the web's). */
sealed interface DevicesConfirm {
    data class Revoke(val device: PairedDevice, val self: SelfMatch) : DevicesConfirm
    data class RemovePasskey(val passkey: Passkey) : DevicesConfirm
    data object SignOutOthers : DevicesConfirm
}

/**
 * The Devices panel's sections after Notifications: Passkeys and Signed-in sessions
 * (SignInSecuritySection), then Paired devices, in the web's order. Read once when the tab first
 * opens for this server. Signed out: the headings only.
 */
@Composable
internal fun DevicesSecuritySections(binding: DevicesBinding, narrow: Boolean, active: Boolean = true) {
    val controller = binding.controller?.takeIf { it.origin != null }
    LaunchedEffect(controller) { controller?.open() }
    LaunchedEffect(controller) { controller?.loadOffer() }
    var confirm by remember(controller) { mutableStateOf<DevicesConfirm?>(null) }
    PasskeysSection(controller, binding, narrow, onConfirm = { confirm = it })
    SessionsSection(controller, binding, narrow, onConfirm = { confirm = it })
    BlockedAddressesSection(controller, narrow)
    SignInActivitySection(controller, narrow)
    PairedDevicesSection(controller, binding, narrow, active, onConfirm = { confirm = it })
    val pending = confirm
    if (controller != null && pending != null) {
        DevicesConfirmDialog(
            pending,
            onCancel = { confirm = null },
            onConfirm = {
                confirm = null
                when (pending) {
                    is DevicesConfirm.Revoke -> controller.revoke(pending.device, pending.self)
                    is DevicesConfirm.RemovePasskey -> controller.removePasskey(pending.passkey)
                    DevicesConfirm.SignOutOthers -> controller.revokeOtherSessions()
                }
            },
        )
    }
}

// ---- Passkeys ---------------------------------------------------------------------------------

@Composable
private fun PasskeysSection(controller: DevicesController?, binding: DevicesBinding, narrow: Boolean, onConfirm: (DevicesConfirm) -> Unit) {
    SettingsSection(DevicesCopy.PASSKEYS_TITLE, AnnotatedString(DevicesCopy.PASSKEYS_CAPTION), narrow, modifier = Modifier.testTag(DevicesTags.Passkeys)) {
        val c = controller ?: return@SettingsSection
        if (c.signedOut) {
            // r3: a line already given (a passkey created but not saved) stays above the signed-out line.
            c.securityLine?.let { LineView(it, DevicesTags.line(DevicesArea.Security)) }
            return@SettingsSection SignedOutLine()
        }
        val ownerNeeded = c.ownerNeeded(DevicesArea.Security)
        if (ownerNeeded) OwnerNeeded(c, DevicesArea.Security)
        c.securityLine?.let { LineView(it, DevicesTags.line(DevicesArea.Security)) }
        val view = c.passkeys
        val now = binding.now()
        val busy = c.securityBusy != null || ownerNeeded
        var renaming by rememberSaveable(c) { mutableStateOf<String?>(null) }
        view?.passkeys?.forEach { passkey ->
            key(passkey.id) {
                PasskeyRow(passkey, now, narrow, busy, renaming == passkey.id,
                    onRename = { renaming = passkey.id },
                    onRenamed = { text ->
                        renaming = null
                        c.renamePasskey(passkey, text)
                    },
                    onCancelRename = { renaming = null },
                    onRemove = { onConfirm(DevicesConfirm.RemovePasskey(passkey)) })
            }
        }
        if (view != null && view.passkeys.isEmpty()) MutedLine(DevicesCopy.PASSKEYS_EMPTY, DevicesTags.PasskeysEmpty)
        if (view == null && !ownerNeeded && c.securityLine == null) MutedLine(DevicesCopy.PASSKEYS_CHECKING, DevicesTags.PasskeysChecking, status = true)
        if (view != null && !view.passkeysUsable) MutedLine(DevicesCopy.PASSKEYS_NEED_HTTPS, DevicesTags.PasskeysHttps)
        // T10.5: sign-in-security.tsx's add row: a label and Add a passkey, which opens this phone's
        // passkey prompt (Credential Manager). The label is `rememberSaveable` (ta-coik.20: a rotation keeps it)
        // and clears once a passkey is added, as the web's does.
        var label by rememberSaveable(c) { mutableStateOf("") }
        LaunchedEffect(c.passkeysAdded) { if (c.passkeysAdded > 0) label = "" }
        val https = c.origin?.let(com.tether.app.client.PasskeyRules::ceremonyAllowed) == true
        val canAdd = view != null && view.passkeysUsable && c.authenticator.available && https && !busy
        val adding = c.securityBusy == DevicesAction.AddPasskey
        // The web's `settings-passkey-add`: stacked, the key full width, on a phone; one row when wide.
        val field: @Composable (Modifier) -> Unit = { m ->
            PasskeyLabelField(label, narrow, enabled = canAdd, onChange = { label = it }, onDone = { if (canAdd) c.addPasskey(label) }, modifier = m)
        }
        val addKey: @Composable (Modifier) -> Unit = { m ->
            TetherKey(
                onClick = { c.addPasskey(label) },
                enabled = canAdd,
                classes = KeyClasses.ButtonSecondary,
                label = if (adding) DevicesCopy.ADDING_PASSKEY else DevicesCopy.ADD_PASSKEY,
                icon = TetherIcons.Fingerprint,
                iconSize = 15.dp,
                modifier = m.testTag(DevicesTags.AddPasskey),
            )
        }
        Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (LocalSettingsRowsStack.current) {
                // `.settings-devices-actions` gap: 12 (sign-in-security.tsx:184), not the section's 10.
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    field(Modifier.fillMaxWidth())
                    addKey(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    field(Modifier.weight(1f))
                    addKey(Modifier)
                }
            }
            if (!c.authenticator.available) MutedLine(DevicesCopy.PASSKEY_UNAVAILABLE, DevicesTags.PasskeyUnavailable, rule = false)
            // r2 (security F1): an http console is never asked for a passkey from the phone.
            else if (!https) MutedLine(DevicesCopy.PASSKEY_NEEDS_HTTPS, DevicesTags.PasskeyNeedsHttps, rule = false)
        }
        if (view != null) {
            SettingsToggleRow(
                title = DevicesCopy.PASSWORD_TITLE,
                caption = DevicesRules.passwordNote(view),
                tip = null,
                checked = view.policy.passwordLoginEnabled,
                onToggle = { c.setPasswordLogin(!view.policy.passwordLoginEnabled) },
                narrow = narrow,
                enabled = DevicesRules.passwordToggleable(view) && !busy,
                modifier = Modifier.testTag(DevicesTags.PasswordToggle),
            )
            // sign-in-security.tsx:290-303 (PK-1): only where passkeys work and the server is known (the web's `rpId`).
            if (view.passkeysUsable && view.rpId != null && c.origin != null) {
                SettingsToggleRow(
                    title = DevicesCopy.OFFER_TITLE,
                    caption = DevicesCopy.OFFER_NOTE,
                    tip = null,
                    checked = c.offerAllowed,
                    onToggle = { c.toggleOffer() },
                    narrow = narrow,
                    modifier = Modifier.testTag(DevicesTags.OfferToggle),
                )
            }
        }
    }
}

@Composable
private fun PasskeyRow(
    passkey: Passkey,
    now: Long,
    narrow: Boolean,
    busy: Boolean,
    renaming: Boolean,
    onRename: () -> Unit,
    onRenamed: (String) -> Unit,
    onCancelRename: () -> Unit,
    onRemove: () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val label = DevicesRules.label(passkey.label, tr("Passkey"))
    SettingsRow(
        kind = RowKind.Device,
        narrow = narrow,
        modifier = Modifier.testTag(DevicesTags.passkey(passkey.id)),
        text = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (renaming) {
                    PasskeyRenameField(passkey, label, narrow, onRenamed, onCancelRename)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, color = t.ink, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f), modifier = Modifier.weight(1f, fill = false))
                        if (passkey.backedUp) Tag(DevicesCopy.SYNCED)
                    }
                }
                Text(
                    DevicesCopy.passkeyLine(relativeTime(passkey.createdAt, now), passkey.lastUsedAt.takeIf { it > 0 }?.let { relativeTime(it, now) }),
                    color = t.muted,
                    style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f),
                )
            }
        },
        control = { m ->
            val keys: @Composable (Modifier) -> Unit = { k ->
                TetherKey(
                    onClick = onRename,
                    classes = KeyClasses.ButtonSecondary,
                    icon = TetherIcons.Pencil,
                    iconSize = 14.dp,
                    enabled = !busy && passkey.actionable && !renaming,
                    contentDescription = DevicesCopy.renameLabel(label),
                    modifier = k.testTag(DevicesTags.rename(passkey.id)),
                )
                TetherKey(
                    onClick = onRemove,
                    classes = KeyClasses.ButtonSecondary,
                    label = DevicesCopy.REMOVE,
                    enabled = !busy && passkey.actionable,
                    contentDescription = DevicesCopy.removeLabel(label),
                    modifier = k.testTag(DevicesTags.remove(passkey.id)),
                )
            }
            if (LocalSettingsRowsStack.current) Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) { keys(Modifier.fillMaxWidth()) }
            else Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) { keys(Modifier) }
        },
    )
}

/**
 * sign-in-security.tsx's rename input: filled with the label, focused, committed on Done or when the
 * focus leaves (the web's blur), never while the activity is being recreated (a rotation is not a
 * blur). An unchanged or blank label sends nothing. `rememberSaveable` (ta-coik.20): a rotation keeps the edit.
 */
@Composable
private fun PasskeyRenameField(passkey: Passkey, shown: String, narrow: Boolean, onDone: (String) -> Unit, onCancel: () -> Unit) {
    val t = LocalTetherTokens.current
    val activity = LocalContext.current.findActivity()
    var text by rememberSaveable(passkey.id) { mutableStateOf(com.tether.app.client.LabelText.withoutHidden(passkey.label)) }
    var focused by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val latest by rememberUpdatedState(text)
    val finish: () -> Unit = {
        if (!done) {
            done = true
            if (latest.trim().isEmpty() || latest.trim() == passkey.label) onCancel() else onDone(latest)
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val style = serverFieldStyle(narrow)
    BasicTextField(
        value = text,
        onValueChange = { if (it.length <= com.tether.app.client.DeviceSecurityJson.MAX_LABEL_SENT) text = it },
        singleLine = true,
        textStyle = style.copy(color = t.ink),
        cursorBrush = SolidColor(t.violet),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(DevicesTags.renameField(passkey.id))
            .semantics { contentDescription = DevicesCopy.renameLabel(shown) }
            .focusRequester(focus)
            .onFocusChanged { f ->
                if (focused && !f.isFocused && activity?.isChangingConfigurations != true) finish()
                focused = f.isFocused
            },
        decorationBox = { inner -> ServerFieldBox(true, focused, style, null, inner) },
    )
}

/** sign-in-security.tsx's `passkey-label-input`: at most the server's 64 characters; Done adds. */
@Composable
private fun PasskeyLabelField(text: String, narrow: Boolean, enabled: Boolean, onChange: (String) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    var focused by remember { mutableStateOf(false) }
    // The web's `passkey-label-input` is the UI face, not the server fields' mono.
    val style = settingsText(LocalTetherTypography.current.ui, if (narrow) 16f else 13f, 400, lineHeight = 1.5f)
    BasicTextField(
        value = text,
        onValueChange = { if (it.length <= DevicesCopy.PASSKEY_LABEL_MAX) onChange(it) },
        enabled = enabled,
        singleLine = true,
        textStyle = style.copy(color = t.ink),
        cursorBrush = SolidColor(t.violet),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
            .testTag(DevicesTags.PasskeyLabel)
            .semantics { contentDescription = DevicesCopy.PASSKEY_LABEL }
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner -> ServerFieldBox(enabled, focused, style, if (text.isEmpty()) AnnotatedString(DevicesCopy.PASSKEY_LABEL_PLACEHOLDER) else null, inner) },
    )
}

// ---- Signed-in sessions -------------------------------------------------------------------------

@Composable
private fun SessionsSection(controller: DevicesController?, binding: DevicesBinding, narrow: Boolean, onConfirm: (DevicesConfirm) -> Unit) {
    SettingsSection(DevicesCopy.SESSIONS_TITLE, AnnotatedString(DevicesCopy.SESSIONS_CAPTION), narrow, modifier = Modifier.testTag(DevicesTags.Sessions)) {
        val c = controller ?: return@SettingsSection
        if (c.signedOut) return@SettingsSection
        val sessions = c.sessions
        val now = binding.now()
        val ownerNeeded = c.ownerNeeded(DevicesArea.Security)
        val busy = c.securityBusy != null || ownerNeeded
        sessions?.forEach { session -> key(session.id) { SessionRow(session, now, narrow, busy) { c.revokeSession(session) } } }
        if (sessions == null && !ownerNeeded && c.securityLine == null) MutedLine(DevicesCopy.SESSIONS_CHECKING, DevicesTags.SessionsChecking, status = true)
        val others = sessions.orEmpty().count { !it.current }
        TetherKey(
            onClick = { onConfirm(DevicesConfirm.SignOutOthers) },
            classes = KeyClasses.ButtonSecondary,
            label = DevicesCopy.SIGN_OUT_OTHERS,
            icon = TetherIcons.MonitorSmartphone,
            iconSize = 15.dp,
            enabled = !busy && others > 0,
            modifier = Modifier.padding(top = 16.dp).then(if (LocalSettingsRowsStack.current) Modifier.fillMaxWidth() else Modifier).testTag(DevicesTags.SignOutOthers),
        )
    }
}

@Composable
private fun SessionRow(session: SecuritySession, now: Long, narrow: Boolean, busy: Boolean, onSignOut: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    SettingsRow(
        kind = RowKind.Device,
        narrow = narrow,
        modifier = Modifier.testTag(DevicesTags.session(session.id)),
        text = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(DevicesCopy.method(session.method), color = t.ink, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f))
                    if (session.current) Tag(DevicesCopy.THIS_DEVICE, Modifier.testTag(DevicesTags.sessionCurrent(session.id)))
                }
                Text(
                    DevicesRules.userAgent(session.userAgent) + "\n" + DevicesCopy.sessionLine(relativeTime(session.createdAt, now), relativeTime(session.lastSeenAt, now)),
                    color = t.muted,
                    style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f),
                )
            }
        },
        control = if (session.current) null else { m ->
            TetherKey(
                onClick = onSignOut,
                classes = KeyClasses.ButtonSecondary,
                label = DevicesCopy.SIGN_OUT,
                icon = TetherIcons.LogOut,
                iconSize = 14.dp,
                enabled = !busy && session.actionable,
                contentDescription = DevicesCopy.SIGN_OUT_LABEL,
                modifier = m.testTag(DevicesTags.signOut(session.id)),
            )
        },
    )
}

// ---- Blocked addresses and Recent sign-in activity (D3-08, D3-09) ----------------------------------

/**
 * sign-in-security.tsx:366-424. Owner-grade data (Tether's own sign-in security): drawn only for the signed-in server, never
 * logged, never saved. The status lines are `.settings-devices-status` (no rule); only the empty lines keep MutedLine's rule.
 */
@Composable
private fun BlockedAddressesSection(controller: DevicesController?, narrow: Boolean) {
    SettingsSection(DevicesCopy.BLOCKED_TITLE, AnnotatedString(DevicesCopy.BLOCKED_CAPTION), narrow, modifier = Modifier.testTag(DevicesTags.Blocked)) {
        val c = controller ?: return@SettingsSection
        if (c.signedOut) return@SettingsSection
        val busy = c.clearing != null
        StatusLine(DevicesTags.LimitsLine, label = DevicesCopy.SIGN_IN_LIMITS, text = if (c.lockoutsLoaded) com.tether.app.client.ClientIpCopy.signInLimitsFromStatus(c.clientIp) else DevicesCopy.CHECKING_LIMITS)
        if (c.clientIp?.warning == com.tether.app.client.ClientIpStatus.WARNING_NO_VISITOR_ADDRESS) {
            ClientIpWarning(c.clientIp?.mode, Modifier.padding(bottom = 16.dp))
        }
        // W122 PA-F2 (sign-in-security.tsx:410-419): `.settings-warning` role=status, above the other lines.
        c.passwordPausedUntil?.let { until ->
            LineView(DevicesLine(DevicesCopy.passwordPaused(SignInActivityCopy.absoluteTime(until)), error = true), DevicesTags.PasswordPaused, polite = true)
        }
        c.lockoutsError?.let { LineView(DevicesLine(it, error = true), DevicesTags.LockoutsError) }
        c.clearError?.let { LineView(DevicesLine(it, error = true), DevicesTags.ClearError) }
        c.lockouts.forEach { entry -> key(entry.ip) { BlockedRow(entry, narrow, c.clearing, busy) { c.clearLockout(entry.ip) } } }
        if (!c.lockoutsLoaded && c.lockoutsError == null) StatusLine(DevicesTags.LockoutsChecking, text = DevicesCopy.LOCKOUTS_CHECKING)
        if (c.lockoutsLoaded && c.lockouts.isEmpty()) {
            MutedLine(if (c.lockoutsEnabled) DevicesCopy.LOCKOUTS_EMPTY else DevicesCopy.LOCKOUTS_OFF, DevicesTags.LockoutsEmpty)
        }
        c.clearNotice?.let { StatusLine(DevicesTags.ClearNotice, text = it) }
    }
}

@Composable
private fun BlockedRow(entry: com.tether.app.client.BlockedAddress, narrow: Boolean, clearing: String?, busy: Boolean, onClear: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val until = SignInActivityCopy.absoluteTime(entry.endsAt)
    SettingsRow(
        kind = RowKind.Device,
        narrow = narrow,
        modifier = Modifier.testTag(DevicesTags.blockedRow(entry.ip)),
        text = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // `.settings-ip`: mono at 0.92em, breaking anywhere.
                    Text(entry.ip, color = t.ink, style = settingsText(type.mono, 14f * 0.92f, 650, lineHeight = 1.5f), modifier = Modifier.weight(1f, fill = false))
                    Tag(DevicesCopy.offences(entry.offences))
                }
                Text(DevicesCopy.blockedUntil(until), color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f))
            }
        },
        control = { m ->
            TetherKey(
                onClick = onClear,
                classes = KeyClasses.ButtonSecondary,
                label = if (clearing == entry.ip) DevicesCopy.CLEARING else DevicesCopy.CLEAR,
                enabled = !busy,
                contentDescription = DevicesCopy.clearLabel(entry.ip),
                modifier = m.testTag(DevicesTags.blockedClear(entry.ip)),
            )
        },
    )
}

/** sign-in-security.tsx:426-496. */
@Composable
private fun SignInActivitySection(controller: DevicesController?, narrow: Boolean) {
    SettingsSection(DevicesCopy.ACTIVITY_TITLE, AnnotatedString(DevicesCopy.ACTIVITY_CAPTION), narrow, modifier = Modifier.testTag(DevicesTags.Activity)) {
        val c = controller ?: return@SettingsSection
        if (c.signedOut) return@SettingsSection
        c.activityError?.let { LineView(DevicesLine(it, error = true), DevicesTags.ActivityError) }
        val now = System.currentTimeMillis()
        SignInActivityCopy.visible(c.activity, c.activityExpanded).forEachIndexed { index, e -> ActivityRow(e, index, now, narrow) }
        if (!c.activityLoaded && c.activityError == null) StatusLine(DevicesTags.ActivityChecking, text = DevicesCopy.ACTIVITY_CHECKING)
        if (c.activityLoaded && c.activity.isEmpty()) MutedLine(DevicesCopy.ACTIVITY_EMPTY, DevicesTags.ActivityEmpty)
        val stack = LocalSettingsRowsStack.current
        val keys: @Composable () -> Unit = {
            SignInActivityCopy.toggleLabel(c.activity.size, c.activityExpanded)?.let { label ->
                TetherKey(
                    onClick = { c.toggleActivityExpanded() },
                    classes = KeyClasses.ButtonSecondary,
                    label = label,
                    modifier = (if (stack) Modifier.fillMaxWidth() else Modifier).testTag(DevicesTags.ActivityToggle),
                )
            }
            TetherKey(
                onClick = { c.refreshActivity() },
                classes = KeyClasses.ButtonSecondary,
                label = DevicesCopy.ACTIVITY_REFRESH,
                icon = TetherIcons.RefreshCw,
                iconSize = 15.dp,
                enabled = !c.activityLoading,
                modifier = (if (stack) Modifier.fillMaxWidth() else Modifier).testTag(DevicesTags.ActivityRefresh),
            )
        }
        if (stack) {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { keys() }
        } else {
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { keys() }
        }
    }
}

@Composable
private fun ActivityRow(e: com.tether.app.client.SignInActivityEvent, index: Int, now: Long, narrow: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val whenMs = e.lastTs ?: e.ts
    val caption = buildAnnotatedString {
        append(relativeTime(whenMs, now))
        SignInActivityCopy.captionTail(e).forEach { part ->
            if (part.mono) withStyle(SpanStyle(fontFamily = type.mono, fontSize = 12f.times(0.92f).sp)) { append(part.text) } else append(part.text)
        }
        e.ua?.let { append("\n" + SignInActivityCopy.userAgent(it)) }
    }
    SettingsRow(
        kind = RowKind.Device,
        narrow = narrow,
        modifier = Modifier.testTag(DevicesTags.activityRow(index)),
        text = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (SignInActivityCopy.refused(e)) {
                        Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.warning, modifier = Modifier.size(14.dp).testTag("activity-refused:$index"))
                    }
                    Text(SignInActivityCopy.eventLabel(e.event), color = t.ink, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f), modifier = Modifier.weight(1f, fill = false))
                    e.reason?.let { Tag(SignInActivityCopy.reasonLabel(it)) }
                }
                Text(caption, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f))
            }
        },
        control = null,
    )
}

/**
 * `.settings-devices-status` (globals.css:9080-9085, studio.css:844): 8dp above, 16dp above and below inside, 13sp / 1.6 muted,
 * NO rule; an optional bold label (700, the line's own muted colour).
 */
@Composable
private fun StatusLine(tag: String, text: String, label: String? = null) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val styled = buildAnnotatedString {
        if (label != null) {
            withStyle(SpanStyle(fontWeight = FontWeight(700))) { append(label) }
            append(" ")
        }
        append(text)
    }
    Text(
        styled,
        color = t.muted,
        style = settingsText(type.ui, 13f, 400, lineHeight = 1.6f),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(tag).then(if (label == null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier).padding(vertical = 16.dp),
    )
}

// ---- Paired devices -----------------------------------------------------------------------------

@Composable
private fun PairedDevicesSection(controller: DevicesController?, binding: DevicesBinding, narrow: Boolean, active: Boolean, onConfirm: (DevicesConfirm) -> Unit) {
    SettingsSection(DevicesCopy.DEVICES_TITLE, AnnotatedString(DevicesCopy.DEVICES_CAPTION), narrow, modifier = Modifier.testTag(DevicesTags.Paired), last = true) {
        val c = controller ?: return@SettingsSection
        if (c.signedOut) {
            c.devicesLine?.let { LineView(it, DevicesTags.line(DevicesArea.Devices)) } ?: SignedOutLine()
            return@SettingsSection
        }
        val ownerNeeded = c.ownerNeeded(DevicesArea.Devices)
        if (ownerNeeded) OwnerNeeded(c, DevicesArea.Devices)
        c.devicesLine?.takeIf { it.error }?.let { LineView(it, DevicesTags.line(DevicesArea.Devices)) }
        // The code card's own clock (the web's `now`): read on the hand-driven clock in the goldens.
        val activationNow = remember(active) { if (active) binding.now() else null }
        var now by remember { mutableLongStateOf(activationNow ?: binding.now()) }
        val renderedNow = activationNow?.let { maxOf(now, it) } ?: now
        LaunchedEffect(active, activationNow) {
            if (active && activationNow != null) now = maxOf(now, activationNow)
        }
        c.shown?.let { shown -> key(shown.serial) { PairingCodeCard(c, shown, renderedNow, readNow = binding.now, onTick = { now = it }) } }
        val devices = c.devices
        val busy = c.devicesBusy != null || ownerNeeded
        devices?.forEach { device ->
            key(device.id) {
                val self = DevicesRules.selfMatch(c.signIn, devices, device)
                DeviceRow(device, self == SelfMatch.Yes, binding.now(), narrow, busy) { onConfirm(DevicesConfirm.Revoke(device, self)) }
            }
        }
        if (devices != null && devices.isEmpty()) MutedLine(DevicesCopy.DEVICES_EMPTY, DevicesTags.DevicesEmpty)
        if (devices == null && !ownerNeeded && c.devicesLine == null) MutedLine(DevicesCopy.DEVICES_CHECKING, DevicesTags.DevicesChecking, status = true)
        c.devicesLine?.takeIf { !it.error }?.let { LineView(it, DevicesTags.line(DevicesArea.Devices)) }
        PairActions(Modifier.fillMaxWidth().padding(top = 16.dp), fill = LocalSettingsRowsStack.current) {
            TetherKey(
                onClick = { c.pair() },
                classes = KeyClasses.ButtonSecondary,
                label = if (c.devicesBusy == DevicesAction.Pair) DevicesCopy.PAIRING else DevicesCopy.PAIR,
                enabled = !busy,
                modifier = Modifier.then(if (LocalSettingsRowsStack.current) Modifier.fillMaxWidth() else Modifier).testTag(DevicesTags.Pair),
            )
            val others = DevicesRules.otherPairings(c.pairings, renderedNow, c.shown?.expiresAt)
            MutedLine(DevicesCopy.pairHint(others), DevicesTags.PairHint, rule = false, small = true)
        }
    }
}

/**
 * `.settings-devices-actions` (globals.css 8711-8723): one wrap row, a 12 gap both ways, the key `flex: 0 0 auto` and
 * the hint `flex: 1 1 14rem`. The hint sits beside the key while the key, the gap and 224 dp fit the row (the hint then
 * taking what the key leaves), and otherwise under it, 12 below. At 560 dp and under the key is the row's whole width
 * (globals.css 8730, [fill]), so the hint is always under it.
 */
@Composable
private fun PairActions(modifier: Modifier, fill: Boolean, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = 12.dp.roundToPx()
        val basis = 224.dp.roundToPx()
        val key = measurables[0].measure(if (fill) Constraints.fixedWidth(width) else Constraints(maxWidth = width))
        val hintM = measurables[1]
        val beside = !fill && key.width + gap + basis <= width
        if (beside) {
            val hint = hintM.measure(Constraints.fixedWidth(width - gap - key.width))
            val h = maxOf(key.height, hint.height)
            layout(width, h) {
                key.place(0, (h - key.height) / 2)
                hint.place(key.width + gap, (h - hint.height) / 2)
            }
        } else {
            val hint = hintM.measure(Constraints.fixedWidth(width))
            layout(width, key.height + gap + hint.height) {
                key.place(0, 0)
                hint.place(0, key.height + gap)
            }
        }
    }
}

@Composable
private fun DeviceRow(device: PairedDevice, self: Boolean, now: Long, narrow: Boolean, busy: Boolean, onRevoke: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val label = DevicesRules.label(device.label, tr("Paired device"))
    SettingsRow(
        kind = RowKind.Device,
        narrow = narrow,
        modifier = Modifier.testTag(DevicesTags.device(device.id)),
        text = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, color = t.ink, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f), modifier = Modifier.weight(1f, fill = false))
                    if (self) Tag(DevicesCopy.THIS_DEVICE, Modifier.testTag(DevicesTags.deviceSelf(device.id)))
                }
                Text(
                    DevicesCopy.pairedLine(relativeTime(device.createdAt, now), relativeTime(device.lastSeenAt, now)),
                    color = t.muted,
                    style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f),
                )
            }
        },
        control = { m ->
            TetherKey(
                onClick = onRevoke,
                classes = KeyClasses.ButtonSecondary,
                label = DevicesCopy.REVOKE,
                enabled = !busy && device.actionable,
                contentDescription = DevicesCopy.revokeLabel(label),
                modifier = m.testTag(DevicesTags.revoke(device.id)),
            )
        },
    )
}

/** `clamp(1.5rem, 7vw, 2rem)` (globals.css:9033): 7% of the window's width, between 24 and 32. */
internal fun pairingCodeSize(windowWidthDp: Float): Float = (windowWidthDp * 0.07f).coerceIn(24f, 32f)

/**
 * `.pairing-code` (paired-devices.tsx:104-107, globals.css:9026-9039, 9157): two blocks of four, 16 apart (12 at 560 dp
 * and under), the second under the first when they do not fit; no box of its own. One spoken unit, letter by letter.
 */
@Composable
internal fun PairingCode(plain: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val style = settingsText(type.mono, pairingCodeSize(windowWidth.value), 600, lineHeight = 1.1f)
        .copy(fontFeatureSettings = "tnum")
    val gap = if (LocalSettingsRowsStack.current) 12.dp else 16.dp
    FlowRow(
        Modifier.testTag(DevicesTags.CodeShown).clearAndSetSemantics { contentDescription = DevicesCopy.codeSpoken(plain) },
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        // The web's 0.2em follows each letter; Android's own letter spacing is split to both sides of it (and dropped at a line's
        // edge from Android 15), so the letters are laid out one by one. Compose never lets a first line stand lower than its
        // font (1.32 here), so the 1.1 line box is set here too.
        val letter = Modifier.layout { measurable, constraints ->
            val text = measurable.measure(constraints)
            val em = style.fontSize.toPx()
            val height = (em * 1.1f).roundToInt()
            layout((text.width + em * 0.2f).roundToInt(), height) { text.place(0, (height - text.height) / 2) }
        }
        for (block in listOf(plain.take(4), plain.drop(4))) {
            Row { for (c in block) Text(c.toString(), color = t.white, style = style, softWrap = false, modifier = letter) }
        }
    }
}

/**
 * `.pairing-code-card`: the fresh code, shown ONCE, drawn at once as on the web (ta-coik.5): the
 * two blocks of four, one node read letter by letter (the web's `role="img"` label). Copy code as on
 * the web, onto a sensitive clip (see [PairingClipboard]). ta-coik.15: once it expires the code stays
 * on the card with Copy, and the countdown gives way to the expired line, as on the web
 * (paired-devices.tsx: only closing Settings forgets the code).
 */
@Composable
private fun PairingCodeCard(c: DevicesController, shown: ShownCode, now: Long, readNow: () -> Long, onTick: (Long) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val code = shown.code
    var copied by remember { mutableStateOf(false) }
    val left = DevicesRules.secondsLeft(shown.expiresAt, now)
    val expired = left <= 0
    LaunchedEffect(shown.serial, expired) {
        // One tick a second while the clock says the code has time left (bounded), as the web's
        // interval runs only while counting: the tick that finds it run out relaunches this as expired.
        if (expired) return@LaunchedEffect
        var ticks = 0L
        while (ticks++ < PAIRING_TICKS_MAX) {
            delay(1_000)
            val at = readNow()
            onTick(at)
            if (DevicesRules.secondsLeft(shown.expiresAt, at) <= 0) break
        }
    }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500)
            copied = false
        }
    }
    Column(
        Modifier
            .testTag(DevicesTags.CodeCard)
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .cssSurface(RoundedCornerShape(8.dp), t.mineral, null, emptyList())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(DevicesCopy.CODE_LABEL, color = t.faint, style = settingsText(type.ui, 13f, 720))
        PairingCode(code.code.reveal())
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight(700), color = t.ink)) { append(DevicesCopy.CODE_SHOWN_ONCE) }
                append(DevicesCopy.CODE_NOTE)
            },
            color = t.muted,
            style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f),
        )
        val copyKey: @Composable (Modifier) -> Unit = { m ->
            TetherKey(
                onClick = { if (c.copyCode()) copied = true },
                classes = KeyClasses.ButtonSecondary,
                label = if (copied) DevicesCopy.COPIED else DevicesCopy.COPY,
                icon = if (copied) TetherIcons.Check else TetherIcons.Copy,
                iconSize = 15.dp,
                modifier = m.testTag(DevicesTags.CodeCopy),
            )
        }
        // [share]: the expired line takes what the key leaves (a Row's weight); the live countdown stays its own width.
        val expiry: @Composable (Modifier) -> Unit = { share ->
            if (expired) {
                Row(
                    share.testTag(DevicesTags.CodeExpiry).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.warning, modifier = Modifier.size(14.dp))
                    Text(DevicesCopy.EXPIRED, color = t.attentionInk, style = settingsText(type.ui, 13f, 500, lineHeight = 1.5f))
                }
            } else {
                Row(Modifier.testTag(DevicesTags.CodeExpiry).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(TetherIcons.Timer, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp))
                    Text(DevicesCopy.expiresIn(elapsedLabel(left).ifEmpty { "0s" }), color = t.muted, style = settingsText(type.ui, 12f, 500, lineHeight = 1.5f))
                }
            }
        }
        // `.pairing-code-actions` (globals.css 8624): at 560 dp and under "Copy code" is 100% wide (8731), so the expiry
        // wraps under it, 12 below; above, they share a line.
        if (LocalSettingsRowsStack.current) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                copyKey(Modifier.fillMaxWidth())
                expiry(Modifier)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                copyKey(Modifier)
                expiry(Modifier.weight(1f, fill = false))
            }
        }
    }
}

/** The most countdown ticks one drawing runs (a code is good for five minutes; a later server's longer TTL re-draws). */
private const val PAIRING_TICKS_MAX = 3_600L

// ---- shared parts -------------------------------------------------------------------------------

/** The owner-grade refusal (tether #236 not deployed yet): said once per section, with the one way to ask again. */
@Composable
private fun OwnerNeeded(c: DevicesController, area: DevicesArea) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OwnerGradeNote(DevicesCopy.OWNER_NEEDED, Modifier.testTag(DevicesTags.ownerNote(area)))
        TetherKey(
            onClick = { c.refresh() },
            classes = KeyClasses.ButtonSecondary,
            label = DevicesCopy.CHECK_AGAIN,
            icon = TetherIcons.RefreshCw,
            iconSize = 14.dp,
            modifier = Modifier.testTag(DevicesTags.checkAgain(area)),
        )
    }
}

@Composable
private fun SignedOutLine() = MutedLine(DevicesCopy.SIGNED_OUT, DevicesTags.line(DevicesArea.Devices) + ":signed-out", status = true)

/** `.settings-warning` (`role="alert"`) or `.settings-devices-status` (`role="status"`): words and glyph, never colour alone. */
@Composable
private fun LineView(line: DevicesLine, tag: String, polite: Boolean = false) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val style = settingsText(type.ui, 13f, 400, lineHeight = 1.6f)
    if (line.error) {
        Row(
            Modifier
                .testTag(tag)
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = if (polite) LiveRegionMode.Polite else LiveRegionMode.Assertive }
                .padding(bottom = 16.dp)
                .background(t.attentionBg, RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.warning, modifier = Modifier.padding(top = 3.dp).size(14.dp))
            Text(line.text, color = t.attentionInk, style = style)
        }
    } else {
        Row(
            Modifier.testTag(tag).fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(TetherIcons.Check, contentDescription = null, tint = t.muted, modifier = Modifier.padding(top = 3.dp).size(14.dp))
            Text(line.text, color = t.muted, style = style)
        }
    }
}

@Composable
private fun MutedLine(text: String, tag: String, status: Boolean = false, rule: Boolean = true, small: Boolean = false) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(Modifier.fillMaxWidth()) {
        if (rule) RowRule()
        Text(
            text,
            color = if (small) t.muted else t.faint,
            style = settingsText(type.ui, if (small) 12f else 13f, 400, lineHeight = 1.6f),
            modifier = Modifier
                .testTag(tag)
                .then(if (status) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
                .padding(vertical = if (rule) 16.dp else 0.dp),
        )
    }
}

/** `.passkey-tag`: a small outlined tag beside a title ("Synced", "This device"). */
@Composable
private fun Tag(text: String, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(
        text,
        color = t.muted,
        style = settingsText(type.ui, 11f, 650, lineHeight = 1.4f),
        modifier = modifier
            .cssSurface(RoundedCornerShape(6.dp), t.mineral, CssBorder(1.dp, t.line), emptyList())
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/**
 * The web's three confirmations (revoke a device, remove a passkey, sign out everywhere else) in its
 * confirm chrome, their words as the web's; the confirm key is the web's `button-danger` and acts
 * on the first tap (ta-coik.5: no app-only arm delay).
 */
@Composable
internal fun DevicesConfirmDialog(confirm: DevicesConfirm, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val (title, body, action) = when (confirm) {
        is DevicesConfirm.Revoke -> Triple(DevicesCopy.REVOKE_TITLE, DevicesRules.revokeBody(DevicesRules.label(confirm.device.label, tr("Paired device"))), DevicesCopy.REVOKE_CONFIRM)
        is DevicesConfirm.RemovePasskey -> Triple(DevicesCopy.REMOVE_PASSKEY_TITLE, listOf(DevicesCopy.removePasskeyBody(DevicesRules.label(confirm.passkey.label, tr("Passkey")))), DevicesCopy.REMOVE_PASSKEY_CONFIRM)
        DevicesConfirm.SignOutOthers -> Triple(DevicesCopy.SIGN_OUT_OTHERS_TITLE, listOf(DevicesCopy.SIGN_OUT_OTHERS_BODY), DevicesCopy.SIGN_OUT_OTHERS)
    }
    TetherDialog(
        onDismiss = onCancel,
        title = title,
        footer = {
            TetherKey(onClick = onCancel, classes = KeyClasses.ButtonSecondary, label = tr("Cancel"), modifier = Modifier.testTag(DevicesTags.ConfirmCancel))
            TetherKey(onClick = onConfirm, classes = KeyClasses.ButtonDanger, label = action, modifier = Modifier.testTag(DevicesTags.ConfirmGo))
        },
    ) {
        Column(Modifier.fillMaxWidth().testTag(DevicesTags.ConfirmSheet), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            body.forEach { TetherDialogText(it) }
        }
    }
}
