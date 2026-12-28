package com.tether.app.ui.chat

import com.tether.app.client.LabelText
import com.tether.app.client.SecurityResult
import com.tether.app.protocol.i18n.tr
import java.util.regex.Pattern

/**
 * T8.4: the GitHub issues / pull requests words (components/github-work-dialog.tsx and
 * components/attach-sheet.tsx, tether 90fbb9f), the web's own, and how a failed read is said.
 */
object GitHubWorkCopy {
    // github-work-dialog.tsx :171-193, the two composer buttons (aria-label, title).
    val ISSUES_BUTTON: String get() = tr("GitHub issues")
    val PULL_REQUESTS_BUTTON: String get() = tr("Pull requests")
    /** ta-y3dw: the compact visible labels of the draft's project row; the full names above stay the accessible names. */
    val ISSUES_BUTTON_SHORT: String get() = tr("GH issues")
    const val PULL_REQUESTS_BUTTON_SHORT = "PR"
    val ISSUES_BUTTON_HINT: String get() = tr("Open issues for this workspace's GitHub repository")
    val PULL_REQUESTS_BUTTON_HINT: String get() = tr("Open pull requests for this workspace's GitHub repository")

    // :195-245, the dialog.
    const val DIALOG_TITLE = "GitHub"
    val TABS_LABEL: String get() = tr("GitHub sections")
    val TAB_ISSUES: String get() = tr("Issues")
    val TAB_PULL_REQUESTS: String get() = tr("Pull requests")
    val PANEL_ISSUES: String get() = tr("Open GitHub issues")
    val PANEL_PULL_REQUESTS: String get() = tr("Open GitHub pull requests")
    val LOADING_ISSUES: String get() = tr("Loading open issues…")
    val LOADING_PULL_REQUESTS: String get() = tr("Loading open pull requests…")
    val TRY_AGAIN: String get() = tr("Try again")
    val SET_UP: String get() = tr("Set up GitHub connection")
    val NO_REPO: String get() = tr("No GitHub repo detected for this workspace.")
    fun noOpenIssues(repository: String) = tr("No open issues in {repository}.", "repository" to repository)
    fun noOpenPullRequests(repository: String) = tr("No open pull requests in {repository}.", "repository" to repository)
    val NO_LABELS: String get() = tr("No labels")
    val UNKNOWN_BRANCH: String get() = tr("unknown branch")
    val WORK_ON_ISSUE: String get() = tr("Work on this issue")
    val REVIEW_PR: String get() = tr("Review this PR")
    val VIEW_ON_GITHUB: String get() = tr("View on GitHub")
    val COPY_PROMPT: String get() = tr("Copy prompt")
    val COPIED_PROMPT: String get() = tr("Copied prompt")
    val COPY_FAILED: String get() = tr("Copy failed — try again")
    val CLOSE: String get() = tr("Close")
    fun issueRow(number: Long) = tr("Actions for issue #{number}", "number" to number)
    fun pullRequestRow(number: Long) = tr("Actions for pull request #{number}", "number" to number)
    fun issueActions(number: Long) = tr("Issue #{number} actions", "number" to number)
    fun pullRequestActions(number: Long) = tr("Pull request #{number} actions", "number" to number)

    /** :84-93, the fallbacks when the server says nothing. */
    val ISSUES_FAILED: String get() = tr("GitHub issues could not be loaded.")
    val PULL_REQUESTS_FAILED: String get() = tr("GitHub pull requests could not be loaded.")

    // attach-sheet.tsx :189-330, the attach sheet's GitHub view.
    val ATTACH_ROW: String get() = tr("Add issue or PR")
    val ATTACH_TITLE: String get() = tr("Attach issue or PR")
    val ATTACH_BACK: String get() = tr("Back to attachment menu")
    val SEARCH_PLACEHOLDER: String get() = tr("Search issues and PRs…")
    val SEARCH_LABEL: String get() = tr("Search issues and pull requests")
    val LOADING_BOTH: String get() = tr("Loading open issues and pull requests…")
    val BOTH_FAILED: String get() = tr("GitHub issues and pull requests could not be loaded.")
    val NO_WORKSPACE: String get() = tr("No workspace directory for this session.")
    val NO_MATCHES: String get() = tr("No open issues or pull requests match your search.")
    val NONE_OPEN: String get() = tr("No open issues or pull requests.")

    // Native: what the web has no words for (no credential, the phone's local-network block, a sign-in
    // gateway in front of Tether, another server signed in to).
    val SIGNED_OUT: String get() = tr("Signed out — sign in again to load GitHub issues and pull requests.")
    val LOCAL_NETWORK: String get() = tr("Local network access is blocked")
    val NOT_SENT_OTHER: String get() = tr("Nothing was sent: the app is now signed in to another server.")
    val NOT_SENT: String get() = tr("Nothing was sent.")
    fun blocked(code: Int) = tr("A sign-in page answered instead of Tether (HTTP {code}). Exempt /api/github/ for paired devices.", "code" to code)

    /** github-work-dialog.tsx :251 `/gh authentication/i` (ASCII case folding only, as JavaScript's `i` without `u`). */
    private val GH_AUTH: Pattern = Pattern.compile("gh authentication", Pattern.CASE_INSENSITIVE)

    /** Whether [error] names gh authentication as the cause (the dialog then offers [SET_UP]). */
    fun needsSetup(error: String): Boolean = GH_AUTH.matcher(error).find()

    /**
     * The words for a read that did not return the list: Tether's own sentence (the 400's, the 502's)
     * by the label rule, else [fallback] (the web's `typeof body.error === "string" ? body.error : fallback`).
     * [origin] is the server the read was for.
     */
    fun failure(r: SecurityResult<*>, fallback: String, origin: String?): String = when (r) {
        is SecurityResult.Ok -> fallback
        is SecurityResult.Refused -> LabelText.error(r.message).ifEmpty { fallback }
        is SecurityResult.SignedOut -> SIGNED_OUT
        SecurityResult.LocalNetworkBlocked -> LOCAL_NETWORK
        is SecurityResult.Blocked -> blocked(r.code)
        is SecurityResult.NotSent -> if (r.origin != null && r.origin != origin) NOT_SENT_OTHER else NOT_SENT
        is SecurityResult.OwnerSignInNeeded, is SecurityResult.Unavailable -> fallback
    }
}
