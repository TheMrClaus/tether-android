package com.tether.app.ui.settings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tether.app.client.ProviderCliAccountStatus
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ProviderCliOverview
import com.tether.app.client.ProviderCliSource
import com.tether.app.client.SecurityResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val PROVIDER_POLL_MS = 1500L

data class ProviderCliBinding(val controller: ProviderCliController?) {
    companion object {
        val None = ProviderCliBinding(null)
    }
}

@Stable
class ProviderCliController(
    private val source: ProviderCliSource,
    val origin: String?,
    parent: CoroutineScope,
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

    val accountStatuses = mutableStateMapOf<String, ProviderCliAccountStatus>()
    val checkingAccountStatus = mutableStateMapOf<String, Boolean>()
    val logins = mutableStateMapOf<String, ProviderCliLoginState>()

    fun load(forceRefresh: Boolean = false) {
        val target = origin ?: return
        scope.launch {
            if (overview == null) loading = true
            when (val res = source.overview(target, forceRefresh)) {
                is SecurityResult.Ok -> {
                    overview = res.value
                    error = null
                    ensureInstallPolling(res.value)
                }
                else -> error = errorText(res, "Could not load providers.")
            }
            loading = false
        }
    }

    fun checkAll() {
        val target = origin ?: return
        scope.launch {
            checkingAll = true
            error = null
            when (val res = source.check(target, null)) {
                is SecurityResult.Ok -> {
                    overview = res.value
                    ensureInstallPolling(res.value)
                }
                else -> error = errorText(res, "Version check failed.")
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
                    overview = res.value
                    ensureInstallPolling(res.value)
                }
                else -> error = errorText(res, "Could not check $provider.")
            }
            checkingProvider = null
        }
    }

    fun installOrUpdate(provider: String, action: String) {
        val target = origin ?: return
        scope.launch {
            error = null
            when (val res = source.installOrUpdate(target, provider, action)) {
                is SecurityResult.Ok -> {
                    if (!res.value.ok && !res.value.message.isNullOrBlank()) {
                        error = res.value.message
                    }
                    load(false)
                }
                else -> error = errorText(res, "Could not start installation.")
            }
        }
    }

    fun updateAll() {
        val target = origin ?: return
        scope.launch {
            updatingAll = true
            error = null
            when (val res = source.updateAll(target)) {
                is SecurityResult.Ok -> {
                    overview = res.value
                    ensureInstallPolling(res.value)
                }
                else -> error = errorText(res, "Could not start updates.")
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
                else -> error = errorText(res, "Could not refresh models.")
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
        scope.launch {
            accountBusy = true
            accountError = null
            when (val res = source.addAccount(target, provider, label, authKind, apiKey, apiKeyEnvVar, subProvider)) {
                is SecurityResult.Ok -> {
                    if (res.value.ok) {
                        val createdId = res.value.accountId
                        load(false)
                        onCreated(createdId)
                        if (authKind == "oauth" && createdId != null) {
                            startLogin(provider, createdId, subProvider)
                        }
                    } else {
                        accountError = res.value.message ?: "Could not add account."
                    }
                }
                else -> accountError = errorText(res, "Could not add account.")
            }
            accountBusy = false
        }
    }

    fun updateAccountApiKey(provider: String, accountId: String, apiKey: String, onDone: () -> Unit = {}) {
        val target = origin ?: return
        scope.launch {
            accountBusy = true
            accountError = null
            when (val res = source.updateAccountApiKey(target, provider, accountId, apiKey)) {
                is SecurityResult.Ok -> {
                    if (res.value.ok) {
                        load(false)
                        onDone()
                    } else {
                        accountError = res.value.message ?: "Could not update API key."
                    }
                }
                else -> accountError = errorText(res, "Could not update API key.")
            }
            accountBusy = false
        }
    }

    fun removeAccount(provider: String, accountId: String) {
        val target = origin ?: return
        scope.launch {
            accountBusy = true
            accountError = null
            when (val res = source.removeAccount(target, provider, accountId)) {
                is SecurityResult.Ok -> load(false)
                else -> accountError = errorText(res, "Could not remove account.")
            }
            accountBusy = false
        }
    }

    fun checkAccountStatus(provider: String, accountId: String) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        scope.launch {
            checkingAccountStatus[key] = true
            when (val res = source.accountStatus(target, provider, accountId)) {
                is SecurityResult.Ok -> accountStatuses[key] = res.value
                else -> accountStatuses[key] = ProviderCliAccountStatus(false, false, null, null, null, errorText(res, "Check failed."))
            }
            checkingAccountStatus[key] = false
        }
    }

    fun startLogin(provider: String, accountId: String, subProvider: String? = null) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        scope.launch {
            logins[key] = ProviderCliLoginState(true, "pending-url", null, null, "Starting sign-in…", null)
            when (val res = source.startLogin(target, provider, accountId, subProvider)) {
                is SecurityResult.Ok -> {
                    logins[key] = res.value
                    startLoginPolling(provider, accountId)
                }
                else -> logins[key] = ProviderCliLoginState(false, "error", null, null, null, errorText(res, "Could not start sign-in."))
            }
        }
    }

    fun submitLoginCode(provider: String, accountId: String, code: String) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        scope.launch {
            when (val res = source.submitLoginCode(target, provider, accountId, code)) {
                is SecurityResult.Ok -> {
                    if (!res.value.ok) {
                        val cur = logins[key]
                        if (cur != null) logins[key] = cur.copy(error = res.value.message ?: "Could not submit code.")
                    }
                }
                else -> {
                    val cur = logins[key]
                    if (cur != null) logins[key] = cur.copy(error = errorText(res, "Could not submit code."))
                }
            }
        }
    }

    fun cancelLogin(provider: String, accountId: String) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        loginPollJobs.remove(key)?.cancel()
        logins.remove(key)
        scope.launch { source.cancelLogin(target, provider, accountId) }
    }

    fun logoutAccount(provider: String, accountId: String) {
        val target = origin ?: return
        scope.launch {
            source.logoutAccount(target, provider, accountId)
            load(false)
            checkAccountStatus(provider, accountId)
        }
    }

    private fun startLoginPolling(provider: String, accountId: String) {
        val target = origin ?: return
        val key = "$provider:$accountId"
        loginPollJobs.remove(key)?.cancel()
        loginPollJobs[key] = scope.launch {
            while (true) {
                delay(PROVIDER_POLL_MS)
                val res = source.pollLogin(target, provider, accountId)
                if (res is SecurityResult.Ok) {
                    logins[key] = res.value
                    if (res.value.status == "success") {
                        load(false)
                        checkAccountStatus(provider, accountId)
                        break
                    }
                    if (res.value.status == "error" || res.value.status == "idle") break
                }
            }
            loginPollJobs.remove(key)
        }
    }

    private fun ensureInstallPolling(data: ProviderCliOverview) {
        val anyRunning = data.providers.any { it.installJob.running }
        if (!anyRunning) {
            installPollJob?.cancel()
            installPollJob = null
            return
        }
        if (installPollJob?.isActive == true) return
        val target = origin ?: return
        installPollJob = scope.launch {
            while (true) {
                delay(PROVIDER_POLL_MS)
                val res = source.overview(target, false)
                if (res is SecurityResult.Ok) {
                    overview = res.value
                    if (res.value.providers.none { it.installJob.running }) break
                }
            }
            installPollJob = null
        }
    }

    fun close() {
        installPollJob?.cancel()
        loginPollJobs.values.forEach { it.cancel() }
        loginPollJobs.clear()
        job.cancel()
    }

    private fun errorText(res: SecurityResult<*>, fallback: String): String = when (res) {
        is SecurityResult.SignedOut -> "Signed out — sign in again to manage providers."
        is SecurityResult.OwnerSignInNeeded -> "Owner sign-in is required to manage providers."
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
    var controller: ProviderCliController by mutableStateOf(ProviderCliController(source, initial.origin, viewModelScope))
        private set

    init {
        viewModelScope.launch {
            identities.distinctUntilChanged().collect { identity ->
                if (identity == current) return@collect
                current = identity
                controller.close()
                controller = ProviderCliController(source, identity.origin, viewModelScope)
            }
        }
    }

    override fun onCleared() {
        controller.close()
    }
}
