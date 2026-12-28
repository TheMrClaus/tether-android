package com.tether.app.ui.settings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.client.AccountUsage
import com.tether.app.client.ClaudeAccount
import com.tether.app.client.ClaudeAccountsJson
import com.tether.app.client.ClaudeLoginCode
import com.tether.app.client.ClaudeLoginLink
import com.tether.app.client.ClaudeYearToken
import com.tether.app.client.ClaudeYearTokenActions
import com.tether.app.client.ClaudeYearTokenSecret
import com.tether.app.client.ClaudeYearTokenState
import com.tether.app.client.ClaudeYearTokenStatus
import com.tether.app.client.LabelText
import com.tether.app.client.SecurityResult
import com.tether.app.client.UsageCall
import com.tether.app.client.UsageSource
import com.tether.app.protocol.i18n.tr
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class YearTokenStep { Starting, PendingUrl, AwaitingCode, Checking, ConfirmAccount, Success, Error }

data class YearTokenPanel(
    val step: YearTokenStep,
    val link: ClaudeLoginLink? = null,
    val linkRefused: Boolean = false,
    val message: String? = null,
    /** The server's name for this flow, sent back with code and confirm; null: it sent none. */
    val flowId: String? = null,
)

/** The goldens' seam: with it nothing is read or sent on opening. */
data class YearTokenSeed(
    val readings: Map<String, AccountUsage> = emptyMap(),
    val flows: Map<String, YearTokenPanel> = emptyMap(),
    val replacing: String? = null,
    val removing: String? = null,
    val pasting: String? = null,
)

object YearTokenCopy {
    val TITLE: String get() = tr("One-year token")
    val NONE: String get() = tr("No one-year token.")
    val READING: String get() = tr("Reading…")
    val UNREAD: String get() = tr("Tether could not read the token's end date.")
    val EXPLAIN: String get() = tr("Tether uses it by itself when the normal sign-in has ended. While it is in use, Remote Control " +
        "and claude.ai connectors do not work and limits are as of the last answer. Use a browser signed in to this account.")
    val MAKE: String get() = tr("Make one")
    val PASTE: String get() = tr("Paste one")
    val REPLACE: String get() = tr("Replace")
    val REMOVE: String get() = tr("Remove")
    val CONFIRM_REMOVE: String get() = tr("Confirm remove")
    val KEEP: String get() = tr("Keep it")
    val CANCEL: String get() = tr("Cancel")
    val CLOSE: String get() = tr("Close")
    val SAVE: String get() = tr("Save")
    val SUBMIT: String get() = tr("Submit")
    val USE_ANYWAY: String get() = tr("Use it anyway")
    val SETUP: String get() = tr("Token setup")
    val STARTING: String get() = tr("Starting…")
    val WAITING: String get() = tr("Waiting for the link…")
    val PASTE_CODE: String get() = tr("Open the link, approve, then paste the code.")
    val CHECKING: String get() = tr("Checking…")
    val OTHER_ACCOUNT: String get() = tr("This token may belong to another account.")
    val SAVED: String get() = tr("The one-year token is saved.")
    val FAILED: String get() = tr("The token could not be set up.")
    val GONE: String get() = tr("The token setup is no longer running. Start it again.")
    val TOKEN: String get() = tr("Token")
    val MADE_ON: String get() = tr("Day it was made (YYYY-MM-DD)")
    val BAD_DATE: String get() = tr("Use the form YYYY-MM-DD, not later than today.")
    val OLD_DATE: String get() = tr("The day cannot be more than 365 days back.")
    val REMOVE_FAILED: String get() = tr("The token was not removed.")
    fun removeQuestion(title: String) = tr("Remove the one-year token of {title}?", "title" to title)
}

/**
 * The one-year tokens of the Claude accounts for ONE server ([origin]). What each account holds comes
 * from `GET /api/usage/accounts`; the changes go to the year-token routes. A server is taken to know
 * tokens when an account's reading carries the fields or its poll route answers: else nothing is drawn.
 *
 * A pasted token and a code live only in [pasted] and [codes] (plain state, never saved), and go once
 * sent, on cancel and when the screen is left. Leaving ends the polls and tells the server nothing (only
 * Cancel does, as for the sign-in); a flow still running is picked up again by [look].
 */
@Stable
class ClaudeYearTokenController(
    private val actions: ClaudeYearTokenActions,
    private val usage: UsageSource,
    val origin: String?,
    parent: CoroutineScope,
    private val seed: YearTokenSeed? = null,
    private val pace: LoginPollPace = LoginPollPace(),
    private val today: () -> String = { LocalDate.now().toString() },
    val now: () -> Long = System::currentTimeMillis,
) {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)

    var readings: Map<String, AccountUsage> by mutableStateOf(seed?.readings.orEmpty())
        private set
    /** A usage read has ended; [unread] says it gave nothing. */
    var loaded: Boolean by mutableStateOf(seed != null)
        private set
    var unread: Boolean by mutableStateOf(false)
        private set
    private var answered: Set<String> by mutableStateOf(emptySet())
    /** The token a flow route's answer named; drawn while there is no usage reading for the account. */
    var polled: Map<String, ClaudeYearToken> by mutableStateOf(emptyMap())
        private set
    var flows: Map<String, YearTokenPanel> by mutableStateOf(seed?.flows.orEmpty())
        private set
    var replacing: String? by mutableStateOf(seed?.replacing)
        private set
    var removing: String? by mutableStateOf(seed?.removing)
        private set
    var pasting: String? by mutableStateOf(seed?.pasting)
        private set
    var pasted: String by mutableStateOf("")
        private set
    var madeOn: String by mutableStateOf("")
    private var offeredDay = ""
    var codes: Map<String, String> by mutableStateOf(emptyMap())
        private set
    var lines: Map<String, String> by mutableStateOf(emptyMap())
        private set
    private var busy: Set<String> by mutableStateOf(emptySet())

    private val generations = HashMap<String, Int>()
    private val polling = HashMap<String, Job>()
    private val looked = HashSet<String>()
    private var reads = 0

    /** The account's id on the token routes and in the usage answer: the host login is "default". */
    fun tokenId(account: ClaudeAccount): String {
        val hostLike = account.id == ClaudeAccountsPresentation.HOST_DEFAULT_ID ||
            (account.imported && !account.managed && account.syncEligible)
        if (!hostLike) return account.id
        return if (account.id in readings && "default" !in readings) account.id else "default"
    }

    fun supported(id: String): Boolean =
        id in answered || readings[id]?.let { it.yearToken != null || it.credentialInUse != null } == true

    fun busy(id: String): Boolean = id in busy

    fun loadUsage() {
        val o = origin ?: return
        if (seed != null) return
        val read = ++reads
        scope.launch {
            val r = usage.accounts(o, null)
            if (read != reads) return@launch
            if (r is UsageCall.Ok && r.origin == o) {
                readings = r.value.claude.associateBy { it.id }
                unread = false
            } else {
                unread = true
            }
            loaded = true
        }
    }

    /** Once per account: does the server know tokens, and is a flow already running for it? */
    fun look(id: String) {
        val o = origin ?: return
        if (seed != null || !ClaudeAccountsJson.isAccountId(id) || !looked.add(id)) return
        val before = generations[id]
        scope.launch {
            val r = actions.poll(o, id)
            if (r !is SecurityResult.Ok || !mine(r)) return@launch
            answered = answered + id
            note(id, r.value)
            val live = when (r.value.status) {
                ClaudeYearTokenStatus.PendingUrl, ClaudeYearTokenStatus.AwaitingCode,
                ClaudeYearTokenStatus.Checking, ClaudeYearTokenStatus.ConfirmAccount,
                -> true
                else -> false
            }
            if (live && generations[id] == before && id !in flows) {
                flows = flows + (id to YearTokenPanel(YearTokenStep.Starting))
                apply(id, r.value)
                ensurePolling(o, id)
            }
        }
    }

    // ---- what the operator does ----------------------------------------------------------------

    fun askReplace(id: String) {
        removing = null
        replacing = id
    }

    fun askRemove(id: String) {
        replacing = null
        closeDrafts()
        removing = id
    }

    fun dismiss(id: String) {
        if (replacing == id) replacing = null
        if (removing == id) removing = null
        if (pasting == id) closeDrafts()
    }

    /** A finished flow's Close. */
    fun closeFlow(id: String) {
        stop(id)
    }

    fun openPaste(id: String) {
        removing = null
        pasting = id
        pasted = ""
        offeredDay = today()
        madeOn = offeredDay
        lines = lines - id
    }

    fun editPaste(text: String) {
        if (pasting == null) return
        pasted = text
    }

    /** Leaving the account: the pasted token and the form go. */
    fun closeDrafts() {
        pasting = null
        pasted = ""
    }

    fun editCode(id: String, text: String) {
        if (id in flows) codes = codes + (id to text)
    }

    fun start(id: String): Boolean {
        val o = origin ?: return false
        if (running(id) || id in busy) return false
        stop(id)
        replacing = null
        closeDrafts()
        lines = lines - id
        val gen = generations.getValue(id)
        flows = flows + (id to YearTokenPanel(YearTokenStep.Starting))
        send(o, id, gen) { actions.start(o, id) }
        return true
    }

    fun paste(id: String): Boolean {
        val o = origin ?: return false
        if (pasting != id || pasted.isBlank() || id in busy) return false
        val day = madeOn.trim()
        val parsed = runCatching { LocalDate.parse(day) }.getOrNull()
        val date = LocalDate.parse(today())
        if (parsed == null || parsed.isAfter(date)) {
            lines = lines + (id to YearTokenCopy.BAD_DATE)
            return false
        }
        if (parsed.isBefore(date.minusDays(MAX_DAYS_BACK))) {
            lines = lines + (id to YearTokenCopy.OLD_DATE)
            return false
        }
        // The offered day left as it was (or today) is not a day the operator stated: the server takes its own.
        val stated = day.takeUnless { it == offeredDay || it == date.toString() }
        val secret = ClaudeYearTokenSecret(pasted)
        stop(id)
        closeDrafts()
        replacing = null
        lines = lines - id
        flows = flows + (id to YearTokenPanel(YearTokenStep.Checking))
        send(o, id, generations.getValue(id)) { actions.paste(o, id, secret, stated) }
        return true
    }

    fun submitCode(id: String): Boolean {
        val o = origin ?: return false
        val text = codes[id]?.trim().orEmpty()
        if (text.isEmpty() || !running(id) || id in busy) return false
        codes = codes - id
        lines = lines - id
        val flowId = flows[id]?.flowId
        send(o, id, generations[id] ?: 0, after = YearTokenStep.Checking, keepOn = { true }) {
            actions.submitCode(o, id, ClaudeLoginCode(text), flowId)
        }
        return true
    }

    fun confirm(id: String): Boolean {
        val o = origin ?: return false
        if (flows[id]?.step != YearTokenStep.ConfirmAccount || id in busy) return false
        lines = lines - id
        val flowId = flows[id]?.flowId
        send(o, id, generations[id] ?: 0, after = YearTokenStep.Checking, keepOn = { it.code == 409 }) {
            actions.confirm(o, id, flowId)
        }
        return true
    }

    fun cancel(id: String) {
        val o = origin ?: return
        if (id !in flows) return
        val flowId = flows[id]?.flowId
        stop(id)
        lines = lines - id
        scope.launch {
            try {
                actions.cancel(o, id, flowId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // best effort
            }
        }
    }

    fun remove(id: String): Boolean {
        val o = origin ?: return false
        if (removing != id || id in busy) return false
        removing = null
        stop(id)
        lines = lines - id
        busy = busy + id
        scope.launch {
            try {
                val r = actions.remove(o, id)
                if (!mine(r)) return@launch
                if (r is SecurityResult.Ok) {
                    answered = answered + id
                    polled = polled - id
                    readings[id]?.let { readings = readings + (id to it.copy(yearToken = null, credentialInUse = null)) }
                    loadUsage()
                } else {
                    lines = lines + (id to failure(r, YearTokenCopy.REMOVE_FAILED))
                }
            } finally {
                busy = busy - id
            }
        }
        return true
    }

    fun dispose() {
        closeDrafts()
        codes = emptyMap()
        job.cancel()
    }

    // ---- the flow ------------------------------------------------------------------------------

    private fun running(id: String): Boolean = flows[id]?.step.let { it != null && it != YearTokenStep.Success && it != YearTokenStep.Error }

    /** Ends this account's flow here: its poll, its code; a late answer is dropped. */
    private fun stop(id: String) {
        generations[id] = (generations[id] ?: 0) + 1
        polling.remove(id)?.cancel()
        flows = flows - id
        codes = codes - id
    }

    private fun send(
        o: String,
        id: String,
        gen: Int,
        after: YearTokenStep? = null,
        /** The refusals that leave the step as it is: the message is shown and the poll says where the flow is. */
        keepOn: (SecurityResult.Refused) -> Boolean = { false },
        call: suspend () -> SecurityResult<ClaudeYearTokenState>,
    ) {
        busy = busy + id
        scope.launch {
            try {
                val r = call()
                if (generations[id] != gen || !mine(r)) return@launch
                if (r is SecurityResult.Ok) {
                    answered = answered + id
                    val now = flows[id] ?: return@launch
                    if (after != null) flows = flows + (id to now.copy(step = after, message = null))
                    note(id, r.value)
                    apply(id, r.value)
                    if (running(id)) ensurePolling(o, id)
                } else if (r is SecurityResult.Unavailable) {
                    // The answer was lost, the server may be going on: the poll says.
                    ensurePolling(o, id)
                } else if (r is SecurityResult.Refused && keepOn(r)) {
                    if (running(id)) {
                        lines = lines + (id to failure(r, YearTokenCopy.FAILED))
                        ensurePolling(o, id)
                    }
                } else {
                    end(id, failure(r, YearTokenCopy.FAILED))
                }
            } finally {
                busy = busy - id
            }
        }
    }

    private fun note(id: String, state: ClaudeYearTokenState) {
        val token = state.yearToken
        if (token != null) {
            polled = polled + (id to token)
        } else if (state.status == ClaudeYearTokenStatus.Unknown) {
            polled = polled - id
        }
    }

    /** A state with a known status; an unknown or absent one changes nothing (the poll decides). */
    private fun apply(id: String, state: ClaudeYearTokenState) {
        val now = flows[id] ?: return
        val step = when (state.status) {
            ClaudeYearTokenStatus.PendingUrl -> YearTokenStep.PendingUrl
            ClaudeYearTokenStatus.AwaitingCode -> YearTokenStep.AwaitingCode
            ClaudeYearTokenStatus.Checking -> YearTokenStep.Checking
            ClaudeYearTokenStatus.ConfirmAccount -> YearTokenStep.ConfirmAccount
            ClaudeYearTokenStatus.Success -> YearTokenStep.Success
            ClaudeYearTokenStatus.Error -> return end(id, state.message?.let(LabelText::error)?.takeIf { it.isNotEmpty() } ?: YearTokenCopy.FAILED)
            ClaudeYearTokenStatus.Unknown -> return
        }
        flows = flows + (
            id to YearTokenPanel(
                step,
                link = state.link ?: now.link,
                linkRefused = state.linkRefused || (now.linkRefused && state.link == null),
                message = state.message?.let(LabelText::error),
                flowId = state.flowId ?: now.flowId,
            )
            )
        if (step == YearTokenStep.Success) {
            codes = codes - id
            lines = lines - id
            loadUsage()
        }
    }

    private fun end(id: String, why: String) {
        codes = codes - id
        val now = flows[id] ?: return
        flows = flows + (id to now.copy(step = YearTokenStep.Error, message = why))
    }

    private fun ensurePolling(o: String, id: String) {
        if (polling[id]?.isActive == true) return
        val gen = generations[id] ?: 0
        polling[id] = scope.launch {
            var wait = pace.first
            while (true) {
                delay(wait)
                if ((generations[id] ?: 0) != gen || !running(id)) return@launch
                val r = actions.poll(o, id)
                if ((generations[id] ?: 0) != gen || !mine(r)) return@launch
                when (r) {
                    is SecurityResult.Ok -> {
                        wait = pace.next
                        note(id, r.value)
                        if (r.value.status != ClaudeYearTokenStatus.Unknown) {
                            apply(id, r.value)
                        } else {
                            // Saved or lost, the answer does not say: the reading shows which.
                            val checking = flows[id]?.step == YearTokenStep.Checking
                            end(id, YearTokenCopy.GONE)
                            if (checking) loadUsage()
                        }
                    }
                    is SecurityResult.Unavailable, SecurityResult.LocalNetworkBlocked -> wait = pace.afterFailure
                    else -> end(id, failure(r, YearTokenCopy.FAILED))
                }
            }
        }
    }

    private fun mine(r: SecurityResult<*>): Boolean = origin != null && (r.origin == null || r.origin == origin)

    private fun failure(r: SecurityResult<*>, fallback: String): String = when (r) {
        is SecurityResult.OwnerSignInNeeded -> ClaudeAccountsCopy.OWNER_NEEDED
        is SecurityResult.SignedOut -> ClaudeAccountsCopy.SIGNED_OUT
        is SecurityResult.Refused -> LabelText.error(r.message).ifEmpty { fallback }
        SecurityResult.LocalNetworkBlocked -> ClaudeAccountsCopy.LOCAL_NETWORK
        is SecurityResult.Blocked -> ClaudeAccountsCopy.blocked(r.code)
        is SecurityResult.NotSent -> if (r.origin != null && r.origin != origin) ClaudeAccountsCopy.NOT_SENT_OTHER else ClaudeAccountsCopy.NOT_SENT
        is SecurityResult.Ok, is SecurityResult.Unavailable -> fallback
    }

    private companion object {
        /** The server refuses an older day. */
        const val MAX_DAYS_BACK = 365L
    }
}
