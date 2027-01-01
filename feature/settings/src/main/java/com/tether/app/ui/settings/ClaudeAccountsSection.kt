package com.tether.app.ui.settings

import java.util.Locale
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.text.appendSafe
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tether.app.client.ClaudeAccount
import com.tether.app.client.ClaudeLoginStatus
import com.tether.app.client.ClaudeSyncMode
import com.tether.app.client.LabelText
import com.tether.app.client.TextCut
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherSelect
import com.tether.app.ui.components.TetherSelectOption
import com.tether.app.ui.components.WholeWordText
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.text.appendStyled
import com.tether.app.ui.text.codeDirection
import com.tether.app.ui.text.codeLabel
import com.tether.app.ui.text.tokenStyle
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow

/** Tags of the Claude accounts section. */
object ClaudeAccountsTags {
    const val Section = "claude-accounts"
    const val OverviewNote = "claude-accounts-overview-note"
    const val OwnerNeeded = "claude-accounts-owner-needed"
    const val Loading = "claude-accounts-loading"
    const val SyncTooFew = "claude-accounts-sync-too-few"
    const val Notice = "claude-accounts-notice"
    const val Retry = "claude-accounts-retry"
    const val Add = "claude-accounts-add"
    const val AddField = "claude-accounts-add-field"
    const val AddSubmit = "claude-accounts-add-submit"
    const val AddCancel = "claude-accounts-add-cancel"
    const val Line = "claude-accounts-line"
    const val Sync = "claude-accounts-sync"
    const val SyncMode = "claude-accounts-sync-mode"
    const val SyncPrimary = "claude-accounts-sync-primary"
    const val SyncNow = "claude-accounts-sync-now"
    const val SyncLine = "claude-accounts-sync-line"
    fun syncCategory(key: String) = "claude-accounts-sync-category:$key"
    fun card(id: String) = "claude-account:$id"
    fun glyph(id: String) = "claude-account-glyph:$id"
    fun head(id: String) = "claude-account-head:$id"
    fun plan(id: String) = "claude-account-plan:$id"
    fun organization(id: String) = "claude-account-org:$id"
    fun status(id: String) = "claude-account-status:$id"
    fun id(id: String) = "claude-account-id:$id"
    fun path(id: String) = "claude-account-path:$id"
    fun check(id: String) = "claude-account-check:$id"
    fun rename(id: String) = "claude-account-rename:$id"
    fun renameField(id: String) = "claude-account-rename-field:$id"
    fun renameSave(id: String) = "claude-account-rename-save:$id"
    fun renameCancel(id: String) = "claude-account-rename-cancel:$id"
    fun login(id: String) = "claude-account-login:$id"
    fun logout(id: String) = "claude-account-logout:$id"
    fun logoutConfirm(id: String) = "claude-account-logout-confirm:$id"
    fun logoutCancel(id: String) = "claude-account-logout-cancel:$id"
    fun remove(id: String) = "claude-account-remove:$id"
    fun deleteCredentials(id: String) = "claude-account-delete-credentials:$id"
    fun cardLine(id: String) = "claude-account-line:$id"
    fun loginPanel(id: String) = "claude-account-login-panel:$id"
    fun loginStatus(id: String) = "claude-account-login-status:$id"
    fun loginCancel(id: String) = "claude-account-login-cancel:$id"
    fun loginOpen(id: String) = "claude-account-login-open:$id"
    fun loginLinkRefused(id: String) = "claude-account-login-refused:$id"
    fun loginHost(id: String) = "claude-account-login-host:$id"
    fun loginNotAnthropic(id: String) = "claude-account-login-not-anthropic:$id"
    fun code(id: String) = "claude-account-code:$id"
    fun codeSubmit(id: String) = "claude-account-code-submit:$id"
    fun alias(id: String) = "claude-account-alias:$id"
    fun aliasLoading(id: String) = "claude-account-alias-loading:$id"
    fun aliasFailed(id: String) = "claude-account-alias-failed:$id"
    fun aliasLine(id: String) = "claude-account-alias-line:$id"
    fun aliasCopy(id: String) = "claude-account-alias-copy:$id"
    fun aliasSnippet(id: String) = "claude-account-alias-snippet:$id"
}

/**
 * settings-dialog.tsx `ClaudeAccountsSection` (887c222 :1380-1867) with its changes (ta-7rh), wired to
 * [binding] through one [ClaudeAccountsController] per (source, changes, server):
 * - read when the Engines tab opens (this is composed only then) and when the server changes;
 *   Retry and every change read again; one plan re-read [ClaudeAccountsModel.PLAN_RETRY_MS] after a
 *   first paint from the offline snapshot, once per opening (the web's `planRetriedRef`);
 * - Check reads one account's status; the sync state is read once two accounts are listed;
 * - Add, Rename, Log in (link and code), Sign out (asked first), Remove (the web's two-tap arm) and the sync
 *   settings as on the web, with no app-only confirmation (the owner's standing rule);
 * - every answer is bound to [ClaudeAccountsBinding.origin] and every change sent for it only;
 *   changing server or closing the tab cancels what is in flight, ends each login's poll and drops
 *   any pasted code.
 */
@Composable
internal fun ClaudeAccountsHost(binding: ClaudeAccountsBinding, narrow: Boolean) {
    ClaudeAccountsHostContent(binding, narrow) { it.All() }
}

/** The server has shared skills: the Account sync page says where the per-skill choices are. */
internal val LocalSkillsInSharedSetup = androidx.compose.runtime.compositionLocalOf { false }

internal class ClaudeAccountsHostScope(
    private val controller: ClaudeAccountsController,
    private val view: ClaudeAccountsPresentation.View,
    private val narrow: Boolean,
    private val opener: LoginLinkOpener,
    private val yearTokens: ClaudeYearTokenController,
) {
    val accounts: List<ClaudeAccount> get() = controller.state.accounts.orEmpty()
    val loading: Boolean get() = view.loading

    /** The page is left: a pasted token and its form go. */
    fun closeDrafts() = yearTokens.closeDrafts()

    val entities: List<RuntimeDeskNavItem>
        get() = listOf(
            RuntimeDeskNavItem(RuntimeDeskEntities.Credentials, tr("Credentials"), tr("API keys and tokens")),
            RuntimeDeskNavItem(RuntimeDeskEntities.AccountSync, tr("Account sync"), tr("Sync from configured providers")),
            RuntimeDeskNavItem(RuntimeDeskEntities.LimitsBalance, tr("Limits & balance"), tr("Usage, quotas, and balances")),
        ) + view.cards.map { card ->
            RuntimeDeskNavItem(RuntimeDeskEntities.credential(card.id), card.title, card.status, card.planTag)
        }

    @Composable
    fun Credentials(accountId: String? = null) {
        // The Providers page has its own "Accounts" heading over this.
        ClaudeAccountsSection(controller, view, narrow, opener, yearTokens, accountId = accountId, includeSync = false, heading = false)
    }

    @Composable
    fun Connect() {
        ClaudeAccountsSection(controller, view, narrow, opener, yearTokens, includeSync = false, overviewOnly = true)
    }

    /** [sectionFollows]: the page draws another section under this one (the single-account page's Usage). */
    @Composable
    fun Access(accountId: String, sectionFollows: Boolean, visible: Boolean = true) {
        // A page kept mounted but hidden is left: the pasted token goes.
        LaunchedEffect(visible) { if (!visible) yearTokens.closeDrafts() }
        ClaudeAccountsSection(
            controller,
            view,
            narrow,
            opener,
            yearTokens,
            accountId = accountId,
            includeSync = false,
            accessDetail = true,
            includeRemove = false,
            sectionFollows = sectionFollows,
        )
    }

    @Composable
    fun Remove(accountId: String, keeps: String? = null) {
        if (accountId != ClaudeAccountsPresentation.HOST_DEFAULT_ID) {
            ClaudeAccountRemovalSection(controller, view, narrow, accountId, keeps)
        }
    }

    @Composable
    fun Sync() {
        ClaudeAccountsSyncSection(controller, view, narrow)
    }

    @Composable
    fun All() {
        ClaudeAccountsSection(controller, view, narrow, opener, yearTokens, includeSync = true)
    }
}

/** One controller host wrapped around Runtime Desk so route and entity changes never restart its requests. */
@Composable
internal fun ClaudeAccountsHostContent(
    binding: ClaudeAccountsBinding,
    narrow: Boolean,
    content: @Composable (ClaudeAccountsHostScope) -> Unit,
) {
    val current = binding.origin
    val source = binding.source
    val actions = binding.actions
    // A seed counts only for the server it was built for.
    val seed = binding.initial?.takeIf { current != null && it.origin == current }
    val parent = rememberCoroutineScope()
    // ta-coik.20: the Add nickname and the rename in progress survive a rotation (saved; neither is a
    // secret): mirrored out of the controller and put back into the next one. The login's pasted code
    // lives with the login poll, which a recreation ends (follow-up: needs the controller retained).
    var typedAdding by rememberSaveable(current) { mutableStateOf(false) }
    var typedAdd by rememberSaveable(current) { mutableStateOf("") }
    var typedRenaming by rememberSaveable(current) { mutableStateOf<String?>(null) }
    var typedRename by rememberSaveable(current) { mutableStateOf("") }
    val c = remember(source, actions, current) {
        ClaudeAccountsController(source, actions, current, parent, seed, binding.writeSeed?.takeIf { seed != null }, binding.pace)
            .also { if (seed == null) it.restoreTyped(typedAdding, typedAdd, typedRenaming, typedRename) }
    }
    DisposableEffect(c) { onDispose { c.dispose() } }
    LaunchedEffect(c) {
        snapshotFlow { listOf(c.adding, c.addText, c.renaming, c.renameText) }.collect {
            typedAdding = c.adding
            typedAdd = c.addText
            typedRenaming = c.renaming
            typedRename = c.renameText
        }
    }
    var planRetried by remember(c) { mutableStateOf(false) }
    val yearActions = binding.yearTokens
    val usage = binding.usage
    val y = remember(yearActions, usage, current) {
        ClaudeYearTokenController(yearActions, usage, current, parent, binding.yearSeed, binding.pace, binding.today, binding.now)
    }
    DisposableEffect(y) { onDispose { y.dispose() } }
    // Read on opening and again after every account change (a sign-out moves the credential in use).
    LaunchedEffect(y, c.reloads) { y.loadUsage() }
    val signingIn = c.logins.isNotEmpty()
    var signedInBefore by remember(y) { mutableStateOf(false) }
    LaunchedEffect(y, signingIn) {
        if (signedInBefore && !signingIn) y.loadUsage()
        signedInBefore = signingIn
    }

    // r2 (verifier P2): each answer is folded into the state AS IT IS when the answer lands, never
    // into a snapshot read before the call suspended (a sync change made meanwhile would be undone).
    LaunchedEffect(c, c.reloads) {
        if (current == null || (seed != null && c.reloads == 0)) return@LaunchedEffect
        c.foldList(source.list())
        if (!planRetried && c.state.listFault == null && ClaudeAccountsModel.wantsPlanRetry(c.state.accounts)) {
            planRetried = true
            delay(ClaudeAccountsModel.PLAN_RETRY_MS)
            c.foldList(source.list())
        }
    }
    val wantsSync = ClaudeAccountsModel.wantsSync(c.state)
    LaunchedEffect(c, wantsSync) {
        if (current == null || seed != null || !wantsSync || c.state.sync != null) return@LaunchedEffect
        c.foldSync(source.sync())
    }

    val host = ClaudeAccountsHostScope(c, ClaudeAccountsPresentation.view(c.state, binding.timeOf), narrow, binding.opener, y)
    content(host)
}

/** `new Date(ranAt).toLocaleTimeString()`. The platform's time style follows the phone's 12/24-hour setting; that stays. */
internal fun localTime(at: Long): String {
    val format = if (I18n.current == I18n.PT_BR) {
        DateFormat.getTimeInstance(DateFormat.MEDIUM, I18n.locale(Locale.getDefault()))
    } else {
        DateFormat.getTimeInstance(DateFormat.MEDIUM)
    }
    return format.format(Date(at))
}

/** The section over [view] (the reads) and [c] (the changes' state). */
@Composable
private fun ClaudeAccountsSection(
    c: ClaudeAccountsController,
    view: ClaudeAccountsPresentation.View,
    narrow: Boolean,
    opener: LoginLinkOpener,
    yearTokens: ClaudeYearTokenController,
    accountId: String? = null,
    includeSync: Boolean = true,
    overviewOnly: Boolean = false,
    accessDetail: Boolean = false,
    includeRemove: Boolean = true,
    sectionFollows: Boolean = false,
    heading: Boolean = true,
) {
    // ta-0ssx: the web keeps Usage in the card's own section, so the card's 20 is the whole gap to the next rule. Only
    // where the card is what the section ends with: not while loading, not over a section-level line.
    val cardMeetsNextSection = accessDetail && sectionFollows && !view.loading && c.line == null &&
        view.cards.any { it.id == accountId }
    SettingsSection(
        when {
            !heading -> ""
            accessDetail -> tr("Access")
            overviewOnly -> tr("Provider accounts")
            else -> ClaudeAccountsPresentation.TITLE
        },
        AnnotatedString(
            when {
                accessDetail -> tr("Sign-in state, credential home, account actions, and terminal access for this provider account.")
                overviewOnly -> tr("Connect and manage the provider accounts Tether uses, then review their limits and balances.")
                else -> ClaudeAccountsPresentation.INTRO
            },
        ),
        narrow,
        modifier = Modifier.testTag(ClaudeAccountsTags.Section),
        endPadding = !cardMeetsNextSection,
    ) {
        if (c.ownerNeeded) OwnerNeeded()
        view.notice?.let { ListNotice(it, narrow, c::reload) }
        when {
            view.loading -> {
                RowRule()
                Text(
                    ClaudeAccountsPresentation.LOADING,
                    color = LocalTetherTokens.current.muted,
                    style = settingsText(LocalTetherTypography.current.ui, 12f, 400, lineHeight = 1.6f),
                    modifier = Modifier.testTag(ClaudeAccountsTags.Loading).padding(vertical = 17.dp),
                )
            }
            overviewOnly -> {
                // settings-dialog.tsx:1992-1994 `<p class="settings-row settings-field-note">` under studio.css:777-779: a hairline above,
                // 78px min height, 17px padding, and `.settings-body section > p`'s 13px / 1.65 muted text with its 20px bottom margin.
                RowRule()
                Text(
                    if (view.cards.isEmpty()) tr("No provider accounts connected.") else tr("Choose an account from the Accounts list to manage its access and usage together."),
                    color = LocalTetherTokens.current.muted,
                    style = settingsText(LocalTetherTypography.current.ui, 13f, 400, lineHeight = 1.65f),
                    modifier = Modifier.testTag(ClaudeAccountsTags.OverviewNote).fillMaxWidth().heightIn(min = 78.dp).padding(top = 17.dp, bottom = 17.dp),
                )
                Spacer(Modifier.height(20.dp))
            }
            else -> Column {
                val accounts = c.state.accounts.orEmpty().associateBy { it.id }
                view.cards.filter { accountId == null || it.id == accountId }.forEach { card ->
                    accounts[card.id]?.let { AccountCard(card, it, c, narrow, opener, yearTokens, includeRemove) }
                }
            }
        }
        if (accountId == null) AddRow(c, narrow, topGap = overviewOnly && view.cards.isNotEmpty())
        c.line?.let { NoteLine(it, ClaudeAccountsTags.Line) }
        if (includeSync) view.sync?.let { SyncRows(it, c, narrow) }
    }
}

@Composable
private fun ClaudeAccountRemovalSection(
    c: ClaudeAccountsController,
    view: ClaudeAccountsPresentation.View,
    narrow: Boolean,
    accountId: String,
    /** What stays in Shared setup, said before the first press. */
    keeps: String?,
) {
    val account = c.state.accounts.orEmpty().firstOrNull { it.id == accountId } ?: return
    val card = view.cards.firstOrNull { it.id == accountId } ?: return
    SettingsSection(
        tr("Remove account"),
        AnnotatedString(tr("Deletes the profile entry from Tether.")),
        narrow,
        last = true,
    ) {
        keeps?.let { SetupLine(it, Modifier.padding(bottom = 12.dp)) }
        AccountRemoveControls(card, account, c, narrow)
        c.lines[accountId]?.let { NoteLine(it, ClaudeAccountsTags.cardLine(accountId)) }
    }
}

@Composable
private fun ClaudeAccountsSyncSection(c: ClaudeAccountsController, view: ClaudeAccountsPresentation.View, narrow: Boolean) {
    SettingsSection(
        tr("Account sync"),
        AnnotatedString(tr("Share selected Claude configuration across the accounts already connected to Tether.")),
        narrow,
        last = true,
    ) {
        if (c.ownerNeeded) OwnerNeeded()
        when {
            view.notice != null -> ListNotice(view.notice, narrow, c::reload)
            view.syncState is ClaudeAccountsPresentation.SyncState.Loading -> Text(
                ClaudeAccountsPresentation.LOADING,
                color = LocalTetherTokens.current.muted,
                style = settingsText(LocalTetherTypography.current.ui, 12f, 400, lineHeight = 1.6f),
                modifier = Modifier.testTag(ClaudeAccountsTags.Loading).padding(vertical = 17.dp),
            )
            view.syncState is ClaudeAccountsPresentation.SyncState.TooFew -> {
                // sd.tsx:2210 `.settings-row.settings-field-note`: rule on top, 17dp top padding, 13sp / 1.65, 20dp below, min-height 78dp.
                RowRule()
                Text(
                    ClaudeAccountsPresentation.TOO_FEW_NOTE,
                    color = LocalTetherTokens.current.muted,
                    style = settingsText(LocalTetherTypography.current.ui, 13f, 400, lineHeight = 1.65f),
                    modifier = Modifier.testTag(ClaudeAccountsTags.SyncTooFew).fillMaxWidth().heightIn(min = 78.dp).padding(top = 17.dp, bottom = 20.dp),
                )
            }
            view.syncState is ClaudeAccountsPresentation.SyncState.Ready -> {
                SyncRows(view.syncState.view, c, narrow)
                if (LocalSkillsInSharedSetup.current) SetupLine(SetupSkillText.perAccount)
            }
        }
    }
}

/**
 * The owner-grade explanation (T10.4's pattern, first used here): a quiet note with the lock glyph,
 * read as one sentence. Every control it covers is drawn disabled.
 */
@Composable
internal fun OwnerGradeNote(text: String, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { }
            .cssSurface(RoundedCornerShape(8.dp), t.mineral, null, emptyList())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(TetherIcons.LockKeyhole, contentDescription = null, tint = t.muted, modifier = Modifier.padding(top = 3.dp).size(14.dp))
        Text(text, color = t.muted, style = settingsText(type.ui, 13f, 400, lineHeight = 1.6f))
    }
}

/** ta-7rh: a server without #236 refused a change with its owner sign-in sentence: said, as the web shows a change's error. Nothing is disabled. */
@Composable
private fun OwnerNeeded() {
    OwnerGradeNote(
        ClaudeAccountsCopy.OWNER_NEEDED,
        Modifier.padding(bottom = 16.dp).testTag(ClaudeAccountsTags.OwnerNeeded).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** settings-dialog.tsx:1666-1670 (the Status row with Retry), or the native blocked notice. */
@Composable
private fun ListNotice(notice: ClaudeAccountsPresentation.Notice, narrow: Boolean, onRetry: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    SettingsRow(
        kind = RowKind.Server,
        narrow = narrow,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        text = { m ->
            if (!notice.blocked) {
                SettingsRowText(tr("Status"), AnnotatedString(notice.text), m.testTag(ClaudeAccountsTags.Notice))
            } else {
                Row(m.testTag(ClaudeAccountsTags.Notice).semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(TetherIcons.ShieldAlert, contentDescription = null, tint = t.muted, modifier = Modifier.padding(top = 3.dp).size(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(notice.text, color = t.ink, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f))
                        notice.detail?.let { Text(it, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f)) }
                    }
                }
            }
        },
        control = { m ->
            TetherKey(
                onClick = onRetry,
                classes = KeyClasses.ButtonSecondary,
                label = tr("Retry"),
                icon = TetherIcons.RefreshCw,
                iconSize = 14.dp,
                modifier = m.testTag(ClaudeAccountsTags.Retry),
            )
        },
    )
}

/**
 * At wide detail-pane widths, `.engine-card-head` remains one nowrap, centre-aligned flex row with a
 * 12 gap (globals.css:3128-3129 under studio.css:643). Three items, in order: the glyph (`flex: 0 1
 * 32px`, its floor the C's min-content width), the title column (`flex: 1 1 auto; min-width: 0`, basis
 * [titleBasis], its max-content width) and the keys (one item here, frozen at max-content width).
 *
 * When glyph and title do not fit beside the keys, the shortfall comes off the two in proportion to
 * their bases (CSS Flexbox 9.7): the glyph narrows (it stays 32 tall), the title with it; a glyph
 * that reaches its floor is frozen there and the title takes the rest. With room, the title takes the
 * free space (grow 1), so the keys end at the content edge. A narrow detail pane keeps the identity
 * on the first row at full available width and places the keys on a second, end-aligned row.
 */
@Composable
private fun AccountHeadRow(titleBasis: Int, stackActions: Boolean, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val (glyph, title, keys) = measurables
        val gap = 12.dp.roundToPx()
        val glyphBasis = 32.dp.roundToPx()
        if (stackActions) {
            val titleW = (constraints.maxWidth - glyphBasis - gap).coerceAtLeast(0)
            val glyphP = glyph.measure(
                Constraints(
                    minWidth = glyphBasis,
                    maxWidth = glyphBasis,
                    minHeight = glyphBasis,
                    maxHeight = glyphBasis,
                ),
            )
            val titleP = title.measure(Constraints(minWidth = titleW, maxWidth = titleW))
            val keysP = keys.measure(Constraints(maxWidth = constraints.maxWidth))
            val identityHeight = maxOf(glyphP.height, titleP.height)
            val height = identityHeight + gap + keysP.height
            return@Layout layout(constraints.maxWidth, height) {
                val center = Alignment.CenterVertically
                glyphP.place(0, center.align(glyphP.height, identityHeight))
                titleP.place(glyphBasis + gap, center.align(titleP.height, identityHeight))
                keysP.place(constraints.maxWidth - keysP.width, identityHeight + gap)
            }
        }
        val keysP = keys.measure(Constraints())
        val avail = (constraints.maxWidth - keysP.width - 2 * gap).coerceAtLeast(0)
        val glyphFloor = glyph.minIntrinsicWidth(32.dp.roundToPx()).coerceIn(0, glyphBasis)
        val glyphW: Int
        if (glyphBasis + titleBasis <= avail) {
            glyphW = glyphBasis
        } else {
            val deficit = glyphBasis + titleBasis - avail
            glyphW = Math.round(glyphBasis - deficit.toFloat() * glyphBasis / (glyphBasis + titleBasis)).coerceAtLeast(glyphFloor)
        }
        val titleW = (avail - glyphW).coerceAtLeast(0)
        val glyphP = glyph.measure(Constraints(minWidth = glyphW, maxWidth = glyphW, minHeight = 32.dp.roundToPx(), maxHeight = 32.dp.roundToPx()))
        val titleP = title.measure(Constraints(minWidth = titleW, maxWidth = titleW))
        val height = maxOf(glyphP.height, titleP.height, keysP.height)
        layout(constraints.maxWidth, height) {
            // The same rounding as a Row's CenterVertically.
            val center = Alignment.CenterVertically
            glyphP.place(0, center.align(glyphP.height, height))
            titleP.place(glyphW + gap, center.align(titleP.height, height))
            keysP.place(glyphW + gap + titleW + gap, center.align(keysP.height, height))
        }
    }
}

/**
 * One `.engine-card` (settings-dialog.tsx:1680-1836; studio.css 638-645): the C glyph, the title
 * with the status and organization lines, Rename and Check; then the rename row, the Sign-in row
 * (the CLAUDE_CONFIG_DIR, by the path rule) with the login panel, and the Remove row.
 *
 * The wide head follows the web's nowrap row. On a narrow native detail pane, the identity/status
 * keeps the first row and the two actions move below instead of squeezing or covering it. The plan
 * and Pre-existing tags are hidden (studio.css:344), so they are not drawn.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountCard(
    card: ClaudeAccountsPresentation.Card,
    account: ClaudeAccount,
    c: ClaudeAccountsController,
    narrow: Boolean,
    opener: LoginLinkOpener,
    yearTokens: ClaudeYearTokenController,
    includeRemove: Boolean,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val id = card.id
    val syntheticHostDefault = id == ClaudeAccountsPresentation.HOST_DEFAULT_ID
    val can = c.canChange && account.checkable
    val renaming = !syntheticHostDefault && c.renaming == id
    val login = c.logins[id]
    Column(
        Modifier
            .engineCardInset(narrow)
            .testTag(ClaudeAccountsTags.card(id))
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(12.dp), t.graphite, CssBorder(1.dp, t.line), emptyList())
            .padding(if (narrow) 16.dp else 20.dp),
    ) {
        val keys: @Composable () -> Unit = {
            if (!syntheticHostDefault && card.canRename) {
                TetherKey(
                    onClick = { if (renaming) c.cancelRename() else c.startRename(account) },
                    enabled = renaming || can,
                    classes = KeyClasses.ButtonSecondary,
                    label = tr("Rename"),
                    icon = TetherIcons.Pencil,
                    iconSize = 14.dp,
                    contentDescription = tr("Rename {title}", "title" to card.title),
                    modifier = Modifier.testTag(ClaudeAccountsTags.rename(id)),
                )
            }
            TetherKey(
                onClick = { c.check(id) },
                enabled = card.canCheck,
                classes = KeyClasses.ButtonSecondary,
                label = tr("Check"),
                icon = if (card.checking) TetherIcons.Loader else TetherIcons.RefreshCw,
                iconSize = 14.dp,
                contentDescription = tr("Check {title}", "title" to card.title),
                modifier = Modifier.testTag(ClaudeAccountsTags.check(id)),
            )
        }
        val titleStyle = settingsText(type.ui, 15f, 700, lineHeight = 1.4f)
        val idStyle = settingsText(type.mono, 11.5f, 400, lineHeight = 1.5f)
        val smallStyle = settingsText(type.ui, 12f, 400, lineHeight = 1.5f)
        val idText = card.idLine?.let { accountIdText(it) }
        // The column's max-content width (its flex basis) is its widest line unwrapped.
        val measurer = rememberTextMeasurer()
        val basis = remember(card.title, idText, card.status, card.organization, titleStyle, idStyle, smallStyle, measurer) {
            listOfNotNull(
                AnnotatedString(card.title) to titleStyle,
                idText?.let { it to idStyle },
                AnnotatedString(card.status) to smallStyle,
                card.organization?.let { AnnotatedString(it) to smallStyle },
            ).maxOf { (text, style) -> measurer.measure(text, style, softWrap = false).size.width }
        }
        AccountHeadRow(titleBasis = basis, stackActions = narrow) {
            // `.provider-glyph.provider-claude` with the letter C (aria-hidden), Studio's raised square
            // (studio.css 340: 0.45rem corner, no border): flex 0 1 32px, 32 tall, its floor the C.
            Box(
                Modifier.testTag(ClaudeAccountsTags.glyph(id)).height(32.dp).background(t.graphiteRaised, RoundedCornerShape(7.2.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("C", color = t.ink, style = settingsText(type.mono, 12.8f, 750), softWrap = false)
            }
            Column(Modifier.testTag(ClaudeAccountsTags.head(id)), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // The web hides `.mode-tag` (the plan and Pre-existing tags) under every finish
                // (studio.css:344, `:root .mode-tag { display: none }`, imported unconditionally), so
                // the head draws the title alone: display:none is absent from the accessibility tree too.
                // The title and each small line wrap at their spaces only; a word wider than the column
                // is drawn whole and overflows it (overflow-wrap: normal), the keys painting over it.
                WholeWordText(
                    card.title,
                    style = titleStyle,
                    color = t.white,
                    clamp = false,
                    modifier = Modifier.semantics { heading() },
                )
                if (idText != null) {
                    // r2 (app-only, not on the web's head): this title could pass for another's: the
                    // profile id tells them apart.
                    Text(
                        idText,
                        style = idStyle,
                        color = t.faint,
                        modifier = Modifier
                            .testTag(ClaudeAccountsTags.id(id))
                            .semantics { contentDescription = tr("profile {id}", "id" to LabelText.visibleValue(card.idLine)) },
                    )
                }
                WholeWordText(
                    card.status,
                    style = smallStyle,
                    color = t.muted,
                    clamp = false,
                    modifier = Modifier.testTag(ClaudeAccountsTags.status(id)).semantics { liveRegion = LiveRegionMode.Polite },
                )
                card.organization?.let {
                    WholeWordText(
                        it,
                        style = smallStyle,
                        color = t.muted,
                        clamp = false,
                        modifier = Modifier.testTag(ClaudeAccountsTags.organization(id)),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { keys() }
        }
        // `.engine-card` gap 8 and `.engine-card-body` margin-top 12, then its rule, 4 of padding and the rows 5.6 apart,
        // the first without its own rule (globals.css:3297-3311, studio.css:937-938).
        Spacer(Modifier.height(t.css.spaceSm + 12.dp))
        RowRule()
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(5.6.dp)) {
            if (renaming) {
                CardRow(narrow = narrow, title = ClaudeAccountsCopy.NICKNAME, caption = AnnotatedString(ClaudeAccountsCopy.RENAME_CAPTION), first = true, stack = true) {
                    val saving = c.busy(AccountsAction.Rename, id)
                    AccountField(
                        value = c.renameText,
                        onChange = c::editRename,
                        placeholder = ClaudeAccountsCopy.PLACEHOLDER,
                        description = tr("New nickname for {title}", "title" to card.title),
                        tag = ClaudeAccountsTags.renameField(id),
                        narrow = narrow,
                        enabled = !saving,
                        focusOnStart = true,
                        onDone = { c.submitRename() },
                        modifier = Modifier.weight(1f),
                    )
                    TetherKey(
                        onClick = { c.submitRename() },
                        enabled = can && !saving && c.renameText.isNotBlank(),
                        classes = KeyClasses.ButtonSecondary,
                        label = if (saving) ClaudeAccountsCopy.SAVING else ClaudeAccountsCopy.SAVE,
                        modifier = Modifier.testTag(ClaudeAccountsTags.renameSave(id)),
                    )
                    TetherKey(onClick = c::cancelRename, classes = KeyClasses.ButtonSecondary, label = ClaudeAccountsCopy.CANCEL, modifier = Modifier.testTag(ClaudeAccountsTags.renameCancel(id)))
                }
            }
            CardRow(
                narrow = narrow,
                title = tr("Sign-in"),
                caption = card.configDir?.let { codeLabel(it) } ?: AnnotatedString(ClaudeAccountsPresentation.NO_HOME),
                captionTag = ClaudeAccountsTags.path(id),
                first = !renaming,
            ) {
                val loggingOut = c.busy(AccountsAction.Logout, id)
                ChangeKey(ClaudeAccountsCopy.LOG_IN, TetherIcons.LogIn, tr("Log in {title}", "title" to card.title), ClaudeAccountsTags.login(id), enabled = can && login == null) { c.startLogin(account) }
                ChangeKey(if (loggingOut) ClaudeAccountsCopy.LOGGING_OUT else ClaudeAccountsCopy.LOG_OUT, TetherIcons.LogOut, tr("Sign out {title}", "title" to card.title), ClaudeAccountsTags.logout(id), enabled = can && !loggingOut) {
                    c.toggleConfirmLogout(id)
                }
            }
            if (c.confirmLogout == id) SignOutConfirm(card, account, c)
            login?.let { LoginRows(card, it, c, narrow, opener) }
            if (account.checkable) YearTokenRows(account, card.title, yearTokens, narrow, opener)
            if (includeRemove && !syntheticHostDefault) {
                CardRow(narrow = narrow, title = tr("Remove account"), caption = AnnotatedString(tr("Deletes the profile entry from Tether"))) {
                    AccountRemoveControls(card, account, c, narrow)
                }
            }
            AliasRows(card, c, narrow)
            if (includeRemove && !syntheticHostDefault) c.lines[id]?.let { NoteLine(it, ClaudeAccountsTags.cardLine(id)) }
        }
    }
}

/** The web's in-place question under the Sign-in row, with the same words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SignOutConfirm(card: ClaudeAccountsPresentation.Card, account: ClaudeAccount, c: ClaudeAccountsController) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val id = card.id
    val token = tokenStyle(t)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            buildAnnotatedString {
                appendSignOutQuestion({ withStyle(SpanStyle(fontWeight = FontWeight(700))) { append(card.title) } }) {
                    // The account's own folder, shown or not on the card (`hasConfigDir`), as the web's question names it.
                    // Isolated left-to-right and in line: [codeLabel]'s paragraph would break the question in three.
                    val dir = account.configDir
                    if (dir == null) {
                        append(ClaudeAccountsCopy.HOST_DEFAULT_FOLDER)
                    } else {
                        append("\u2066")
                        appendSafe(dir, SafeText.Rule.Line, token)
                        append("\u2069")
                    }
                }
            },
            color = t.ink,
            style = settingsText(type.ui, 12.48f, 400, lineHeight = 1.4f),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChangeKey(ClaudeAccountsCopy.CONFIRM_SIGN_OUT, TetherIcons.LogOut, tr("Confirm sign out {title}", "title" to card.title), ClaudeAccountsTags.logoutConfirm(id), enabled = c.canChange && account.checkable) {
                c.logout(account)
            }
            TetherKey(onClick = c::cancelLogout, classes = KeyClasses.ButtonSecondary, label = ClaudeAccountsCopy.CANCEL, modifier = Modifier.testTag(ClaudeAccountsTags.logoutCancel(id)))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountRemoveControls(
    card: ClaudeAccountsPresentation.Card,
    account: ClaudeAccount,
    c: ClaudeAccountsController,
    narrow: Boolean,
) {
    val id = card.id
    val can = c.canChange && account.checkable
    val removing = c.busy(AccountsAction.Remove, id)
    val armed = c.armedRemove == id
    val controls: @Composable () -> Unit = {
        AccountCheckbox(
            label = ClaudeAccountsCopy.ALSO_DELETE,
            checked = c.deleteCredentials[id] == true,
            enabled = can,
            description = tr("Also delete stored login for {title}", "title" to card.title),
            tag = ClaudeAccountsTags.deleteCredentials(id),
            onChange = { c.setDeleteCredentials(id, it) },
        )
        // settings-dialog.tsx `armRemove`: tap, then "Confirm remove" within 4 s (r2: it names the profile id when the card does).
        ChangeKey(
            when {
                removing -> ClaudeAccountsCopy.REMOVING
                armed -> ClaudeAccountsCopy.CONFIRM_REMOVE
                else -> ClaudeAccountsCopy.REMOVE
            },
            TetherIcons.Trash2,
            if (armed) ClaudeAccountsCopy.confirmRemoveLabel(card.title, card.idLine) else tr("Remove {title}", "title" to card.title),
            ClaudeAccountsTags.remove(id),
            enabled = can && !removing,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            c.tapRemove(account, card.title)
        }
    }
    if (narrow) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { controls() }
    } else {
        controls()
    }
}

/**
 * settings-dialog.tsx:1745-1792, the login panel: what it is waiting for and Cancel; the link (its
 * host said, opened in the phone's browser); the code field and Submit until it ends.
 */
@Composable
private fun LoginRows(card: ClaudeAccountsPresentation.Card, login: LoginPanel, c: ClaudeAccountsController, narrow: Boolean, opener: LoginLinkOpener) {
    val id = card.id
    var unopened by remember(login.link) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag(ClaudeAccountsTags.loginPanel(id))) {
        val status = when {
            login.error != null && login.status == ClaudeLoginStatus.Error -> serverSentence(login.error)
            login.starting -> ClaudeAccountsCopy.LOGIN_STARTING
            login.status == ClaudeLoginStatus.PendingUrl -> ClaudeAccountsCopy.LOGIN_WAITING
            login.status == ClaudeLoginStatus.AwaitingCode -> ClaudeAccountsCopy.LOGIN_PASTE
            login.status == ClaudeLoginStatus.Success -> ClaudeAccountsCopy.LOGIN_SIGNED_IN
            login.status == ClaudeLoginStatus.Error -> ClaudeAccountsCopy.LOGIN_FAILED
            else -> ClaudeAccountsCopy.LOGIN_STARTING
        }
        CardRow(narrow = narrow, title = ClaudeAccountsCopy.LOGIN_TITLE, caption = AnnotatedString(status), captionTag = ClaudeAccountsTags.loginStatus(id), live = true) {
            TetherKey(onClick = { c.cancelLogin(id) }, classes = KeyClasses.ButtonSecondary, label = ClaudeAccountsCopy.CANCEL, contentDescription = tr("Cancel login for {title}", "title" to card.title), modifier = cardKeyFill().testTag(ClaudeAccountsTags.loginCancel(id)))
        }
        login.link?.let { link ->
            val caption = if (link.web) ClaudeAccountsCopy.openCaption(link.shownHost) else ClaudeAccountsCopy.OPEN_CAPTION_WEB
            CardRow(narrow = narrow, title = ClaudeAccountsCopy.OPEN_TITLE, caption = AnnotatedString(caption), captionTag = ClaudeAccountsTags.loginHost(id)) {
                TetherKey(
                    onClick = { unopened = !opener.open(link) },
                    classes = KeyClasses.ButtonSecondary,
                    label = ClaudeAccountsCopy.OPEN,
                    icon = TetherIcons.ExternalLink,
                    iconSize = 14.dp,
                    contentDescription = tr("Open the sign-in link in the browser"),
                    modifier = cardKeyFill().testTag(ClaudeAccountsTags.loginOpen(id)),
                )
            }
            // r2 (security P3-1): a host that is not Anthropic's own is said, quietly (a warning, not a refusal).
            if (!link.anthropic) NoteLine(AccountsLine(ClaudeAccountsCopy.NOT_ANTHROPIC, error = true), ClaudeAccountsTags.loginNotAnthropic(id))
            if (unopened) NoteLine(AccountsLine(if (link.web) ClaudeAccountsCopy.LINK_UNOPENED else ClaudeAccountsCopy.LINK_UNOPENED_APP, error = true), ClaudeAccountsTags.loginOpen(id) + ":unopened")
        }
        if (login.link == null && login.linkRefused) {
            NoteLine(AccountsLine(ClaudeAccountsCopy.LINK_REFUSED, error = true), ClaudeAccountsTags.loginLinkRefused(id))
        }
        if (login.status != ClaudeLoginStatus.Error && login.status != ClaudeLoginStatus.Success) {
            CardRow(narrow = narrow, title = ClaudeAccountsCopy.CODE_TITLE, caption = AnnotatedString(ClaudeAccountsCopy.CODE_CAPTION), stack = true) {
                val submitting = c.busy(AccountsAction.Code, id)
                val code = c.codes[id].orEmpty()
                AccountField(
                    value = code,
                    onChange = { c.editCode(id, it) },
                    placeholder = ClaudeAccountsCopy.CODE_PLACEHOLDER,
                    description = tr("{title} authorization code", "title" to card.title),
                    tag = ClaudeAccountsTags.code(id),
                    narrow = narrow,
                    enabled = !submitting,
                    onDone = { c.submitCode(id) },
                    modifier = Modifier.weight(1f),
                )
                TetherKey(
                    onClick = { c.submitCode(id) },
                    enabled = c.canChange && !submitting && !login.starting && code.isNotBlank(),
                    classes = KeyClasses.ButtonSecondary,
                    label = if (submitting) ClaudeAccountsCopy.SUBMITTING else ClaudeAccountsCopy.SUBMIT,
                    modifier = Modifier.testTag(ClaudeAccountsTags.codeSubmit(id)),
                )
            }
            login.error?.let { NoteLine(AccountsLine(it, error = true), ClaudeAccountsTags.loginStatus(id) + ":error") }
        }
    }
}

/**
 * ta-89k: settings-dialog.tsx 90fbb9f :1810-1832, the Terminal alias row with Show / Hide, then
 * (open) "Loading alias…", the failure sentence, or the shell line with Copy and the
 * `.bashrc`/`.zshrc` snippet. The line and snippet are drawn by the one-line code rule; Copy puts
 * the raw line on the clipboard, as the web's `navigator.clipboard.writeText`.
 */
@Composable
private fun AliasRows(card: ClaudeAccountsPresentation.Card, c: ClaudeAccountsController, narrow: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val id = card.id
    val open = c.aliasOpen == id
    CardRow(narrow = narrow, title = ClaudeAccountsCopy.ALIAS_TITLE, caption = AnnotatedString(ClaudeAccountsCopy.ALIAS_CAPTION)) {
        TetherKey(
            onClick = { c.toggleAlias(id) },
            classes = KeyClasses.ButtonSecondary,
            label = if (open) ClaudeAccountsCopy.ALIAS_HIDE else ClaudeAccountsCopy.ALIAS_SHOW,
            icon = if (open) TetherIcons.ChevronDown else TetherIcons.ChevronRight,
            iconSize = 14.dp,
            contentDescription = aliasToggleDescription(open, card.title),
            modifier = cardKeyFill().testTag(ClaudeAccountsTags.alias(id)),
        )
    }
    if (!open) return
    when (val state = c.aliases[id]) {
        null, AliasState.Loading -> {
            CardLine {
                Text(
                    ClaudeAccountsCopy.ALIAS_LOADING,
                    color = t.muted,
                    style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f),
                    modifier = Modifier.testTag(ClaudeAccountsTags.aliasLoading(id)),
                )
            }
        }
        AliasState.Failed -> {
            Column {
                RowRule()
                NoteLine(AccountsLine(ClaudeAccountsCopy.ALIAS_FAILED, error = true), ClaudeAccountsTags.aliasFailed(id))
            }
        }
        is AliasState.Shown -> {
            val alias = state.alias
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            val line: @Composable (Modifier) -> Unit = { m ->
                Text(codeLabel(alias.shellLine), color = t.ink, style = settingsText(type.mono, 12f, 400, lineHeight = 1.6f), modifier = m.testTag(ClaudeAccountsTags.aliasLine(id)))
            }
            val copy: @Composable (Modifier) -> Unit = { m ->
                TetherKey(
                    onClick = {
                        scope.launch {
                            // The web's `catch {}`: a clipboard that refuses leaves the line on screen to select.
                            val took = runCatching { clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText(ClaudeAccountsCopy.ALIAS_TITLE, alias.shellLine))) }.isSuccess
                            if (took) c.aliasWasCopied(id)
                        }
                    },
                    classes = KeyClasses.ButtonSecondary,
                    label = if (c.aliasCopied == id) ClaudeAccountsCopy.COPIED else ClaudeAccountsCopy.COPY,
                    icon = TetherIcons.Copy,
                    iconSize = 14.dp,
                    contentDescription = tr("Copy the terminal alias for {title}", "title" to card.title),
                    modifier = m.testTag(ClaudeAccountsTags.aliasCopy(id)),
                )
            }
            CardLine {
                if (narrow) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        line(Modifier.fillMaxWidth())
                        copy(if (LocalSettingsRowsStack.current) Modifier.fillMaxWidth() else Modifier)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        line(Modifier.weight(1f))
                        copy(Modifier)
                    }
                }
            }
            if (alias.sourceSnippet.isNotEmpty()) {
                val code = SpanStyle(fontFamily = type.mono)
                val text = remember(alias.sourceSnippet, t, type) {
                    AnnotatedString.Builder().apply {
                        appendAliasSnippetLead(code) { withStyle(code) { appendStyled(SafeText.encode(alias.sourceSnippet, SafeText.Rule.Line), tokenStyle(t)) } }
                    }.toAnnotatedString()
                }
                CardLine {
                    Text(text, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f), modifier = Modifier.testTag(ClaudeAccountsTags.aliasSnippet(id)))
                }
            }
        }
    }
}

/** settings-dialog.tsx:1838-1862: "Add Claude account", or the nickname row with Add and Cancel. */
@Composable
private fun AddRow(c: ClaudeAccountsController, narrow: Boolean, topGap: Boolean) {
    if (!c.adding) {
        TetherKey(
            onClick = c::openAdd,
            enabled = c.canChange,
            classes = KeyClasses.ButtonSecondary,
            label = ClaudeAccountsCopy.ADD,
            icon = TetherIcons.Plus,
            iconSize = 14.dp,
            modifier = Modifier.padding(top = if (topGap) 20.dp else 0.dp).testTag(ClaudeAccountsTags.Add),
        )
        return
    }
    val adding = c.busy(AccountsAction.Add)
    Column(Modifier.padding(top = if (topGap) 8.dp else 0.dp)) {
        CardRow(narrow = narrow, title = ClaudeAccountsCopy.NICKNAME, caption = AnnotatedString(ClaudeAccountsCopy.NICKNAME_CAPTION), stack = true) {
            AccountField(
                value = c.addText,
                onChange = c::editAdd,
                placeholder = ClaudeAccountsCopy.PLACEHOLDER,
                description = ClaudeAccountsCopy.NICKNAME_FIELD,
                tag = ClaudeAccountsTags.AddField,
                narrow = narrow,
                enabled = !adding,
                focusOnStart = true,
                onDone = { c.submitAdd() },
                modifier = Modifier.weight(1f),
            )
            TetherKey(
                onClick = { c.submitAdd() },
                enabled = c.canChange && !adding && c.addText.isNotBlank(),
                classes = KeyClasses.ButtonSecondary,
                label = if (adding) ClaudeAccountsCopy.ADDING else ClaudeAccountsCopy.ADD_KEY,
                modifier = Modifier.testTag(ClaudeAccountsTags.AddSubmit),
            )
            TetherKey(onClick = c::cancelAdd, classes = KeyClasses.ButtonSecondary, label = ClaudeAccountsCopy.CANCEL, modifier = Modifier.testTag(ClaudeAccountsTags.AddCancel))
        }
    }
}

/** r2: an id longer than this is cut in the MIDDLE, so its end (a "-2" suffix) always shows (ta-895). */
internal const val ACCOUNT_ID_SHOWN = 96

/** The raw parts of [id] to draw: the whole id, or its head and tail cut at cluster boundaries. */
internal fun accountIdParts(id: String): List<String> {
    if (id.length <= ACCOUNT_ID_SHOWN) return listOf(id)
    val half = (ACCOUNT_ID_SHOWN - 1) / 2
    val headEnd = TextCut.boundaryAtOrBefore(id, half)
    val tailStart = TextCut.boundaryAtOrBefore(id, id.length - half, floor = headEnd)
    return listOf(id.substring(0, headEnd), id.substring(tailStart))
}

/**
 * A profile id as drawn (ta-895's New session picker): the one-line rule ([SafeText.Rule.Line]:
 * hidden code points and line breaks as tokens) in an LTR paragraph, breakable anywhere, never cut
 * at its end.
 */
@Composable
private fun accountIdText(id: String): AnnotatedString {
    val t = LocalTetherTokens.current
    return remember(id, t) {
        val style = tokenStyle(t)
        AnnotatedString.Builder(id.length * 2).apply {
            withStyle(ParagraphStyle(textDirection = codeDirection)) {
                accountIdParts(id).forEachIndexed { i, part ->
                    if (i > 0) append("…")
                    appendStyled(SafeText.breakAnywhere(SafeText.encode(part, SafeText.Rule.Line)), style)
                }
            }
        }.toAnnotatedString()
    }
}

/** A change's key: enabled only when a change may start. */
@Composable
private fun ChangeKey(
    label: String,
    icon: ImageVector,
    description: String,
    tag: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    TetherKey(
        onClick = onClick,
        enabled = enabled,
        classes = KeyClasses.ButtonSecondary,
        label = label,
        icon = icon,
        iconSize = 14.dp,
        contentDescription = description,
        modifier = modifier.testTag(tag),
    )
}

/**
 * `.settings-server-input` for a nickname or the authorization code: the web's plain text field
 * (the owner's standing rule: no app-only guard on it). The code lives only in the controller
 * (plain state, never saved), dropped once the server took it, on cancel and on close.
 */
@Composable
private fun AccountField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    description: String,
    tag: String,
    narrow: Boolean,
    enabled: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    focusOnStart: Boolean = false,
) {
    val t = LocalTetherTokens.current
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    if (focusOnStart) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val style = serverFieldStyle(narrow)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        singleLine = true,
        textStyle = style.copy(color = t.ink),
        cursorBrush = SolidColor(t.violet),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
            .testTag(tag)
            .semantics { contentDescription = description }
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner -> ServerFieldBox(enabled, focused, style, if (value.isEmpty()) AnnotatedString(placeholder) else null, inner) },
    )
}

/** `.settings-model-default`'s checkbox and label (the material layer's violet tick); state announced, never colour alone. */
@Composable
private fun AccountCheckbox(label: String, checked: Boolean, enabled: Boolean, description: String, tag: String, onChange: (Boolean) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier
            .testTag(tag)
            .heightIn(min = 44.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onChange,
            )
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(16.dp)
                .cssSurface(RoundedCornerShape(3.dp), if (checked) t.violetStrong else t.graphite, if (checked) null else CssBorder(1.dp, t.muted), emptyList()),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(TetherIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        }
        Text(label, color = if (enabled) t.ink else t.faint, style = settingsText(type.ui, 13f, 500, lineHeight = 1.5f))
    }
}

/** A line under a card or the section: the web's `.settings-field-note.is-warning`, or a quiet status (words and glyph, never colour alone). */
@Composable
internal fun NoteLine(line: AccountsLine, tag: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier
            .testTag(tag)
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = if (line.error) LiveRegionMode.Assertive else LiveRegionMode.Polite }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(if (line.error) TetherIcons.TriangleAlert else TetherIcons.Check, contentDescription = null, tint = if (line.error) t.warning else t.muted, modifier = Modifier.padding(top = 2.dp).size(13.dp))
        Text(serverSentence(line.text), color = if (line.error) t.warning else t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f))
    }
}

/**
 * C2 (studio.css:975, `align-items: stretch`; globals.css:3217): at 560 dp and under a key that is a direct child of an
 * account card's server row (Cancel, Open, Show/Hide, Copy) spans the row; above it keeps its own width.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.cardKeyFill(): Modifier =
    if (LocalSettingsRowsStack.current) Modifier.weight(1f) else Modifier

/** A `.settings-row` in a card that holds only text (or the alias line and its key): the rule, then 17 above and below, 78 at least. */
@Composable
private fun CardLine(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        RowRule()
        Box(Modifier.fillMaxWidth().heightIn(min = 78.dp).padding(vertical = 17.dp), contentAlignment = Alignment.CenterStart) { content() }
    }
}

/**
 * A `.settings-row` inside a card (`.engine-card-body .settings-row:first-child { border-top: 0 }`).
 * [stack]: a field row: the controls get their own line under the text, on every width.
 */
@Composable
internal fun CardRow(
    narrow: Boolean,
    title: String,
    caption: AnnotatedString,
    captionTag: String? = null,
    first: Boolean = false,
    live: Boolean = false,
    stack: Boolean = false,
    keys: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (!first) RowRule()
        val text: @Composable (Modifier) -> Unit = { m ->
            val tagged = if (captionTag != null) m.testTag(captionTag) else m
            SettingsRowText(title, caption, if (live) tagged.semantics { liveRegion = LiveRegionMode.Polite } else tagged)
        }
        if (narrow || stack) {
            Column(Modifier.fillMaxWidth().heightIn(min = 78.dp).padding(vertical = 17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                text(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { keys() }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 78.dp).padding(vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                text(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { keys() }
            }
        }
    }
}

private val SYNC_CATEGORIES by perLanguage {
    listOf("plugins" to tr("Plugins"), "skills" to tr("Skills"), "mcp" to tr("MCP servers"), "hooks" to tr("Hooks"))
}

/**
 * ClaudeAccountSyncSection (settings-dialog.tsx:1241-1376): the mode, the categories when it is
 * "selected", the primary account when it syncs, the warning, the status with Sync now. Each change
 * saves the whole config at once, as on the web. A mode this client does not know is shown, never
 * written back.
 */
@Composable
private fun SyncRows(sync: ClaudeAccountsPresentation.SyncView, c: ClaudeAccountsController, narrow: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shown = c.state.sync ?: return
    val config = shown.config
    val editable = c.canChange && config.mode != ClaudeSyncMode.Unknown
    val accounts = c.state.accounts.orEmpty()
    Column(Modifier.testTag(ClaudeAccountsTags.Sync).padding(top = 20.dp)) {
        SettingsRow(
            kind = RowKind.Server,
            narrow = narrow,
            text = { m -> SettingsRowText(tr("Sync across accounts"), AnnotatedString(tr("Share plugins, skills, MCP servers, and hooks between your Claude accounts")), m) },
            control = { m ->
                val modes = listOf(ClaudeSyncMode.All, ClaudeSyncMode.Selected, ClaudeSyncMode.None)
                TetherSelect(
                    options = modes.map { TetherSelectOption(it.name, ClaudeAccountsPresentation.modeLabel(it)) },
                    selectedValue = config.mode.name,
                    onSelect = { o -> modes.firstOrNull { it.name == o.value }?.let { c.saveSync { now -> now.copy(mode = it) } } },
                    enabled = editable,
                    placeholder = ClaudeAccountsPresentation.modeLabel(config.mode),
                    // The chosen value is said with the row's name (the trigger's own label is not read out).
                    contentDescription = tr("Sync across accounts: {modeLabel}", "modeLabel" to ClaudeAccountsPresentation.modeLabel(config.mode)),
                    modifier = (if (LocalSettingsRowsStack.current) Modifier.fillMaxWidth(0.52f) else m.maxWidthFraction(if (narrow) 0.52f else 0.50f)).testTag(ClaudeAccountsTags.SyncMode),
                )
            },
        )
        if (config.mode == ClaudeSyncMode.Selected) {
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                text = { m -> SettingsRowText(tr("Categories"), AnnotatedString(tr("Only these are kept in sync")), m) },
                control = { m ->
                    androidx.compose.foundation.layout.FlowRow(m, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        SYNC_CATEGORIES.forEach { (key, label) ->
                            val on = when (key) {
                                "plugins" -> config.categories.plugins
                                "skills" -> config.categories.skills
                                "mcp" -> config.categories.mcp
                                else -> config.categories.hooks
                            }
                            AccountCheckbox(
                                label = label,
                                checked = on,
                                enabled = editable,
                                description = tr("Sync {label}", "label" to label),
                                tag = ClaudeAccountsTags.syncCategory(key),
                                onChange = { v ->
                                    // r3 (security F2): built on the config as it is at the tap, not as drawn.
                                    c.saveSync { now ->
                                        val k = now.categories
                                        now.copy(
                                            categories = when (key) {
                                                "plugins" -> k.copy(plugins = v)
                                                "skills" -> k.copy(skills = v)
                                                "mcp" -> k.copy(mcp = v)
                                                else -> k.copy(hooks = v)
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    }
                },
            )
        }
        if (config.mode != ClaudeSyncMode.None) {
            val capable = accounts.filter { it.syncEligible }
            val titles = accounts.associate { it.id to ClaudeAccountsPresentation.card(it, null).title }
            val alike = LookAlike.collisions(accounts.map { titles.getValue(it.id) })
            val label: (ClaudeAccount) -> String = { a ->
                val i = accounts.indexOf(a)
                if (i in alike) "${titles.getValue(a.id)} · ${LabelText.visibleValue(a.id)}" else titles.getValue(a.id)
            }
            val primaryMissing = config.primaryAccountId == null
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                text = { m -> SettingsRowText(tr("Primary account"), AnnotatedString(tr("Its plugins/skills/hooks/MCP servers are what the others receive")), m) },
                control = { m ->
                    TetherSelect(
                        options = listOf(TetherSelectOption("", if (primaryMissing) tr("Choose a primary account…") else tr("None"), disabled = true)) +
                            capable.map { TetherSelectOption(it.id, label(it)) },
                        selectedValue = config.primaryAccountId?.takeIf { p -> capable.any { it.id == p } } ?: "",
                        onSelect = { o -> if (o.value.isNotEmpty()) c.saveSync { now -> now.copy(primaryAccountId = o.value) } },
                        enabled = editable,
                        placeholder = ClaudeAccountsPresentation.primaryValue(sync.rows),
                        contentDescription = tr("Primary account for sync: {account}", "account" to ClaudeAccountsPresentation.primaryValue(sync.rows)),
                        modifier = (if (LocalSettingsRowsStack.current) Modifier.fillMaxWidth(0.52f) else m.maxWidthFraction(if (narrow) 0.52f else 0.50f)).testTag(ClaudeAccountsTags.SyncPrimary),
                    )
                },
            )
        }
        sync.warning?.let {
            RowRule()
            Text(it, color = t.warning, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f), modifier = Modifier.padding(vertical = 14.dp))
        }
        SettingsRow(
            kind = RowKind.Server,
            narrow = narrow,
            text = { m ->
                val summary = if (c.syncSaves > 0) ClaudeAccountsCopy.SAVING else sync.summary
                SettingsRowText(tr("Sync status"), AnnotatedString(summary), m.semantics { liveRegion = LiveRegionMode.Polite })
            },
            control = { m ->
                val running = c.busy(AccountsAction.SyncRun)
                TetherKey(
                    onClick = { c.runSync() },
                    enabled = sync.canRun && c.canChange && !running,
                    classes = KeyClasses.ButtonSecondary,
                    label = if (running) ClaudeAccountsCopy.SYNCING else ClaudeAccountsCopy.SYNC_NOW,
                    icon = if (running) TetherIcons.Loader else TetherIcons.RefreshCw,
                    iconSize = 14.dp,
                    modifier = m.testTag(ClaudeAccountsTags.SyncNow),
                )
            },
        )
        c.syncLine?.let { NoteLine(it, ClaudeAccountsTags.SyncLine) }
    }
}

/** The source-snippet line: the two shell files in [code], then what [snippet] draws. */
internal fun AnnotatedString.Builder.appendAliasSnippetLead(code: SpanStyle, snippet: AnnotatedString.Builder.() -> Unit) {
    appendSlots(
        tr("Add this once to your {bashrc}/{zshrc} to keep aliases in sync automatically: {snippet}"),
        "bashrc" to { withStyle(code) { append(".bashrc") } },
        "zshrc" to { withStyle(code) { append(".zshrc") } },
        "snippet" to snippet,
    )
}

/** The sign-out question, around the account's name and its folder. */
internal fun AnnotatedString.Builder.appendSignOutQuestion(title: AnnotatedString.Builder.() -> Unit, folder: AnnotatedString.Builder.() -> Unit) {
    appendSlots(tr("Sign out of {title} (Claude Code), folder {folder}?"), "title" to title, "folder" to folder)
}

internal fun aliasToggleDescription(open: Boolean, title: String): String = if (open) {
    tr("Hide the terminal alias for {title}", "title" to title)
} else {
    tr("Show the terminal alias for {title}", "title" to title)
}
