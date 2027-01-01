package com.tether.app.ui.settings

import android.content.ClipData
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.tether.app.client.TetherClient
import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AccountAuthState
import com.tether.app.protocol.model.SignInTarget
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.launch

/*
 * W149 (tth-ls5d): a chat whose program account is signed out (web signed-out-banner.tsx): say which, and sign in right
 * there, with Settings' own sign-in steps and controller. Nothing is sent again. Claude's sign-ins are not stamped.
 */

internal object ChatSignInTags {
    const val Notice = "chat-signed-out"
    const val SignIn = "chat-signed-out-sign-in"
    const val UpdateKey = "chat-signed-out-update-key"
}

/** [program] signed in while the chat stood at [lastTurnId] with [auth]. */
internal data class SignedInLine(val program: String, val lastTurnId: String?, val auth: AccountAuthState?) {
    /** A new turn, or a new signed-out state, takes the line away. */
    fun holds(current: AccountAuthState?, turnId: String?): Boolean = turnId == lastTurnId && (current == null || current == auth)
}

/** What one chat's notice keeps: the server ends the signed-out state often before this phone hears of its success. */
@Stable
internal class ChatNotice {
    var open: SignInTarget? by mutableStateOf(null)
    var done: SignedInLine? by mutableStateOf(null)
}

private fun AccountAuthState?.signInTarget(): SignInTarget? = this?.takeIf { it.status == "expired" }?.signIn

private val PROGRAM_NAMES = mapOf("codex" to "Codex", "antigravity" to "Antigravity", "gemini" to "Gemini", "opencode" to "OpenCode", "pi" to "Pi")

/** The signed-out notices of this app's chats. */
@Stable
class ChatSignIn internal constructor(private val vm: ProviderCliViewModel, private val opener: LoginLinkOpener) {
    /** Reads snapshot state: a sign-in begun here keeps its notice after the server has cleared the state. */
    fun shows(sessionId: String, auth: AccountAuthState?, lastTurnId: String?): Boolean {
        val notice = vm.chatNotices[sessionId]
        return auth.signInTarget() != null || notice?.open != null || notice?.done?.holds(auth, lastTurnId) == true
    }

    /** [onOpenAccount]: Settings at the account, for an API key. */
    @Composable
    fun Notice(sessionId: String, auth: AccountAuthState?, lastTurnId: String?, onOpenAccount: (RuntimeDeskRoute) -> Unit) {
        val notice = remember(vm, sessionId, vm.controller) { vm.chatNotices.getOrPut(sessionId) { ChatNotice() } }
        SignedOutNotice(vm.controller, opener, notice, auth, lastTurnId, onOpenAccount)
    }
}

@Composable
fun rememberChatSignIn(client: TetherClient): ChatSignIn {
    val context = LocalContext.current
    val vm = androidx.lifecycle.viewmodel.compose.viewModel(key = PROVIDER_CLI_VIEW_MODEL_KEY) {
        ProviderCliViewModel(client.providerCli, GitHubConnectionViewModel.identityOf(client), GitHubConnectionViewModel.identitiesOf(client))
    }
    return remember(vm, context) { ChatSignIn(vm, LoginLinkOpener.browser(context)) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SignedOutNotice(
    controller: ProviderCliController,
    opener: LoginLinkOpener,
    notice: ChatNotice,
    auth: AccountAuthState?,
    lastTurnId: String?,
    onOpenAccount: (RuntimeDeskRoute) -> Unit,
) {
    val done = notice.done?.takeIf { it.holds(auth, lastTurnId) }
    val target = notice.open ?: auth.signInTarget().takeIf { done == null }
    if (target == null && done == null) return

    val provider = target?.provider.orEmpty()
    val accountId = target?.accountId.orEmpty().let { if (it == "default") "$provider-host-default" else it }
    val entry = controller.overview?.providers?.firstOrNull { it.id == provider }
    val program = done?.program ?: SafeText.line(entry?.label ?: PROGRAM_NAMES[provider] ?: provider)
    val label = entry?.accounts?.firstOrNull { it.id == accountId }?.label?.let(::accountLabelText)
        ?: if (accountId.endsWith("-host-default")) tr("Host default") else accountId
    val account = SafeText.line(label)
    val apiKey = target?.method == "api_key"
    val login = controller.logins["$provider:$accountId"]
    val running = loginActive(login?.status)

    // For the names; a sign-in needs none of it.
    LaunchedEffect(controller) { if (controller.overview == null) controller.load() }
    // Followed only while the notice is started: back from the browser it reads at once.
    LifecycleStartEffect(controller) {
        controller.setVisible(true)
        onStopOrDispose { controller.setVisible(false) }
    }
    LaunchedEffect(controller, target, login?.status, auth) {
        when {
            // Also one begun in Settings or in another chat of this account: its steps are here too.
            running && notice.open == null -> notice.open = target
            notice.open == null -> Unit
            login?.status == "success" -> {
                notice.done = SignedInLine(program, lastTurnId, auth)
                notice.open = null
            }
            // Cancelled.
            login == null || login.status == "idle" -> notice.open = null
            // Failed, and the account is no longer signed out (signed in elsewhere): nothing is left to say.
            login.status == "error" && auth.signInTarget() == null -> notice.open = null
        }
    }

    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val clipboard = sensitiveClipboard(LocalClipboard.current)
    val copy: (String) -> Unit = { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Tether", text))) } }
    // The panel grows by itself (the code and link arrive): the chat moves with it, so they are never below the fold.
    val view = remember { BringIntoViewRequester() }
    val height = remember { intArrayOf(0) }

    Column(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(view)
            .onSizeChanged {
                if (it.height > height[0] && notice.open != null) scope.launch { view.bringIntoView() }
                height[0] = it.height
            }
            .background(t.tintXs, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(ChatSignInTags.Notice),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // One node for both sentences, so TalkBack says the change.
        Row(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                if (done != null) TetherIcons.Check else TetherIcons.TriangleAlert,
                contentDescription = null,
                tint = if (done != null) t.css.run else t.danger,
                modifier = Modifier.size(14.dp),
            )
            Text(
                when {
                    done != null -> tr("Signed in to {program}. You can send your message again.", "program" to program)
                    apiKey -> tr("{program} did not accept the API key of the account {account}. Update the key, then send your message again.", "program" to program, "account" to account)
                    else -> tr("{program} is signed out for the account {account}. Sign in, then send your message again.", "program" to program, "account" to account)
                },
                color = t.ink,
                style = settingsText(type.ui, 13f, 400, lineHeight = 1.4f),
            )
        }
        if (target == null) return@Column
        if (apiKey) {
            ProviderKey(
                onClick = {
                    onOpenAccount(
                        RuntimeDeskRoute(
                            RuntimeDeskDestinations.Accounts,
                            RuntimeDeskEntities.account(accountEntityProvider(provider), accountId),
                            RuntimeDeskLevel.Detail,
                        ),
                    )
                },
                tone = KeyTone.Primary,
                label = tr("Update key"),
                icon = TetherIcons.KeyRound,
                modifier = Modifier.heightIn(min = 48.dp).testTag(ChatSignInTags.UpdateKey),
            )
            return@Column
        }
        if (login != null && login.status != "idle" && login.status != "success") {
            LoginSteps(provider, program, accountId, login, controller, controller.chatForm(provider), opener, copy)
        }
        // While a sign-in runs, "Open sign-in link" is the one main key.
        // A success left over from an earlier sign-in does not hide it: the account is signed out again.
        if (!running && (login?.status != "success" || notice.open == null)) {
            ProviderKey(
                onClick = {
                    // The keyboard would cover the code and the link.
                    focus.clearFocus()
                    notice.open = target
                    controller.startLogin(provider, accountId)
                },
                tone = KeyTone.Primary,
                label = tr("Sign in"),
                icon = TetherIcons.LogIn,
                modifier = Modifier.heightIn(min = 48.dp).testTag(ChatSignInTags.SignIn),
            )
        }
    }
}
