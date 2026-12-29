package com.tether.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ProviderCliSubProvider
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.components.TetherSheet
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

// "Connect a service" (OpenCode and Pi): the services one account can sign in to. Nothing is picked for the operator.
// The words are the web's (components/provider-connect.tsx).

/** The service's name in plain words. [byKey] null: a connection already made. */
internal fun serviceName(provider: String, service: ProviderCliSubProvider, byKey: Boolean? = null): String {
    val link = byKey == false
    return when {
        byKey == true -> SafeText.line(service.label)
        service.id == "openai-codex" -> if (link) tr("OpenAI (ChatGPT plan, short code)") else tr("OpenAI (ChatGPT plan)")
        service.id == "openai" && link -> if (provider == "pi") tr("OpenAI (ChatGPT plan, paste the address)") else tr("OpenAI (ChatGPT plan)")
        service.id == "anthropic" && link -> tr("Anthropic (Claude plan)")
        else -> SafeText.line(service.label)
    }
}

/** What the operator should know before picking a link sign-in. */
internal fun serviceNotes(provider: String, providerLabel: String, id: String): List<String> {
    if (id == "google-ai-plan" || id == "google-ai-ultra") return listOf(tr("Gemini models only. Needs a personal Google AI Ultra plan."))
    if (id != "openai" && id != "openai-codex") return emptyList()
    val codex = tr("OpenAI's page says Codex. This connects {provider} only; your Codex account is not touched.", "provider" to providerLabel)
    if (provider != "pi") return listOf(codex)
    // Only Pi's short-code page says Codex; its other OpenAI sign-in names Pi.
    return if (id == "openai-codex") {
        listOf(tr("You type a short code on OpenAI's page."), codex)
    } else {
        listOf(tr("If the page does not finish by itself, copy the full address of the last page and paste it here."))
    }
}

/** The server's sign-in line in the reader's language; what the tool itself adds stays as it says it (web `signInLine`). */
internal fun signInLine(login: ProviderCliLoginState): String {
    val detail = login.detail.orEmpty()
    val ours = Regex("^Open the sign-in link[^.]*\\.\\s*").find(detail)
    if (ours == null || login.url == null) return detail
    val code = login.userCode
    val line = when {
        login.status == "awaiting-code" -> tr("Open the sign-in link, authorize, then paste the code or the page address below.")
        code != null -> tr("Open the sign-in link and enter code {code}.", "code" to SafeText.line(code))
        else -> tr("Open the sign-in link to finish signing in.")
    }
    return listOf(line, detail.substring(ours.value.length)).filter { it.isNotEmpty() }.joinToString(" ")
}

internal object ConnectTags {
    const val Sheet = "connect-list"
    const val Unknown = "connect-unknown"
    const val Close = "connect-close"
    fun open(accountId: String) = "connect-open:$accountId"
    fun option(group: String, id: String) = "connect-$group-$id"
    fun connected(id: String) = "connect-connected-$id"
    fun again(id: String) = "connect-again-$id"
    fun signOut(id: String) = "connect-signout-$id"
}

@Composable
internal fun ConnectServiceSheet(
    provider: String,
    providerLabel: String,
    services: List<ProviderCliSubProvider>,
    /** The account's status said what is connected. False: [services] is the fixed list and [reason] may say why. */
    known: Boolean,
    loading: Boolean,
    reason: String?,
    /** The second argument: true adds a key, false signs in with a link. */
    onPick: (ProviderCliSubProvider, Boolean) -> Unit,
    onSignOut: (ProviderCliSubProvider) -> Unit,
    onClose: () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val connected = services.filter { it.connected }
    val others = services.filterNot { it.connected }

    @Composable
    fun group(text: String) = Text(text, color = t.muted, style = settingsText(type.ui, 11.52f, 650), modifier = Modifier.semantics { heading() })

    @Composable
    fun name(text: String) = Text(text, color = t.ink, style = settingsText(type.ui, 13.44f, 650))

    TetherSheet(onDismiss = onClose, title = tr("Which service should {provider} use?", "provider" to providerLabel)) {
        Column(
            modifier = Modifier.testTag(ConnectTags.Sheet).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.4.dp),
            verticalArrangement = Arrangement.spacedBy(9.6.dp),
        ) {
            if (loading) {
                InfoNote(tr("Checking what is connected…"))
            } else {
                if (!known) {
                    val why = tr("Tether could not read which services this account has connected, so none is marked. You can still pick one.")
                    InfoNote(if (reason.isNullOrBlank()) why else "$why ${SafeText.line(reason)}", Modifier.testTag(ConnectTags.Unknown))
                }
                if (connected.isNotEmpty()) {
                    group(tr("Connected", ctx = "services"))
                    connected.forEach { service ->
                        val shown = serviceName(provider, service)
                        Column(Modifier.testTag(ConnectTags.connected(service.id)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            name(shown)
                            if (!service.saved) InfoNote(tr("Uses a key set on the Tether computer, so it cannot be signed out here."))
                            if (provider == "pi" && service.saved && service.link) {
                                InfoNote(tr("Signing in again replaces the sign-in saved for this service, including a saved key."))
                            }
                            KeyRow {
                                if (service.link || service.key) {
                                    val again = if (service.link) tr("Sign in again") else tr("Add another key")
                                    ProviderKey(
                                        onClick = { onPick(service, !service.link) },
                                        label = again,
                                        icon = if (service.link) TetherIcons.LogIn else TetherIcons.KeyRound,
                                        contentDescription = "$again: $shown",
                                        modifier = Modifier.testTag(ConnectTags.again(service.id)),
                                    )
                                }
                                if (service.saved) {
                                    ProviderKey(
                                        onClick = { onSignOut(service) },
                                        label = tr("Sign out"),
                                        icon = TetherIcons.LogOut,
                                        contentDescription = "${tr("Sign out")}: $shown",
                                        modifier = Modifier.testTag(ConnectTags.signOut(service.id)),
                                    )
                                }
                            }
                        }
                    }
                }
                @Composable
                fun options(id: String, title: String, byKey: Boolean, rows: List<ProviderCliSubProvider>, hint: String? = null, flat: Boolean = false) {
                    if (rows.isEmpty()) return
                    group(title)
                    hint?.let { InfoNote(it) }
                    rows.forEach { service ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            KeyRow {
                                ProviderKey(
                                    onClick = { onPick(service, byKey) },
                                    label = serviceName(provider, service, byKey),
                                    icon = if (byKey) TetherIcons.KeyRound else TetherIcons.LogIn,
                                    modifier = Modifier.testTag(ConnectTags.option(id, service.id)),
                                )
                            }
                            if (!byKey && !flat) serviceNotes(provider, providerLabel, service.id).forEach { InfoNote(it) }
                        }
                    }
                }
                // A server that does not say how a service signs in: one list, and the sign-in itself answers.
                if (services.any { it.link || it.key }) {
                    options("link", tr("Sign in with a link"), false, others.filter { it.link })
                    options("key", tr("API key"), true, others.filter { it.key }, tr("A key you copy from the service's website. Saving it here makes a new account."))
                } else {
                    options("all", tr("Services"), false, others, flat = true)
                }
            }
            KeyRow {
                ProviderKey(onClick = onClose, label = tr("Cancel"), icon = TetherIcons.X, modifier = Modifier.testTag(ConnectTags.Close))
            }
        }
    }
}
