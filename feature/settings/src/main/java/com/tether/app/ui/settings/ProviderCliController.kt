package com.tether.app.ui.settings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tether.app.client.ProviderCliAccountStatus
import com.tether.app.client.ProviderCliActionAck
import com.tether.app.client.ProviderCliEntry
import com.tether.app.client.ProviderCliInstallJob
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ProviderCliOverview
import com.tether.app.client.ProviderCliRemove
import com.tether.app.client.ProviderCliRemoveAck
import com.tether.app.client.ProviderCliSource
import com.tether.app.client.ProviderCliSubProvider
import com.tether.app.client.SecurityResult
import com.tether.app.protocol.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val PROVIDER_POLL_MS = 1500L
private const val PROVIDER_POLL_MAX_MS = 30_000L
private const val LOGIN_RETRY_MS = 2_000L
/**
 * Before protocol 194 (v0.2.42) the server ran sign-in and sign-out of an imported account on the host's
 * default login, so those keys are not drawn for one there.
 */
internal fun accountSignInSafe(imported: Boolean, serverProtocol: Int?): Boolean =
    !imported || (serverProtocol != null && serverProtocol >= IMPORTED_SIGN_IN_PROTOCOL)

private const val IMPORTED_SIGN_IN_PROTOCOL = 194
private val NO_ANSWER: String get() = tr("The server did not answer.")
internal val LOGIN_GONE: String get() = tr("Sign-in is no longer running.")

internal fun loginActive(status: String?): Boolean =
    status == "pending-url" || status == "awaiting-code" || status == "awaiting-device"

/** OpenCode and Pi connect to several services, so one is always chosen by name. */
internal fun connectsServices(provider: String): Boolean = provider == "opencode" || provider == "pi"

data class ProviderCliBinding(
    val controller: ProviderCliController?,
    /** Where a sign-in link is opened (the phone's browser, the repo's link rule). */
    val opener: LoginLinkOpener = LoginLinkOpener.None,
    /** The hello's protocol number; null: not known. */
    val serverProtocol: Int? = null,
) {
    companion object {
        val None = ProviderCliBinding(null)
    }
}

/** An account action that is asked about before anything is sent (web providers-settings.tsx a5258c3b `confirming`). */
data class ProviderCliConfirm(val accountId: String, val action: Action) {
    enum class Action { SignOut, Remove }
}

/**
 * What is typed into one provider's page. Held by the controller, never in saved state: it outlives a
 * rotation and is dropped with the controller (sign-out, another server), so a key typed for one server
 * is never sent to another.
 */
@Stable
class ProviderCliForm internal constructor(val provider: String, authKind: String, apiKeyVar: String, subProvider: String) {
    var adding by mutableStateOf(false)
    var label by mutableStateOf("")
    var authKind by mutableStateOf(authKind)
    var apiKey by mutableStateOf("")
    var apiKeyVar by mutableStateOf(apiKeyVar)
    var subProvider by mutableStateOf(subProvider)
    /** The account whose "Connect a service" sheet is open. */
    var connecting by mutableStateOf<String?>(null)
    /** The service a key form was opened for, and the account it was picked from. */
    var keyPick by mutableStateOf<ProviderCliSubProvider?>(null)
    var keyPickFrom by mutableStateOf("")
    var runtimeExpanded by mutableStateOf(false)
    var editingKeyAccountId by mutableStateOf<String?>(null)
    var editingKey by mutableStateOf("")
    /** The one sign-out or removal being asked about. */
    var confirming by mutableStateOf<ProviderCliConfirm?>(null)
        private set
    /** The Pi or OpenCode sign-in the sign-out question will remove (web `signOutTarget`). */
    var signOutTarget by mutableStateOf("")

    /** Asks about [accountId]; the same key again closes the question, another one replaces it. */
    fun toggleConfirm(accountId: String, action: ProviderCliConfirm.Action) {
        val asked = ProviderCliConfirm(accountId, action)
        confirming = if (confirming == asked) null else asked
    }

    fun closeConfirm() {
        confirming = null
    }
    val codes = mutableStateMapOf<String, String>()
}

/**
 * A removal whose end the app has not read yet. [before]: the row's job mark when the key was pressed.
 * [lost]: the POST got no answer, so only a later read can say what became of it.
 */
private class OpenRemoval(val before: Long?, val lost: Boolean)

@Stable
class ProviderCliController(
    private val source: ProviderCliSource,
    val origin: String?,
    parent: CoroutineScope,
    /** The clock behind "Checked 5m ago". */
    val now: () -> Long = System::currentTimeMillis,
) {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)
    private var installPollJob: Job? = null
    private val loginPollJobs = mutableMapOf<String, Job>()
    private val checkedProviders = mutableSetOf<String>()

    var overview: ProviderCliOverview? by mutableStateOf(null)
        private set
    var loading: Boolean by mutableStateOf(origin != null)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var checkingAll: Boolean by mutableStateOf(false)
        private set
    var checkingProvider: String? by mutableStateOf(null)
        private set
    var refreshingModels: Boolean by mutableStateOf(false)
        private set
    var updatingAll: Boolean by mutableStateOf(false)
        private set
    var accountBusy: Boolean by mutableStateOf(false)
        private set
    var accountError: String? by mutableStateOf(null)
        private set
    /** The provider whose removal panel is open. */
    var removing: String? by mutableStateOf(null)
        private set
    /** The panel's fresh read is on its way: the confirm key waits for it. */
    var checkingRemoval: Boolean by mutableStateOf(false)
        private set
    /** The server answered `remove_changed`: the panel says so over the new values. */
    var removalChanged: Boolean by mutableStateOf(false)
        private set
    /** Providers with a removal request on its way. */
    val removeRequests = mutableStateMapOf<String, Boolean>()
    /** The job of a row that left the list with its removal ([followDeparted]). */
    var departedJob: ProviderCliInstallJob? by mutableStateOf(null)
        private set
    private val removedLabels = mutableMapOf<String, String>()
    private val openRemovals = mutableMapOf<String, OpenRemoval>()
    private var removalRead = 0

    /** Providers with an install or update request on its way (one press, one request). */
    val installRequests = mutableStateMapOf<String, Boolean>()

    /** Run after an install, an update or a check, as the web re-runs engine detection (onRefreshParent). */
    var onHostChanged: () -> Unit = {}

    // Not shown until the section starts: Settings loads the overview on every open, whatever its page.
    private val visible = MutableStateFlow(false)

    private var watchers = 0

    /** A page that shows it is started: an install or a sign-in is only followed while one is (Providers, Accounts). */
    fun setVisible(value: Boolean) {
        watchers = if (value) watchers + 1 else (watchers - 1).coerceAtLeast(0)
        visible.value = watchers > 0
    }

    val accountStatuses = mutableStateMapOf<String, ProviderCliAccountStatus>()
    val checkingAccountStatus = mutableStateMapOf<String, Boolean>()
    val logins = mutableStateMapOf<String, ProviderCliLoginState>()

    /** The service each sign-in box on this phone was started for, by `provider:account`. */
    val loginServices = mutableStateMapOf<String, ProviderCliSubProvider>()
    /** Each start, cancel and sign-out counts: an answer asked for before it is dropped. */
    private val loginAttempts = mutableMapOf<String, Int>()

    private fun nextAttempt(key: String): Int = ((loginAttempts[key] ?: 0) + 1).also { loginAttempts[key] = it }

    /** Accounts whose sign-in on the server is now one started elsewhere: this phone never stops it. */
    private val replacedLogins = mutableSetOf<String>()

    /** A refused or unanswered sign-out or removal, by `provider:account`; the server's text is raw. */
    val rowErrors = mutableStateMapOf<String, String>()

    /** The terminal command a row's refusal ended with (the server's `command`), by the same key: its own line with Copy (web `rowCommands`). */
    val rowCommands = mutableStateMapOf<String, String>()

    /** The server has no providers API (404): Settings shows the earlier Engines layout instead. */
    var unsupported: Boolean by mutableStateOf(false)
        private set

    /** The list's search text: kept while a provider is open (the web keeps it). */
    var query: String by mutableStateOf("")

    private var openForm: ProviderCliForm? = null

    /** The forms of Settings > Accounts, one per program: its pages stay composed side by side with each other and with Providers. */
    private val accessForms = mutableMapOf<String, ProviderCliForm>()

    fun accessForm(entry: ProviderCliEntry): ProviderCliForm = accessForms.getOrPut(entry.id) {
        ProviderCliForm(entry.id, "oauth", entry.defaultApiKeyVar.orEmpty(), "")
    }

    /** The pasted-code field of a chat's own sign-in steps ([ChatSignIn]), one per program. */
    private val chatForms = mutableMapOf<String, ProviderCliForm>()

    fun chatForm(provider: String): ProviderCliForm = chatForms.getOrPut(provider) { ProviderCliForm(provider, "oauth", "", "") }

    private fun forgetCode(provider: String, accountId: String) {
        chatForms[provider]?.codes?.remove(accountId)
        openForm?.codes?.remove(accountId)
        accessForms[provider]?.codes?.remove(accountId)
    }

    /** The open provider's form; another provider starts clean (web providers-settings.tsx:300-312). */
    fun formFor(entry: ProviderCliEntry): ProviderCliForm = openForm?.takeIf { it.provider == entry.id } ?: ProviderCliForm(
        provider = entry.id,
        authKind = if (entry.id != "claude" && entry.supportsOAuth) "oauth" else "api-key",
        apiKeyVar = entry.defaultApiKeyVar.orEmpty(),
        // No service is ever picked for the operator.
        subProvider = "",
    ).also {
        openForm = it
        closeRemoval()
        accountError = null
        rowErrors.clear()
        rowCommands.clear()
    }

    fun resetForm() {
        openForm = null
        closeRemoval()
        accountError = null
        rowErrors.clear()
        rowCommands.clear()
    }

    fun load(forceRefresh: Boolean = false) {
        scope.launch { reload(forceRefresh, clearError = true) }
    }

    /** True: the overview was read. */
    private suspend fun reload(forceRefresh: Boolean = false, clearError: Boolean = false): Boolean {
        val target = origin ?: return false
        var read = false
        if (overview == null) {
            loading = true
            error = null
        }
        when (val res = source.overview(target, forceRefresh)) {
            is SecurityResult.Ok -> {
                read = true
                unsupported = false
                if (clearError) error = null
                accept(res.value)
            }
            else -> {
                if (isAbsent(res)) unsupported = true
                val code = (res as? SecurityResult.Unavailable)?.code ?: (res as? SecurityResult.Refused)?.code
                error = if (code != null) tr("Could not load providers ({code}).", "code" to code) else errorText(res, tr("Could not load providers."))
            }
        }
        loading = false
        return read
    }

    /** An overview the server just sent. */
    private fun accept(data: ProviderCliOverview) {
        overview = data
        settleRemovals(data)
        ensureInstallPolling(data)
    }

    private fun settleRemovals(data: ProviderCliOverview) {
        openRemovals.entries.toList().forEach { (provider, open) ->
            val job = data.providers.firstOrNull { it.id == provider }?.installJob
            // Still on it: the server may yet refuse, so keep watching a lost one.
            if (open.lost && job != null && isThisRemoval(job, open.before) && job.running) {
                clearLinkLost()
                return@forEach
            }
            openRemovals.remove(provider)
            if (!open.lost) return@forEach
            // A row that left, or this removal's own finished job, says the outcome itself.
            if (job == null || isThisRemoval(job, open.before)) clearLinkLost() else error = NodesCopy.LINK_LOST
        }
    }

    /** A running removal, or one started since the key was pressed; an older finished one is not this one. */
    private fun isThisRemoval(job: ProviderCliInstallJob, before: Long?): Boolean =
        job.action == "remove" && (job.running || (job.startedAt != null && job.startedAt != before))

    private fun clearLinkLost() {
        if (error == NodesCopy.LINK_LOST) error = null
    }

    private fun isAbsent(res: SecurityResult<*>): Boolean =
        (res is SecurityResult.Unavailable && res.code == 404) || (res is SecurityResult.Refused && res.code == 404)

    fun checkAll() {
        val target = origin ?: return
        scope.launch {
            checkingAll = true
            error = null
            when (val res = source.check(target, null)) {
                is SecurityResult.Ok -> {
                    accept(res.value)
                    onHostChanged()
                }
                else -> error = errorText(res, tr("Version check failed."))
            }
            checkingAll = false
        }
    }

    fun checkProvider(provider: String, onlyIfUnchecked: Boolean = false) {
        val target = origin ?: return
        if (onlyIfUnchecked) {
            val existing = overview?.providers?.firstOrNull { it.id == provider }
            if (existing?.lastCheckedAt != null || !checkedProviders.add(provider)) return
        }
        scope.launch {
            checkingProvider = provider
            error = null
            when (val res = source.check(target, provider)) {
                is SecurityResult.Ok -> {
                    accept(res.value)
                    onHostChanged()
                }
                else -> error = errorText(res, tr("Could not check {provider}.", "provider" to provider))
            }
            checkingProvider = null
        }
    }

    fun installOrUpdate(provider: String, action: String) {
        val target = origin ?: return
        if (installRequests[provider] == true) return
        installRequests[provider] = true
        scope.launch {
            error = null
            when (val res = source.installOrUpdate(target, provider, action)) {
                is SecurityResult.Ok -> {
                    if (!res.value.ok && !res.value.message.isNullOrBlank()) {
                        error = res.value.message
                    }
                    reload()
                    onHostChanged()
                }
                else -> error = errorText(res, tr("Could not start installation."))
            }
            installRequests[provider] = false
        }
    }

    /** Opens the removal panel over what detection finds now, not what it found when the page was opened. */
    fun openRemoval(provider: String) {
        error = null
        removalChanged = false
        removing = provider
        checkingRemoval = true
        val read = ++removalRead
        scope.launch {
            reload(forceRefresh = true)
            if (read == removalRead) checkingRemoval = false
        }
    }

    fun closeRemoval() {
        removing = null
        removalChanged = false
    }

    /**
     * One press, one POST. No answer (a timeout, a lost connection) is never a reason to send it again: the
     * overview is read, and only what it shows of this removal is said.
     */
    fun remove(provider: String, info: ProviderCliRemove) {
        val target = origin ?: return
        if (!info.removable || removeRequests[provider] == true) return
        removeRequests[provider] = true
        val entry = overview?.providers?.firstOrNull { it.id == provider }
        removedLabels[provider] = entry?.label ?: provider
        val before = entry?.installJob?.startedAt
        openRemovals.remove(provider)
        error = null
        removalChanged = false
        scope.launch {
            val res = source.remove(target, provider, info)
            val read = reload()
            val answer = (res as? SecurityResult.Ok)?.value
            if (answer?.code == ProviderCliRemoveAck.CHANGED) {
                if (removing == provider) removalChanged = true
            } else {
                if (removing == provider) closeRemoval()
                when {
                    answer != null && !answer.ok -> error = answer.message ?: tr("Could not remove it.")
                    answer != null -> if (!read) readOn(provider, answer.job, OpenRemoval(before, lost = false))
                    !read && res is SecurityResult.Unavailable -> {
                        error = NodesCopy.LINK_LOST
                        readOn(provider, null, OpenRemoval(before, lost = true))
                    }
                    else -> {
                        val job = overview?.providers?.firstOrNull { it.id == provider }?.installJob
                        if (job != null && isThisRemoval(job, before)) {
                            if (job.running) openRemovals[provider] = OpenRemoval(before, lost = true)
                        } else if (job != null || !read) {
                            error = errorText(res, tr("Could not remove it."))
                        }
                    }
                }
                onHostChanged()
            }
            removeRequests[provider] = false
        }
    }

    /** The read after a removal failed: show the job the answer carried, if any, and read until the server answers. */
    private fun readOn(provider: String, job: ProviderCliInstallJob?, open: OpenRemoval) {
        if (!open.lost) error = null
        openRemovals[provider] = open
        val shown = overview ?: return
        val next = if (job == null) shown else shown.copy(providers = shown.providers.map { if (it.id == provider) it.copy(installJob = job) else it })
        overview = next
        ensureInstallPolling(next)
    }

    fun removedLabel(provider: String): String = removedLabels[provider] ?: provider

    /**
     * A row can leave the list with its removal (Gemini CLI is listed only where installed): its outcome is then
     * read from the job itself, until the job ends. Runs for as long as the caller's page is up.
     */
    suspend fun followDeparted(provider: String) {
        val target = origin ?: return
        if (departedJob?.provider != provider) departedJob = null
        var wait = PROVIDER_POLL_MS
        while (true) {
            visible.first { it }
            val res = source.installJob(target, provider)
            if (res is SecurityResult.Ok) {
                departedJob = res.value
                if (!res.value.running) break
                wait = PROVIDER_POLL_MS
            } else {
                if (isAbsent(res)) return
                wait = (wait * 2).coerceAtMost(PROVIDER_POLL_MAX_MS)
            }
            delay(wait)
        }
        if (departedJob?.action == "remove") onHostChanged()
    }

    fun updateAll() {
        val target = origin ?: return
        scope.launch {
            updatingAll = true
            error = null
            when (val res = source.updateAll(target)) {
                is SecurityResult.Ok -> {
                    accept(res.value)
                    onHostChanged()
                }
                else -> error = errorText(res, tr("Could not start updates."))
            }
            updatingAll = false
        }
    }

    fun refreshModels(provider: String? = null) {
        val target = origin ?: return
        scope.launch {
            refreshingModels = true
            error = null
            when (val res = source.refreshModels(target, provider)) {
                is SecurityResult.Ok -> overview = res.value
                else -> error = errorText(res, tr("Could not refresh models."))
            }
            refreshingModels = false
        }
    }

    fun addAccount(
        provider: String,
        label: String,
        authKind: String,
        apiKey: String? = null,
        apiKeyEnvVar: String? = null,
        subProvider: String? = null,
        onCreated: (String?) -> Unit = {},
    ) {
        val target = origin ?: return
        accountBusy = true
        accountError = null
        // A sign-in account of a service tool names its service later, in the sheet.
        val service = subProvider.takeUnless { authKind == "oauth" && connectsServices(provider) }
        scope.launch {
            when (val res = source.addAccount(target, provider, label, authKind, apiKey, apiKeyEnvVar, service)) {
                is SecurityResult.Ok -> {
                    if (res.value.ok) {
                        val createdId = res.value.accountId
                        load(false)
                        onCreated(createdId)
                        if (authKind == "oauth" && createdId != null) {
                            if (connectsServices(provider)) openForm?.takeIf { it.provider == provider }?.let { openConnect(it, createdId) }
                            else startLogin(provider, createdId, subProvider)
                        }
                    } else {
                        accountError = res.value.message ?: tr("Could not add account.")
                    }
                }
                else -> accountError = errorText(res, tr("Could not add account."))
            }
            accountBusy = false
        }
    }

    fun updateAccountApiKey(provider: String, accountId: String, apiKey: String, onDone: () -> Unit = {}) {
        val target = origin ?: return
        accountBusy = true
        accountError = null
        scope.launch {
            when (val res = source.updateAccountApiKey(target, provider, accountId, apiKey)) {
                is SecurityResult.Ok -> {
                    if (res.value.ok) {
                        load(false)
                        onDone()
                    } else {
                        accountError = res.value.message ?: tr("Could not update API key.")
                    }
                }
                else -> accountError = errorText(res, tr("Could not update API key."))
            }
            accountBusy = false
        }
    }

    fun removeAccount(provider: String, accountId: String) {
        val target = origin ?: return
        accountBusy = true
        scope.launch {
            if (accountAction("$provider:$accountId", tr("Could not remove the account.")) { source.removeAccount(target, provider, accountId) }) reload()
            accountBusy = false
        }
    }

    /** A sign-out or removal; a refusal or a lost request is kept on the account's row (web `runAccountAction`). */
    private suspend fun accountAction(key: String, failure: String, send: suspend () -> SecurityResult<ProviderCliActionAck>): Boolean {
        rowErrors.remove(key)
        rowCommands.remove(key)
        val res = send()
        if (res is SecurityResult.Ok && res.value.ok) return true
        val reason = when (res) {
            is SecurityResult.Ok -> res.value.message ?: "(200)"
            is SecurityResult.Refused -> res.message.ifBlank { "(${res.code})" }
            is SecurityResult.OwnerSignInNeeded -> res.message.ifBlank { "(403)" }
            // No origin: the app holds no sign-in, so nothing was sent.
            is SecurityResult.SignedOut -> if (res.origin != null) "(401)" else errorText(res, "")
            is SecurityResult.Unavailable -> res.code?.let { "($it)" } ?: NO_ANSWER
            else -> NO_ANSWER
        }
        rowErrors[key] = "$failure $reason"
        if (res is SecurityResult.Ok) res.value.command?.let { rowCommands[key] = it }
        return false
    }

    fun checkAccountStatus(provider: String, accountId: String) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        scope.launch {
            checkingAccountStatus[key] = true
            when (val res = source.accountStatus(target, provider, accountId)) {
                is SecurityResult.Ok -> accountStatuses[key] = res.value
                else -> accountStatuses[key] = ProviderCliAccountStatus(false, false, null, null, null, errorText(res, tr("Status check failed.")), unverified = true)
            }
            checkingAccountStatus[key] = false
        }
    }

    fun openConnect(form: ProviderCliForm, accountId: String) {
        form.connecting = accountId
        form.closeConfirm()
        checkAccountStatus(form.provider, accountId)
    }

    /** A link pick signs this account in; a key pick opens the new-account form for that service. */
    fun pickService(form: ProviderCliForm, accountId: String, accountName: String, service: ProviderCliSubProvider, byKey: Boolean) {
        form.connecting = null
        if (byKey) {
            // Another service never keeps what was typed for the last one.
            if (form.subProvider != service.id) form.label = ""
            form.apiKey = ""
            form.keyPickFrom = accountName
            form.adding = true
            accountError = null
            form.authKind = "api-key"
            form.subProvider = service.id
            form.apiKeyVar = service.apiKeyVar.orEmpty()
            form.keyPick = service
            return
        }
        loginServices["${form.provider}:$accountId"] = service
        startLogin(form.provider, accountId, service.id)
    }

    fun startLogin(provider: String, accountId: String, subProvider: String? = null) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        loginPollJobs.remove(key)?.cancel()
        val attempt = nextAttempt(key)
        replacedLogins.remove(key)
        logins[key] = ProviderCliLoginState(true, "pending-url", null, null, null, null)
        scope.launch {
            val res = source.startLogin(target, provider, accountId, subProvider)
            // Cancelled, or another one started meanwhile.
            if (key !in logins || loginAttempts[key] != attempt) return@launch
            if (res is SecurityResult.Ok) {
                applyLogin(provider, accountId, res.value)
                // A refused start leaves no session on the server: polling it would only answer "idle".
                if (loginActive(logins[key]?.status)) startLoginPolling(provider, accountId)
            } else {
                logins[key] = ProviderCliLoginState(false, "error", null, null, null, errorText(res, tr("Could not start sign-in.")))
            }
        }
    }

    /** A status read keeps what an earlier answer carried (web providers-settings.tsx:540-552). */
    private fun applyLogin(provider: String, accountId: String, incoming: ProviderCliLoginState) {
        val key = "$provider:$accountId"
        val cur = logins[key] ?: return
        if (connectsServices(provider) && replaced(cur, incoming)) {
            // The server's answer names no service: a sign-in started elsewhere is never shown under this one's heading.
            loginPollJobs.remove(key)?.cancel()
            replacedLogins.add(key)
            logins[key] = ProviderCliLoginState(false, "error", null, null, null, LOGIN_GONE)
            return
        }
        logins[key] = if (incoming.status == "idle" && loginActive(cur.status)) {
            cur.copy(status = "error", error = incoming.error ?: cur.error ?: LOGIN_GONE)
        } else {
            incoming.copy(
                url = incoming.url ?: cur.url,
                userCode = incoming.userCode ?: cur.userCode,
                detail = incoming.detail ?: cur.detail,
                error = incoming.error ?: cur.error,
            )
        }
        if (incoming.status == "success" && cur.status != "success") {
            scope.launch { reload() }
            checkAccountStatus(provider, accountId)
        }
    }

    /** One sign-in never changes its link or code, nor goes back to waiting for one. */
    private fun replaced(cur: ProviderCliLoginState, next: ProviderCliLoginState): Boolean {
        fun other(a: String?, b: String?) = a != null && b != null && !a.startsWith(b) && !b.startsWith(a)
        return other(cur.url, next.url) || other(cur.userCode, next.userCode) || (cur.url != null && next.status == "pending-url" && cur.status != "pending-url")
    }

    fun submitLoginCode(provider: String, accountId: String, code: String, onAccepted: () -> Unit = {}) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        logins[key]?.let { logins[key] = it.copy(error = null) }
        val attempt = loginAttempts[key]
        scope.launch {
            val res = source.submitLoginCode(target, provider, accountId, code)
            if (loginAttempts[key] != attempt) return@launch
            val failure = when {
                res !is SecurityResult.Ok -> errorText(res, tr("Could not submit code."))
                !res.value.ok -> res.value.message ?: tr("Could not submit code.")
                else -> null
            }
            if (failure == null) {
                forgetCode(provider, accountId)
                onAccepted()
            } else logins[key]?.let { logins[key] = it.copy(error = failure) }
        }
    }

    /** Stops the box on this phone: its poll, its typed code, and any answer still on the way. */
    private fun forgetLogin(provider: String, accountId: String) {
        val key = "$provider:$accountId"
        nextAttempt(key)
        loginPollJobs.remove(key)?.cancel()
        logins.remove(key)
        forgetCode(provider, accountId)
    }

    fun cancelLogin(provider: String, accountId: String, then: () -> Unit = {}) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        forgetLogin(provider, accountId)
        // The DELETE names only the account, so after a replacement it would stop the other sign-in.
        if (replacedLogins.remove(key)) return then()
        val attempt = loginAttempts[key]
        scope.launch {
            source.cancelLogin(target, provider, accountId)
            // A sign-in started meanwhile keeps the screen.
            if (loginAttempts[key] == attempt) then()
        }
    }

    fun logoutAccount(provider: String, accountId: String, subProvider: String? = null) {
        val target = origin ?: return
        // What a finished sign-in left on screen is no longer true after a sign-out.
        forgetLogin(provider, accountId)
        scope.launch {
            if (!accountAction("$provider:$accountId", tr("Could not sign out.")) { source.logoutAccount(target, provider, accountId, subProvider) }) return@launch
            load(false)
            checkAccountStatus(provider, accountId)
        }
    }

    private fun startLoginPolling(provider: String, accountId: String) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        loginPollJobs.remove(key)?.cancel()
        loginPollJobs[key] = scope.launch {
            var wait = PROVIDER_POLL_MS
            while (loginActive(logins[key]?.status)) {
                delay(wait)
                // Only while the section is started (web: unmount clears the poll); back from the browser it reads at once.
                visible.first { it }
                val res = source.pollLogin(target, provider, accountId)
                // As the GitHub device poll: 2 s after a failed read.
                wait = if (res is SecurityResult.Ok) PROVIDER_POLL_MS else LOGIN_RETRY_MS
                if (res is SecurityResult.Ok) applyLogin(provider, accountId, res.value)
            }
            loginPollJobs.remove(key)
        }
    }

    private fun ensureInstallPolling(data: ProviderCliOverview) {
        val anyRunning = data.providers.any { it.installJob.running }
        if (!anyRunning && openRemovals.isEmpty()) {
            installPollJob?.cancel()
            installPollJob = null
            return
        }
        if (installPollJob?.isActive == true) return
        val target = origin ?: return
        installPollJob = scope.launch {
            var wait = PROVIDER_POLL_MS
            while (true) {
                delay(wait)
                visible.first { it }
                val res = source.overview(target, false)
                if (res is SecurityResult.Ok) {
                    wait = PROVIDER_POLL_MS
                    overview = res.value
                    settleRemovals(res.value)
                    if (res.value.providers.none { it.installJob.running }) break
                } else {
                    wait = (wait * 2).coerceAtMost(PROVIDER_POLL_MAX_MS)
                }
            }
            installPollJob = null
            onHostChanged()
        }
    }

    fun close() {
        installPollJob?.cancel()
        loginPollJobs.values.forEach { it.cancel() }
        loginPollJobs.clear()
        openForm = null
        accessForms.clear()
        chatForms.clear()
        job.cancel()
    }

    private fun errorText(res: SecurityResult<*>, fallback: String): String = when (res) {
        is SecurityResult.SignedOut -> tr("Signed out — sign in again to manage providers.")
        is SecurityResult.OwnerSignInNeeded -> tr("Owner sign-in is required to manage providers.")
        is SecurityResult.Refused -> res.message.ifBlank { fallback }
        else -> fallback
    }
}

internal class ProviderCliViewModel(
    private val source: ProviderCliSource,
    initial: GitHubIdentity,
    identities: Flow<GitHubIdentity>,
) : ViewModel() {
    private var current = initial
    /** What each chat's signed-out notice holds, by session: kept over rotation and a switch of chats, not over process death. */
    val chatNotices = mutableStateMapOf<String, ChatNotice>()
    var controller: ProviderCliController by mutableStateOf(ProviderCliController(source, initial.origin, viewModelScope))
        private set

    init {
        viewModelScope.launch {
            identities.distinctUntilChanged().collect { identity ->
                if (identity == current) return@collect
                current = identity
                controller.close()
                chatNotices.clear()
                controller = ProviderCliController(source, identity.origin, viewModelScope)
            }
        }
    }

    override fun onCleared() {
        controller.close()
    }
}
