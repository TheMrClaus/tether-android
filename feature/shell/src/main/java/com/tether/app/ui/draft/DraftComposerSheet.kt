package com.tether.app.ui.draft

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag as testTagProperty
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.zIndex
import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.chat.GitHubWorkCopy
import com.tether.app.ui.components.focusRing
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.disabled
import com.tether.app.ui.components.tetherWell
import com.tether.app.protocol.SessionCommandOption
import com.tether.app.protocol.reduce.SlashReasons
import com.tether.app.protocol.reduce.slashMatches
import com.tether.app.protocol.reduce.slashQueryOf
import com.tether.app.ui.chat.SlashCommandMenu
import com.tether.app.ui.chat.newChatCommandRows
import com.tether.app.client.WorktreeModes
import com.tether.app.client.WorktreeCopy
import com.tether.app.client.resolveSelectedAccountKey
import com.tether.app.ui.chat.ApprovalsControlTags
import com.tether.app.ui.chat.ControlSelect
import com.tether.app.ui.draft.launcher.AccountCards
import com.tether.app.ui.draft.launcher.AccountsCaption
import com.tether.app.ui.draft.launcher.EXPANDED_ACCOUNT_COLUMNS
import com.tether.app.ui.draft.launcher.RING_ROOM
import com.tether.app.ui.draft.launcher.HarnessStrip
import com.tether.app.ui.draft.launcher.HarnessStripPlaceholder
import com.tether.app.ui.draft.launcher.HarnessTileUi
import com.tether.app.ui.draft.launcher.LauncherBlockHead
import com.tether.app.ui.draft.launcher.launcherLabelStyle
import com.tether.app.ui.draft.launcher.LauncherCellKind
import com.tether.app.ui.draft.launcher.LauncherModelPanel
import com.tether.app.ui.draft.launcher.LauncherNameSpec
import com.tether.app.ui.draft.launcher.LauncherSettingsGrid
import com.tether.app.ui.draft.launcher.PHONE_ACCOUNT_COLUMNS
import com.tether.app.client.HandoverDraftState
import com.tether.app.ui.shell.cssText
import com.tether.app.client.ConnectionState
import com.tether.app.client.DraftComposerState
import com.tether.app.client.DraftSessionOptions
import com.tether.app.client.DraftSessionOptionsModel
import com.tether.app.client.DraftSubmitResult
import com.tether.app.client.NewSessionGuard
import com.tether.app.client.NewSessionRow
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.FolderPickerDialog
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.chat.AttachSheet
import com.tether.app.ui.chat.ComposerEnter
import com.tether.app.ui.chat.ControlPill
import com.tether.app.ui.chat.composerEnter
import com.tether.app.ui.chat.composerKeys
import com.tether.app.ui.chat.insertNewline
import com.tether.app.ui.chat.DraftAttachmentStager
import com.tether.app.ui.chat.StagedAttachmentChip
import com.tether.app.ui.chat.UserBubble
import com.tether.app.ui.chat.rememberDraftAttachmentPickers
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.components.sheetScrim
import com.tether.app.ui.components.originalWords
import com.tether.app.ui.components.windowWidthDp
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.prefs.TetherPreferences
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.sidebar.SidebarController
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.text.codeLabel
import com.tether.app.ui.draft.launcher.LauncherBody
import com.tether.app.ui.draft.launcher.LauncherHairline
import com.tether.app.ui.draft.launcher.rememberLauncherPrompt
import com.tether.app.ui.draft.launcher.PROMPT_CHROME
import com.tether.app.ui.draft.launcher.PROMPT_LINE_HEIGHT
import com.tether.app.ui.draft.launcher.PROMPT_MIN_LINES
import com.tether.app.ui.draft.launcher.promptBoxCap
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.util.compactPath
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * ta-abm (T8.1 slice 2): the new-session draft composer sheet — components/draft-composer.tsx inside
 * dashboard.tsx's `.draft-dialog` (887c222) — driven by ta-8cv's [com.tether.app.client.DraftComposerModel].
 *
 * The draft lives in the view model, as the web keeps useDraftComposer at dashboard level: the sheet
 * only draws it, so closing and reopening it, a rotation, a recreated activity and a session switch
 * keep the text, the folder, the provider pick and the attachments; a server switch drops them (the
 * engine's per-origin rule). r2: on a phone it takes the window as the web's dialog does (the
 * keyboard lifts it, so Send stays above the keyboard); on an expanded window, the web's centred dialog.
 *
 * Contents, in the web's order: the project row (the working-folder chip with its quick picks and
 * "Browse for another folder…"), the provider and profile rows (ta-895's rendering, a tap picks the
 * row), the error / notice lines, the staged attachments, and the message well with the paperclip
 * (the T7.4 sheet) and Send. Send creates the session AND sends the first message, as on the web.
 * While the create is in flight the sheet gives way to [DraftLaunching] on the shell's stage.
 *
 * ta-2uq (slice 3): the live row's ModelSelector chip ([ModelSelectorChip]) replaces the provider
 * rows: it opens the model browser ([ModelBrowserFrame]), whose "all" view lists those rows, and a
 * pick sets the draft's row (provider / profile) and model together, as on the web.
 *
 * ta-xki (slice 4), W10d-A: Effort and Mode are launcher controls now (the Effort segments under the Model trigger and the
 * Mode cell of the settings grid); the old settings hub is gone, and the Model trigger opens the browser scoped to the account.
 *
 * ta-23f (slice 5): the worktree select beside the folder chip and its detail row under the project
 * row ([WorktreeSelect], [WorktreeDetails]); while isolation is on the sheet asks the server what the
 * folder's repo offers (the engine's matched `worktree-inspect`) for the web's setup note. A Send that
 * may run the project's setup sends at once, as on the web (ta-coik.11).
 *
 * T8.4: the "GitHub issues" and "Pull requests" buttons after the worktree select (draft-composer.tsx
 * :347-355) and the two-tab dialog they open ([GitHubWorkDialog]); a row's "Work on this issue" /
 * "Review this PR" sets the draft's text and folder as the web's `onWork` does, and "Set up GitHub
 * connection" opens Settings on the GitHub connection ([DraftComposerHost]'s `onOpenGitHubSettings`).
 */

/** Test tags of the sheet (behaviour tests and goldens). */
object DraftComposerTags {
    const val Sheet = "draft-sheet"
    const val Close = "draft-close"
    /** ta-y3dw: the header (the bar and its hairline) and, on the centred card, the subtitle that moved into the body. */
    const val Header = "draft-header"
    const val Subtitle = "draft-subtitle"
    const val WorkspaceChip = "draft-workspace-chip"
    const val WorkspacePopover = "draft-workspace-popover"
    const val Browse = "draft-workspace-browse"
    const val LiveRow = ModelBrowserTags.LiveRow
    const val Error = "draft-error"
    const val Notice = "draft-notice"
    const val HarnessCaption = "draft-harness-caption"
    const val PasteHint = "draft-paste-hint"
    const val SendBusy = "draft-send-busy"
    /** ta-m7ef: the setup check's tr("Checking what this project's setup would run…") line. */
    const val SetupChecking = "draft-setup-checking"
    /** ta-m7ef: the setup confirmation panel and its keys. */
    const val SetupConfirm = "draft-setup-confirm"
    const val SetupRun = "draft-setup-run"
    const val SetupCancel = "draft-setup-cancel"
    const val Attachments = "draft-attachments"
    const val Input = "draft-input"
    const val Attach = "draft-attach"
    const val AttachLabel = "draft-attach-label"
    const val Send = "draft-send"
    const val SendArrow = "draft-send-arrow"
    /** The sheet's foot (inside its padding): the sheet's bottom less this one's is the composer's bottom padding. */
    const val Composer = "draft-composer"
    /** The prompt box (the field and its attach row) and, on the expanded card, the footer's Cancel. */
    const val PromptBox = "draft-prompt-box"

    /** The prompt box's keyboard hint (Expanded only): a tag on a node with no text, the hint stays out of the accessibility tree. */
    const val Hint = "draft-message-hint"
    const val Cancel = "draft-cancel"
    /** W34: the Session name row (label, field, helper) and, in handover mode, the isolation note, explainer, Pi note, CTA. */
    const val NameRow = "draft-name-row"
    const val NameField = "draft-name"
    const val NameHint = "draft-name-hint"
    const val IsolationNote = "draft-handover-folder-note"
    const val Explainer = "draft-handover-explainer"
    const val PiNote = "draft-handover-pi-note"
    const val HandoverCta = "draft-handover-cta"
    const val HandoverInterrupt = "draft-handover-interrupt"
    const val Blocked = "draft-handover-blocked"
    const val Launching = "draft-launching"
    fun quickPick(path: String) = "draft-quick-pick:$path"
}

/** ta-b23n: the box shadow the sheet draws (the docked sheet's lies off the window, so tests read it here). */
internal val DraftSheetShadowKey = SemanticsPropertyKey<List<CssShadow>>("DraftSheetShadow")

/** The sheet's corner and 1dp edge, read by tests. */
internal data class DraftSheetEdge(val radius: androidx.compose.ui.unit.Dp, val border: CssBorder?)
internal val DraftSheetEdgeKey = SemanticsPropertyKey<DraftSheetEdge>("DraftSheetEdge")

/** The web's full-window `.draft-dialog`: below 48rem (launcher-frame.css:319 `max-width: 47.9375rem`); from 768 the card. */
internal const val DRAFT_SHEET_MAX_WIDTH_DP = 767

/**
 * A window lower than this (a phone on its side) takes the full form at any width. The web keeps its card there, but it
 * has no system bars to give up; between the app's bars the card leaves the options no room.
 */
internal const val DRAFT_SHORT_WINDOW_DP = 480

/** launcher-frame.css:9 `width: min(51rem, calc(100vw - 3rem))`. */
private val DRAFT_CARD_MAX_WIDTH = 816.dp
private val DRAFT_CARD_GUTTER = 48.dp

/** `--r-glass-dialog` (app/tokens.css:28; the token generator does not carry it). */
private val DRAFT_GLASS_CORNER = 20.dp

/** dashboard.tsx `.draft-dialog-head`. */
internal val DRAFT_TITLE: String get() = tr("New session")
internal val DRAFT_SUBTITLE: String get() = tr("Choose harness, account, model and folder, then send the first message.")

/** draft-composer.tsx textarea: placeholder and accessible name. */
internal val DRAFT_PLACEHOLDER: String get() = tr("Message the new session…")
internal val DRAFT_INPUT_LABEL: String get() = tr("Message the new session")

/** ta-y3dw: the hint under the field says the rule that is true for the keyboard in use. */
internal val DRAFT_HINT_HARDWARE: String get() = tr("Enter send · Shift Enter new line")
internal val DRAFT_HINT_TOUCH: String get() = tr("Enter new line")

/** ta-y3dw: the hint for the keyboard in use: a physical, exposed QWERTY keyboard sends on Enter; a touch keyboard does not. */
internal fun draftHintFor(config: android.content.res.Configuration): String =
    if (config.keyboard == android.content.res.Configuration.KEYBOARD_QWERTY && config.hardKeyboardHidden == android.content.res.Configuration.HARDKEYBOARDHIDDEN_NO) {
        DRAFT_HINT_HARDWARE
    } else {
        DRAFT_HINT_TOUCH
    }

/** The header bar (56dp, spec §2) and its Close key (a 20dp slot, a 16dp glyph, a 48dp touch target). */
private val DRAFT_BAR = 56.dp
private val DRAFT_BAR_CARD = 64.dp
private val ROW_WS_MAX = 208.dp
private val DRAFT_CLOSE_KEY = 44.dp
private val DRAFT_CLOSE_GLYPH = 16.dp
private val DRAFT_CLOSE_TARGET = 48.dp

/** ta-y3dw: the project row's width rules (DraftProjectRow). */

/** How long an attachment flash stays (draft-composer.tsx flash: 6000 ms). */
internal const val DRAFT_NOTICE_MS = 6_000L

/** lib/draft-form.ts WorkspaceQuickPick. */
@Immutable
data class WorkspaceQuickPick(val kind: String, val label: String, val path: String)

/** lib/draft-form.ts buildWorkspaceQuickPicks (pinned → default → current → root, deduped, blanks skipped). */
fun workspaceQuickPicks(pinned: List<String>, defaultWorkspace: String?, currentWorkspace: String?, workspaceRoot: String?): List<WorkspaceQuickPick> {
    val input = com.tether.app.protocol.tree.JsObj.of(
        "pinnedProjects" to com.tether.app.protocol.tree.JsArr.of(pinned.map(::JsStr)),
        "defaultWorkspace" to JsStr(defaultWorkspace.orEmpty()),
        "currentWorkspace" to JsStr(currentWorkspace.orEmpty()),
        "workspaceRoot" to JsStr(workspaceRoot.orEmpty()),
    )
    return com.tether.app.protocol.helpers.DraftForm.buildWorkspaceQuickPicks(input).mapNotNull { v ->
        val o = v as? com.tether.app.protocol.tree.JsObj ?: return@mapNotNull null
        fun str(k: String) = (o[k] as? JsStr)?.value.orEmpty()
        WorkspaceQuickPick(str("kind"), str("label"), str("path"))
    }
}

/** dashboard.tsx draftProviderLabel: the row's label, else its engine's, else the engine id; "agent" with none. */
fun draftProviderLabel(row: NewSessionRow?, providers: List<ProviderInfo>): String {
    if (row == null) return tr("agent")
    val entryLabel = row.label?.let { com.tether.app.client.LabelText.label(it) }?.takeIf { it.isNotEmpty() }
    return entryLabel ?: providers.firstOrNull { it.id == row.choice.provider }?.label?.let { com.tether.app.client.LabelText.label(it) }?.takeIf { it.isNotEmpty() } ?: row.choice.provider
}

/** What the sheet draws (everything it reads, gathered by [DraftComposerHost]; the goldens seed it). */
@Immutable
class DraftSheetInputs(
    val draft: DraftComposerState,
    /** ta-2uq: what the Model chip and its browser draw. */
    val browser: ModelBrowserInputs,
    val quickPicks: List<WorkspaceQuickPick>,
    val workspaceRoot: String,
    /** The engine's first readiness reason ("" = ready), in the web's order. */
    val readiness: String,
    /** An attachment flash (draft-composer.tsx `notice`), shown while there is no error. */
    val notice: String? = null,
    /** ta-2uq: the model browser is up (the chip is drawn active). */
    val browserOpen: Boolean = false,
    /** ta-xki: the draft's Effort and Mode ([com.tether.app.client.DraftSessionOptionsModel]). */
    val options: DraftSessionOptions = DraftSessionOptions.None,
    /** W34: the server speaks protocol >= 151 ([com.tether.app.client.Handover.v151]): the Session name row is drawn (ordinary New Session too). */
    val v151: Boolean = false,
    /** W10d-A: the usage reading the account cards draw (null = not read yet) and whether the fetch ended in an error. */
    val usage: com.tether.app.client.AccountsUsage? = null,
    val usageFailed: Boolean = false,
    /** The server's providers' labels (ProviderInfo), the strip's names; the built-in table is the fallback. */
    val providerLabels: Map<String, String> = emptyMap(),
    /** ta-dznd: the handover source has a running turn and the server's `interrupt` takes the instruction row (protocol >= 193). */
    val handoverInterruptOffered: Boolean = false,
    /** W129: the rows of the "/" menu for this provider, account and folder (empty: no list, no menu). */
    val commands: List<SessionCommandOption> = emptyList(),
)

/** What the sheet's controls do. */
class DraftSheetActions(
    val onClose: () -> Unit = {},
    val onText: (String) -> Unit = {},
    /** ta-2uq: the Model chip (opens or closes the model browser). */
    val onModelChip: () -> Unit = {},
    val onPickFolder: (String) -> Unit = {},
    val onBrowse: () -> Unit = {},
    val onAttach: () -> Unit = {},
    val onRemoveAttachment: (Long) -> Unit = {},
    val onSubmit: () -> Unit = {},
    /** W34: the Session name field's text. */
    val onName: (String) -> Unit = {},
    /** W34: the CTA of handover mode ("Hand over"): one-way, never sent from the name field. */
    val onSubmitHandover: () -> Unit = {},
    /** ta-dznd: "Interrupt and hand over". */
    val onSubmitHandoverInterrupt: () -> Unit = {},
    /** ta-xki: an Effort pick (a variant value). */
    val onSelectEffort: (String) -> Unit = {},
    /**
     * ta-xki: a Mode pick (an elevated one too: an ordinary choice, no confirmation), with the provider
     * the control was drawn for (r2, security F1: a pick drawn for another provider changes nothing).
     */
    val onSelectMode: (mode: String, drawnFor: String) -> Unit = { _, _ -> },
    /** ta-xki: opencode's Auto chip, with the provider it was drawn for. */
    val onToggleAuto: (drawnFor: String) -> Unit = {},
    /** Reasonix's Approvals pick, with the provider the control was drawn for. */
    val onSelectToolApproval: (value: String, drawnFor: String) -> Unit = { _, _ -> },
    /** W10d-A: an account card or a harness tile (the account key it resolves to). */
    val onSelectAccount: (String) -> Unit = {},
    /** ta-23f: the worktree select ("local" or a mode). */
    val onSelectIsolation: (String) -> Unit = {},
    /** ta-23f: one worktree detail field typed or filled from a suggestion. */
    val onWorktreeField: (com.tether.app.client.WorktreeField, String) -> Unit = { _, _ -> },
    /** T8.4: the "GitHub issues" / "Pull requests" buttons (open the dialog on that tab). */
    val onGitHub: (GitHubWorkTab) -> Unit = {},
    /** ta-m7ef: "Run setup and start" — create with the consent the confirmation showed. */
    val onConfirmSetup: () -> Unit = {},
    /** ta-m7ef: "Cancel" on the setup confirmation — back to the draft; nothing is created. */
    val onCancelSetup: () -> Unit = {},
    /** W129: a command picked from the "/" menu. */
    val onPickCommand: (SessionCommandOption) -> Unit = {},
)

private const val MENU_HEIGHT_SHARE = 0.3f
private val MENU_MIN_HEIGHT = 96.dp
private val MENU_MAX_HEIGHT = 240.dp

/** Why a row cannot run on a chat that does not exist yet (the web's `commandReason`). */
private fun newChatReason(command: SessionCommandOption): String =
    SlashReasons.newChat(command.unavailableReason.orEmpty(), command.name, if (command.name == "model") "model" else "other")
        ?: SlashReasons.reason(command.unavailableReason.orEmpty())

private fun DraftComposerState.cwd(): String = (form["cwd"] as? JsStr)?.value.orEmpty()

private fun DraftComposerState.key(): String = (form["key"] as? JsStr)?.value.orEmpty()

/**
 * draft-composer.tsx sendDisabled: nothing to send, a create in flight, a setup check or confirmation
 * pending (v143, `setupPending`), or a readiness reason.
 */
internal fun sendDisabled(draft: DraftComposerState, readiness: String): Boolean =
    (draft.text.isBlank() && draft.staged.isEmpty()) || draft.creating || draft.setupChecking || draft.checkingCommand || draft.setupConfirmation != null || readiness.isNotEmpty()

/**
 * The sheet wired to the view model: up while the operator is composing ([TetherViewModel.draftOpen])
 * and no create holds the draft. Opening it asks for a fresh catalog (and again when the link comes
 * back while it is up), as ta-895's picker did.
 */
@Composable
fun DraftComposerHost(
    vm: TetherViewModel,
    prefs: UiPrefs,
    onOpenGitHubSettings: (() -> Unit)? = null,
    /** W10d-A: the Accounts usage the cards draw (read inside the dialog, so the shell does not recompose on a tick). */
    usage: () -> com.tether.app.client.AccountsUsage? = { null },
    usageFailed: () -> Boolean = { false },
    /** D8: runs once when the sheet opens: the shell asks for a usage reading when it has none or an old one. Never opens the Accounts dialog. */
    onOpened: () -> Unit = {},
) {
    val open by vm.draftOpen.collectAsStateWithLifecycle()
    val draft by vm.draftComposer.state.collectAsStateWithLifecycle()
    if (!open || draft.creating) return
    DraftComposerDialog(vm, prefs, onOpenGitHubSettings, usage, usageFailed, onOpened)
}

@Composable
private fun DraftComposerDialog(
    vm: TetherViewModel,
    prefs: UiPrefs,
    onOpenGitHubSettings: (() -> Unit)?,
    usage: () -> com.tether.app.client.AccountsUsage?,
    usageFailed: () -> Boolean,
    onOpened: () -> Unit,
) {
    val client = vm.client
    val composer = vm.draftComposer
    val draft by composer.state.collectAsStateWithLifecycle()
    val connection by client.connection.collectAsStateWithLifecycle()
    val catalog by client.providerCatalog.collectAsStateWithLifecycle()
    val live by client.providerCatalogLive.collectAsStateWithLifecycle()
    val providers by client.providers.collectAsStateWithLifecycle()
    val origin by client.consentOrigin.collectAsStateWithLifecycle()
    val root by client.workspaceRoot.collectAsStateWithLifecycle()
    val directories by client.directories.collectAsStateWithLifecycle()
    val picked by vm.currentWorkspace.collectAsStateWithLifecycle()
    val preferences by remember(prefs, client) { prefs.preferencesFor(client.serverUrl) }.collectAsStateWithLifecycle(initialValue = TetherPreferences.Default)
    val linkEpoch by client.linkEpoch.collectAsStateWithLifecycle()
    val serverProtocol by client.serverProtocolVersion.collectAsStateWithLifecycle()
    val connected = connection == ConnectionState.Connected
    LaunchedEffect(connected) { if (connected) client.requestProviderCatalog() }
    // D8: one usage fetch per opening (the lambda guards: not while one runs, not while the reading is fresh).
    LaunchedEffect(Unit) { onOpened() }
    // ta-23f: draft-composer.tsx's effect on [useWorktree, cwd]: ask what the folder's repo offers while
    // isolation is on (here also on a new socket, whose answer replaces the dropped one). Once per
    // folder per socket; the engine takes only the answer to its own question.
    val isolated = draft.form["useWorktree"] == com.tether.app.protocol.tree.JsBool.TRUE
    LaunchedEffect(isolated, draft.cwd(), linkEpoch, connected) { if (isolated && connected) composer.inspectWorktree() }
    // ta-2uq: the browser belongs to one server: a switch closes it (the draft is dropped with it).
    val browser = rememberSaveable(origin, saver = ModelBrowserState.Saver) { ModelBrowserState() }
    // model-browser.tsx onOpen: opening the browser asks the server for a fresh catalog (the same request frame; the due
    // lists are probed server-side and pushed back). Once per opening.
    LaunchedEffect(browser.open) { if (browser.open) client.requestProviderCatalog() }
    val collator = remember { com.tether.app.ui.chat.IcuJsCollator.forLocale() }

    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeAt by remember { mutableStateOf(0L) }
    LaunchedEffect(noticeAt) {
        if (notice != null) {
            delay(DRAFT_NOTICE_MS)
            notice = null
        }
    }
    fun flash(message: String) {
        notice = message
        noticeAt += 1
    }
    val stager = remember(composer) { DraftAttachmentStager(composer) }
    val pickers = rememberDraftAttachmentPickers(
        onSources = { sources -> scope.launch { stager.stage(sources).lastOrNull()?.let(::flash) } },
        onFlash = ::flash,
    )
    var attachOpen by rememberSaveable { mutableStateOf(false) }
    var browsing by rememberSaveable { mutableStateOf(false) }
    // T8.4: the GitHub dialog reads the server signed in to (an HTTP read, as the web's fetch: no socket
    // needed), and only it; another server or a sign-out starts it afresh.
    val configured by client.configured.collectAsStateWithLifecycle()
    val server by client.serverUrl.collectAsStateWithLifecycle()
    val projections by client.projections.collectAsStateWithLifecycle()
    val githubOrigin = if (configured) com.tether.app.client.serverOrigin(server) else null
    val github = remember(githubOrigin) { GitHubWorkController(client.githubWork, githubOrigin, scope) }
    androidx.compose.runtime.DisposableEffect(github) { onDispose { github.dispose() } }

    val current = SidebarController.resolveCurrentWorkspace(picked, preferences, root)
    val now = System.currentTimeMillis()
    val browserInputs = draftBrowserInputs(draft, if (live) catalog else null, providers, collator, now)
    // The launcher's browser is scoped to the picked account (web #293): that entry's models, no list of every account.
    val scopedInputs = draftBrowserInputs(draft, if (live) catalog else null, providers, collator, now, scopeKey = draft.key())
    // W129: read the "/" rows when the menu opens, and again for another provider, account, folder or socket.
    val slashActive = draft.handover == null && slashQueryOf(draft.text) != null
    LaunchedEffect(slashActive, draft.key(), draft.cwd(), origin, linkEpoch) { if (slashActive) composer.loadCommands() }
    val commandRows = composer.commandRows(draft)
    val commands = remember(commandRows, collator) { commandRows?.let { newChatCommandRows(it, collator) }.orEmpty() }
    val openModels = { browser.openOn(scopedInputs.entries, draft.key()) }
    val inputs = DraftSheetInputs(
        commands = commands,
        draft = draft,
        browser = browserInputs,
        quickPicks = workspaceQuickPicks(preferences.pinnedProjects, preferences.defaultWorkspace, current, root),
        workspaceRoot = root.orEmpty(),
        readiness = composer.readiness(),
        notice = notice,
        browserOpen = browser.open,
        options = DraftSessionOptionsModel.of(draft),
        v151 = com.tether.app.client.Handover.v151(serverProtocol),
        usage = usage(),
        usageFailed = usageFailed(),
        providerLabels = providers.associate { it.id to com.tether.app.client.LabelText.label(it.label) }.filterValues { it.isNotEmpty() },
        handoverInterruptOffered = com.tether.app.client.Handover.interruptSupported(serverProtocol) &&
            draft.handover?.let { projections[it.sourceId]?.activeTurnId } != null,
    )
    val actions = DraftSheetActions(
        onName = composer::setName,
        onSubmitHandover = { vm.submitHandover() },
        onSubmitHandoverInterrupt = { vm.submitHandover(interrupt = true) },
        onClose = vm::closeDraft,
        onText = composer::setText,
        onModelChip = { if (browser.open) browser.close() else browser.openOn(scopedInputs.entries, draft.key()) },
        onSelectAccount = { key ->
            // A harness or an account pick: the model stays when the new entry offers it, else the entry's own.
            val model = (draft.form["model"] as? JsStr)?.value.orEmpty()
            val offered = draft.entries.firstOrNull { it.key == key }?.models.orEmpty().any { it.value == model }
            if (key == draft.key()) Unit else if (offered && model.isNotEmpty()) composer.selectProviderAndModel(key, model) else composer.selectProvider(key)
        },
        onSelectEffort = { composer.selectEffort(it) },
        onSelectMode = { mode, drawnFor -> composer.selectMode(mode, drawnFor) },
        onToggleAuto = { drawnFor -> composer.toggleAuto(drawnFor) },
        onSelectToolApproval = { value, drawnFor -> composer.selectToolApproval(value, drawnFor) },
        onSelectIsolation = { composer.selectIsolation(it) },
        onWorktreeField = { field, value -> composer.setWorktreeField(field, value) },
        onGitHub = { tab -> github.openDialog(tab, draft.cwd(), disabled = draft.creating) },
        onPickFolder = composer::setCwd,
        onBrowse = {
            client.browse(draft.cwd().ifEmpty { root.orEmpty() }.ifEmpty { null })
            browsing = true
        },
        onAttach = { attachOpen = true },
        onRemoveAttachment = composer::removeAttachment,
        onSubmit = {
            // use-draft-composer.ts submit, drawn for the server this sheet was drawn for.
            when (composer.submit(origin)) {
                DraftSubmitResult.NotOffered -> client.requestProviderCatalog()
                DraftSubmitResult.ModelPicker -> openModels()
                else -> Unit
            }
        },
        onPickCommand = { command ->
            val reason = command.unavailableReason?.takeIf { it.isNotEmpty() }
            if (reason != null || !command.supported) composer.clearError()
            when {
                reason != null -> flash(newChatReason(command))
                !command.supported -> flash(tr("/{name} would end this session — run it from a terminal instead.", "name" to com.tether.app.client.LabelText.label(command.name)))
                command.name == "model" -> {
                    composer.setText("")
                    openModels()
                }
                else -> composer.setText("/${command.name} ")
            }
        },
        onConfirmSetup = {
            if (composer.confirmSetup() == DraftSubmitResult.NotOffered) client.requestProviderCatalog()
        },
        onCancelSetup = composer::cancelSetup,
    )
    Dialog(onDismissRequest = vm::closeDraft, properties = DraftDialogProperties) {
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
        // ta-y3dw: the sheet opens without focus and without the keyboard; a tap on the box raises it.
        DraftComposerFrame(inputs, actions)
    }
    // model-browser.tsx handleSelect / draft-composer.tsx handleModelSelect: a pick on another row is
    // one atomic provider + model pick; on the same row, a model pick.
    val pickModel: (String, String) -> Unit = { entryKey, modelId ->
        if (entryKey != draft.key()) composer.selectProviderAndModel(entryKey, modelId) else composer.selectModel(modelId)
    }
    if (browser.open) {
        val browserActions = ModelBrowserActions(
            onSelect = { entryKey, modelId ->
                pickModel(entryKey, modelId)
                browser.close()
            },
            // dashboard.tsx onRetryProvider: refreshProviders([key]), on the socket this was drawn on.
            onRetry = { key -> client.refreshProviders(key, linkEpoch) },
            onAddModel = composer::addCustomModel,
            onRemoveModel = composer::removeCustomModel,
            onClose = browser::close,
        )
        Dialog(onDismissRequest = browser::close, properties = DraftDialogProperties) {
            val view = LocalView.current
            SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
            ModelBrowserFrame(scopedInputs, browser, browserActions, currentLayoutClass())
        }
    }
    if (browsing) {
        FolderPickerDialog(
            directories = directories,
            current = draft.cwd().ifEmpty { root },
            onDismiss = { browsing = false },
            onBrowse = { client.browse(it) },
            onChoose = { cwd ->
                browsing = false
                composer.setCwd(cwd)
            },
            title = tr("Choose a working folder"),
            // T8.2 (draft-composer.tsx 90fbb9f :921): the same "Create a new folder".
            onCreateFolder = { cwd, name -> client.createFolder(cwd, name) },
        )
    }
    // github-work-dialog.tsx :130-140 / draft-composer.tsx :350-353: `onTextChange(prompt); onSetCwd(cwd)`.
    GitHubWorkDialog(
        github,
        onWork = { work ->
            composer.setText(work.prompt)
            composer.setCwd(work.cwd)
        },
        onSetUp = onOpenGitHubSettings,
    )
    if (attachOpen) {
        AttachSheet(
            onDismiss = { attachOpen = false },
            onPickImages = pickers.pickImages,
            onTakePhoto = pickers.takePhoto,
            onPasteImage = pickers.pasteImage,
            onPickFiles = pickers.pickFiles,
        )
    }
}

/**
 * ta-2uq: what the Model chip and browser draw for [draft]: its merged rows, ta-895's rows for the
 * same list (the live catalog's, else the base providers'), its pick and custom ids.
 */
fun draftBrowserInputs(
    draft: DraftComposerState,
    liveCatalog: List<com.tether.app.client.ProviderCatalogEntry>?,
    providers: List<ProviderInfo>,
    collator: com.tether.app.protocol.helpers.JsCollator,
    now: Long,
    /** W10d-A: non-null = the launcher's scoped view: only that entry (the browser opens on its models, with no list to go back to). */
    scopeKey: String? = null,
): ModelBrowserInputs {
    val pending = liveCatalog == null
    val merged = if (scopeKey == null) draft.entries else draft.entries.filter { it.key == scopeKey }
    val rows = NewSessionGuard.rows(if (pending) null else merged, providers)
    return ModelBrowserInputs(
        entries = merged,
        rows = rows,
        providers = providers,
        catalogPending = pending,
        selectedKey = draft.key(),
        selectedModel = (draft.form["model"] as? JsStr)?.value.orEmpty(),
        customModels = draft.customModels,
        now = now,
        collator = collator,
    )
}

/** The window's own height in dp, truncated: the window's, whatever the keyboard covers. */
@Composable
private fun windowHeightDp(): Int =
    with(LocalDensity.current) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp().value.toInt() }

/** The sheet's window: edge to edge (the frame pads the bars it must), no platform dim. */
internal val DraftDialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

/**
 * The sheet in place (the inline form the goldens shoot). Under 768dp, and at any width while the keyboard is up
 * (launcher-frame.css:319 and :383 `data-layout="phone"`), and in a window under [DRAFT_SHORT_WINDOW_DP] tall: the
 * full-window form, from the status-bar inset to the keyboard. Header, body and footer are one surface, `--bg-panel`
 * (launcher-frame.css:13). Classic is square with no border
 * (launcher-frame.css:326); Glass keeps its 1dp `--glass-border` and 20dp corner, the scrim in the corners
 * (liquid-glass.css:422-426 outranks the phone rule). Wider: `.draft-dialog`, the centred card on the skin's scrim at
 * `min(51rem, 100vw - 3rem)`, at most `100dvh - 3rem` tall, a tap on the scrim closes it.
 */
@Composable
fun DraftComposerFrame(
    inputs: DraftSheetInputs,
    actions: DraftSheetActions,
    modifier: Modifier = Modifier,
    layout: TetherLayoutClass = currentLayoutClass(),
    /** The window is below the web's 48rem (launcher-frame.css:319): the full-window form. */
    sheet: Boolean = windowWidthDp() <= DRAFT_SHEET_MAX_WIDTH_DP,
    /** The window is low (a phone on its side): the full form, its options and prompt in one scroll. The keyboard does not count. */
    short: Boolean = windowHeightDp() < DRAFT_SHORT_WINDOW_DP,
) {
    val t = LocalTetherTokens.current
    val keyboard = LocalKeyboardInset.current.current()
    // draft-composer.tsx:255-259: with the keyboard up the web lays the dialog out as the phone's, at any width.
    val full = sheet || short || keyboard > 0.dp
    val narrow = layout == TetherLayoutClass.Phone || short || keyboard > 0.dp
    val glass = t.style != VisualStyle.Classic
    val navBottom = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val statusTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // Classic's full form covers the window: the header's colour runs up behind the status bar.
            .background(if (full && !glass) t.graphite else sheetScrim(t))
            // Glass: the scrim shows in the rounded corners, under a status bar that stays the header's colour.
            .drawBehind { if (full && glass) drawRect(t.graphite, size = Size(size.width, statusTop.toPx())) }
            // `.draft-dialog` closes on a press on its backdrop (onMouseDown target === currentTarget); the full form has none.
            .then(if (full) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { actions.onClose() } })
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            // r2 (F1): the keyboard lifts the whole sheet (Compose dialogs do not resize their window): the sheet's foot
            // docks on the keyboard. The card's `100dvh` ends above the nav bar, as the browser's viewport does.
            .padding(bottom = if (full) keyboard else navBottom),
        contentAlignment = if (full) Alignment.TopCenter else Alignment.Center,
    ) {
        // Full form: the sheet runs from the status-bar inset to the keyboard (or the window's foot).
        val radius = if (glass) DRAFT_GLASS_CORNER else if (full) 0.dp else t.css.rDialog
        val shape = RoundedCornerShape(radius)
        // Glass: `--glass-border` (app/studio.css:192 light, :296 dark).
        val edge = when {
            glass -> CssBorder(1.dp, t.css.glassBorder)
            full -> null
            else -> CssBorder(1.dp, t.css.border)
        }
        // launcher-frame.css:10 `max-height: calc(100dvh - 3rem)`.
        val maxSheet = (maxHeight - DRAFT_CARD_GUTTER).coerceAtLeast(0.dp)
        val case = if (full) {
            Modifier.fillMaxSize()
        } else {
            Modifier.width(minOf(DRAFT_CARD_MAX_WIDTH, maxWidth - DRAFT_CARD_GUTTER).coerceAtLeast(0.dp)).heightIn(max = maxSheet)
        }
        // The card's header is the tall one, its subtitle unclamped (spec section 2); the full form's is one line.
        val subtitle = !full
        // The window's height (the space above the keyboard plus the keyboard and the status bar) drives the prompt's cap.
        val windowHeight = maxHeight + keyboard + statusTop
        val expanded = !narrow
        // ta-b23n: the `.draft-dialog` box-shadow at every width, the docked sheet too. Classic: `--shadow-modal`
        // (launcher-frame.css:14). Glass: `--glass-fresnel-shadow`, which outranks it (liquid-glass.css:422-429).
        val shadows = if (t.style == VisualStyle.Classic) t.css.shadowModal else t.css.glassFresnelShadow
        // ta-y3dw: the Close target's rectangle (window coordinates) and the sheet's own origin: a tap on the part of
        // the 48dp target that lies outside the header bar's bounds is answered here (see DraftCloseButton).
        var closeTarget by remember { mutableStateOf<Rect?>(null) }
        var sheetOrigin by remember { mutableStateOf(Offset.Zero) }
        // ta-y3dw: the sheet owns its initial focus, a non-text target (the sheet card itself, never an account card), so no text field
        // is ever auto-focused on open (touch or key mode, first open or reopen) and the keyboard stays down. A tap on the prompt box
        // still focuses it and raises the IME; Tab / D-pad move on from the card into the keys and the box as before.
        val initialFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { runCatching { initialFocus.requestFocus() } }
        Column(
            case
                .focusRequester(initialFocus)
                .focusable()
                .onGloballyPositioned { sheetOrigin = it.positionInRoot() }
                .testTag(DraftComposerTags.Sheet)
                .semantics { set(DraftSheetShadowKey, shadows); set(DraftSheetEdgeKey, DraftSheetEdge(radius, edge)) }
                .semantics { paneTitle = inputs.draft.handover?.let { com.tether.app.client.Handover.modeTitle("\u2068" + com.tether.app.client.LabelText.label(it.sourceName) + "\u2069") } ?: DRAFT_TITLE }
                // launcher-frame.css:13 `background: var(--bg-panel)`: the body is the header's and the footer's surface.
                .cssSurface(shape, t.css.bgPanel, edge?.copy(color = Color.Transparent), shadows)
                .clip(shape)
                // Painted over the children: the header and footer bars are opaque and would hide the sheet's edge.
                .then(if (edge == null) Modifier else Modifier.border(edge.width, edge.color, shape))
                // The card swallows taps (only the scrim, Close and Back close it); a gesture sink,
                // not a clickable, so its text is never merged into one node.
                .pointerInput(Unit) {
                    detectTapGestures { tap -> if (closeTarget?.contains(tap + sheetOrigin) == true) actions.onClose() }
                },
        ) {
            // A low window with the keyboard up has under 200dp in all: the title bar gives its room to the fields (Back lowers the
            // keyboard and brings it back). The Close target goes with it.
            if (short && keyboard > 0.dp) {
                SideEffect { closeTarget = null }
            } else {
                DraftHeader(narrow, subtitle, edge?.width ?: 0.dp, actions.onClose, { closeTarget = it }, inputs.draft.handover)
            }
            val side = if (narrow) t.css.spaceMd else t.css.spaceXl
            val handover = inputs.draft.handover
            // The options scroll in their own slot; the prompt box and the foot stay put (r2, F1), so Launch is
            // always on screen, above the keyboard, whatever the rows above it hold.
            val fieldMin = with(LocalDensity.current) { PROMPT_LINE_HEIGHT.toDp() * PROMPT_MIN_LINES }
            // W129: the running chat's "/" menu, over the rows kept for this choice. It sits in the pinned status slot, right above the box.
            val typed = inputs.draft.text
            var dismissedFor by remember { mutableStateOf<String?>(null) }
            val matches = if (handover != null || dismissedFor == typed) emptyList() else slashMatches(inputs.commands, slashQueryOf(typed))
            androidx.activity.compose.BackHandler(enabled = matches.isNotEmpty()) { dismissedFor = typed }
            val menuMax = ((windowHeight - keyboard) * MENU_HEIGHT_SHARE).coerceIn(MENU_MIN_HEIGHT, MENU_MAX_HEIGHT)
            val promptSlots = if (handover != null) null else rememberLauncherPrompt(
                draft = inputs.draft,
                hint = if (expanded) draftHintFor(androidx.compose.ui.platform.LocalConfiguration.current) else null,
                fieldMax = promptBoxCap(windowHeight, keyboard, expanded, fieldMin) - PROMPT_CHROME,
                onText = actions.onText,
                onSubmit = {
                    // Enter takes the menu's first row, as in a running chat; the Launch key always sends.
                    if (matches.isNotEmpty()) actions.onPickCommand(matches.first())
                    else if (!sendDisabled(inputs.draft, inputs.readiness)) actions.onSubmit()
                },
                onAttach = actions.onAttach,
            )
            LauncherBody(
                side = side,
                top = if (narrow) t.css.spaceMd else t.css.spaceXl,
                bottom = if (narrow) t.css.spaceMd else t.css.spaceLg,
                // The block gap to the prompt box: 12 below 768dp, 16 on the Expanded card (4dp of it is the ring room in the scroll).
                optionsGap = (if (expanded) t.css.spaceLg else t.css.spaceMd) - RING_ROOM,
                modifier = Modifier.weight(1f, fill = full).fillMaxWidth(),
                prompt = promptSlots,
                // launcher-frame.css `.launcher-body { overflow-y: auto }`: the web scrolls the options and the prompt together.
                oneScroll = short && promptSlots != null,
                status = {
                    DraftComposerStatus(inputs)
                    if (matches.isNotEmpty()) {
                        Box(Modifier.padding(bottom = t.css.spaceXs)) {
                            SlashCommandMenu(matches, actions.onPickCommand, maxHeight = menuMax, reasonOf = ::newChatReason)
                        }
                    }
                },
            ) {
                DraftComposerOptions(inputs, actions, narrow, expanded)
            }
            // `.draft-dialog .chat-composer` (Studio) bottom: phone max(space-md, safe-area-bottom),
            // space-sm over the keyboard (the sheet already sits on it); the card's foot is even (launcher-frame.css:217).
            val bottom = when {
                !narrow -> t.css.spaceMd
                keyboard > 0.dp -> t.css.spaceSm
                full -> maxOf(t.css.spaceMd, navBottom)
                else -> t.css.spaceMd
            }
            Column(Modifier.fillMaxWidth().background(t.graphite).padding(bottom = bottom).testTag(DraftComposerTags.Composer)) {
                // AND-124 (design B1): with the keyboard up the phone sheet's fixed foot keeps only the keys, so the
                // fields above it stay reachable.
                DraftComposerFoot(inputs, actions, side, expanded, explainer = keyboard <= 0.dp)
            }
        }
    }
}

/**
 * `.draft-dialog-head`: a `graphite` bar with a 1dp `line` hairline under it: Close first (a 48dp target at the start), then the
 * title. The phone sheet's bar is 56dp; the centred card's is 64dp with the 13sp `muted` subtitle under the title (spec section 2).
 */
@Composable
private fun DraftHeader(narrow: Boolean, card: Boolean, border: Dp, onClose: () -> Unit, onCloseTarget: (Rect) -> Unit, handover: HandoverDraftState? = null) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // W34 (hu:32): `Hand over “{source name}”`, the name bidi-isolated; it wraps anywhere and clamps to 2 lines on the sheet.
    val title = if (handover != null) com.tether.app.client.Handover.modeTitle("\u2068" + com.tether.app.client.LabelText.label(handover.sourceName) + "\u2069") else DRAFT_TITLE
    // dashboard.tsx:2938: the subtitle stays on the phone, one line, ellipsized (launcher-frame.css:394).
    val subtitle = if (handover != null) com.tether.app.client.Handover.MODE_SUBTITLE else DRAFT_SUBTITLE
    // zIndex keeps the Close target above the options.
    Column(Modifier.zIndex(1f).background(t.graphite).testTag(DraftComposerTags.Header)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (card) DRAFT_BAR_CARD else DRAFT_BAR)
                // The full form's key starts at the web's `--space-md` inside the border (launcher-frame.css:330), in line with the body.
                .padding(start = if (narrow) t.css.spaceMd + border - (DRAFT_CLOSE_TARGET - DRAFT_CLOSE_KEY) / 2 else 12.dp, end = if (narrow) 16.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.size(DRAFT_CLOSE_TARGET)) {
                DraftCloseButton(onClose, if (handover != null) com.tether.app.client.Handover.MODE_CLOSE_LABEL else tr("Close new session"), onCloseTarget)
            }
            Column(Modifier.weight(1f).padding(vertical = if (subtitle != null) 8.dp else 0.dp)) {
                Text(
                    title,
                    maxLines = if (subtitle != null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    color = t.white,
                    style = androidx.compose.ui.text.TextStyle(
                        fontFamily = type.ui,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight(700),
                        letterSpacing = (-0.02).em,
                    ),
                    modifier = Modifier.semantics { heading() },
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        color = t.muted,
                        style = type.body.copy(fontSize = 13.sp, lineHeight = 1.4.em),
                        maxLines = if (card) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(DraftComposerTags.Subtitle),
                    )
                }
            }
        }
        LauncherHairline(t.line)
    }
}

/**
 * ta-y3dw: Close as a 20dp key with a 16dp X whose touch target is [DRAFT_CLOSE_TARGET] square: it overflows its
 * 20dp slot (the bar stays 28dp). Compose hit-tests a child only inside its parent's bounds, so the target is also
 * reported through [onTarget] and the sheet's own tap handler answers the part that lies below the bar.
 */
@Composable
private fun DraftCloseButton(onClose: () -> Unit, description: String, onTarget: (Rect) -> Unit) {
    val t = LocalTetherTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val lit = pressed || hovered || focused
    val shape = RoundedCornerShape(t.radiusSm)
    Box(
        Modifier
            .requiredSize(DRAFT_CLOSE_TARGET)
            .onGloballyPositioned { onTarget(it.boundsInRoot()) }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClose)
            .semantics { contentDescription = description }
            .testTag(DraftComposerTags.Close),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(DRAFT_CLOSE_KEY)
                .focusRing(focused, shape, t.violet)
                .clip(shape)
                .background(if (pressed || hovered) t.graphiteRaised else Color.Transparent)
                // `.draft-dialog-close` (app/launcher-frame.css:26,396): a 1px --border key, 2.75rem on the phone.
                .border(1.dp, t.line, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(TetherIcons.X, contentDescription = null, tint = if (lit) t.white else t.muted, modifier = Modifier.size(DRAFT_CLOSE_GLYPH))
        }
    }
}

/**
 * The launcher's blocks, in spec order: 1 Harness strip, 2 account cards (when the harness shows them), Model panel with
 * its Effort, the settings grid (Workspace, Isolation, Mode or Approvals, Name; the worktree details under it), then the
 * setup panel and staged attachments (the one-line statuses are pinned under the scroll). One path for every width: only the card counts (3 at Expanded) and the gaps change.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftComposerOptions(inputs: DraftSheetInputs, actions: DraftSheetActions, narrow: Boolean, expanded: Boolean) {
    val t = LocalTetherTokens.current
    val draft = inputs.draft
    val handover = draft.handover
    val pending = handover?.pending == true
    val options = inputs.options
    val gap = if (expanded) t.css.spaceLg else t.css.spaceMd
    val key = draft.key()
    // The join of the catalog and the usage reading (not while the catalog is pending: the strip shows its placeholder).
    val harnesses = remember(draft.entries, inputs.browser.catalogPending, inputs.usage, inputs.usageFailed, inputs.providerLabels, inputs.browser.now) {
        if (inputs.browser.catalogPending) emptyList()
        else com.tether.app.client.LauncherAccounts.build(draft.entries, inputs.usage, inputs.browser.now, inputs.usageFailed, inputs.providerLabels)
    }
    val selected = harnesses.firstOrNull { h -> h.accounts.any { it.key == key } }
    val tiles = harnesses.map { h ->
        HarnessTileUi(id = h.id, provider = h.provider, label = h.label, glyph = null, available = h.available, accountCount = h.accountCount)
    }
    val showCards = selected?.showAccountCards == true
    Column(Modifier.pendingDim(pending), verticalArrangement = Arrangement.spacedBy(gap)) {
        // 1 · Harness
        Column {
            // harness-strip.tsx:26,41 `lnc-block-caption`: "N configured".
            LauncherBlockHead(tr("1 · Harness"), caption = if (harnesses.isEmpty()) null else ({
                Text(configuredCaption(harnesses.size), style = launcherLabelStyle(), modifier = Modifier.testTag(DraftComposerTags.HarnessCaption))
            }))
            Box(Modifier.height(2.dp))
            if (inputs.browser.catalogPending || harnesses.isEmpty()) {
                HarnessStripPlaceholder()
            } else {
                HarnessStrip(
                    tiles = tiles,
                    selected = selected?.id,
                    revealSelected = true,
                    onSelect = { id ->
                        harnesses.firstOrNull { it.id == id }?.let { h ->
                            resolveSelectedAccountKey(h, key)?.let(actions.onSelectAccount)
                        }
                    },
                )
            }
        }
        // 2 · {Harness} account
        if (selected != null && showCards) {
            Column {
                LauncherBlockHead(tr("2 · {label} account", "label" to selected.label), caption = { AccountsCaption(selected) })
                Box(Modifier.height(6.dp))
                AccountCards(
                    harness = selected,
                    selectedKey = key,
                    onSelect = actions.onSelectAccount,
                    columns = if (expanded) EXPANDED_ACCOUNT_COLUMNS else PHONE_ACCOUNT_COLUMNS,
                )
            }
        }
        // N · Model (with Effort)
        LauncherModelPanel(
            number = if (showCards) 3 else 2,
            accountLabel = selected?.accounts?.firstOrNull { it.key == key }?.label?.let(::accountLabelText) ?: tr("Default"),
            modelLabel = modelSelectorLabel(inputs.browser.entries, inputs.browser.selectedKey, inputs.browser.selectedModel).ifEmpty { tr("Select model") },
            open = inputs.browserOpen,
            onOpenBrowser = actions.onModelChip,
            effort = options.effort,
            noneHint = options.effortNoneHint,
            onEffort = actions.onSelectEffort,
            triggerTag = ModelBrowserTags.Chip,
            sideBySide = expanded,
            provider = selected?.provider,
        )
        // The grid
        DraftSettingsGrid(inputs, actions, expanded)
        if (handover != null) IsolationNote()
    }
    // A gap only separates the blocks from the setup panel and the attachments that follow them.
    if (draft.setupConfirmation != null || draft.staged.isNotEmpty()) {
        Box(Modifier.height(t.css.spaceMd))
    }

    // ta-m7ef (draft-composer.tsx 1bf4a465): the project's setup, waiting for the operator's approval. The panel is long, so it stays
    // in the scroll and is brought into view the moment it appears (its one-line neighbours are pinned: [DraftComposerStatus]).
    draft.setupConfirmation?.let { confirmation ->
        val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        LaunchedEffect(Unit) {
            androidx.compose.runtime.withFrameNanos { }
            requester.bringIntoView()
        }
        Box(Modifier.bringIntoViewRequester(requester)) { SetupConfirmation(confirmation, actions.onConfirmSetup, actions.onCancelSetup) }
    }
    if (draft.staged.isNotEmpty()) {
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(bottom = t.css.spaceSm)
                .semantics { contentDescription = tr("Attachments to send") }
                .testTag(DraftComposerTags.Attachments),
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs),
            verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
        ) {
            draft.staged.forEach { item -> StagedAttachmentChip(item, onRemove = { actions.onRemoveAttachment(item.id) }) }
        }
    }
}

/**
 * The one-line statuses, pinned between the options' viewport and the prompt box (the web's order, draft-composer.tsx): the setup
 * check, the handover's blocked line, the error else the attachment flash, and the worktree's "not a Git repository" line. Always
 * in view, whatever the options hold, so a disabled or refused Launch says why.
 */
@Composable
private fun DraftComposerStatus(inputs: DraftSheetInputs) {
    val draft = inputs.draft
    val handover = draft.handover
    if (draft.setupChecking) {
        StatusLine(TetherIcons.Loader, tr("Checking what this project's setup would run…"), DraftComposerTags.SetupChecking)
    }
    // W34 (dc:584-592): the source changed while choosing (polite), then the refusal (ASSERTIVE in this mode).
    handover?.blockedLine?.let { StatusLine(TetherIcons.TriangleAlert, it, DraftComposerTags.Blocked, topAligned = true) }
    if (draft.error.isNotEmpty()) {
        StatusLine(TetherIcons.TriangleAlert, serverSentence(draft.error), DraftComposerTags.Error, assertive = handover != null, topAligned = inputs.v151 || handover != null)
    } else if (inputs.notice != null) {
        StatusLine(TetherIcons.Paperclip, serverSentence(inputs.notice), DraftComposerTags.Notice)
    }
    if (worktreeNotRepo(inputs)) {
        WorktreeNoteLine(WorktreeCopy.notARepo((draft.form["cwd"] as? JsStr)?.value.orEmpty()))
    }
}

/** The details panel, brought into view when Isolation turns a worktree mode on (or changes it): the fields appear under the grid, below the fold. */
@Composable
private fun WorktreeDetailsInView(form: JsObj, source: com.tether.app.client.WorktreeSourceInfo?, onField: (com.tether.app.client.WorktreeField, String) -> Unit) {
    val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val on = form["useWorktree"] == JsBool.TRUE
    val mode = WorktreeModes.selected(form)
    LaunchedEffect(on, mode) {
        if (on) {
            androidx.compose.runtime.withFrameNanos { }
            requester.bringIntoView()
        }
    }
    // Nothing is emitted while the session is local: an empty child would still take a spacing slot in the grid.
    if (on) Box(Modifier.bringIntoViewRequester(requester)) { WorktreeDetails(form, source, onField) }
}

/** The worktree mode is on and the server says the folder is not a repository: its note is a pinned status, not part of the details. */
private fun worktreeNotRepo(inputs: DraftSheetInputs): Boolean {
    val draft = inputs.draft
    val source = draft.worktreeSource
    return draft.handover == null && draft.form["useWorktree"] == JsBool.TRUE && source != null && !source.isRepo
}

/** The settings grid wired to the existing selects: each cell is the trigger of the select it opens (the select's menu stays its own). */
@Composable
private fun DraftSettingsGrid(inputs: DraftSheetInputs, actions: DraftSheetActions, expanded: Boolean) {
    val draft = inputs.draft
    val handover = draft.handover
    val pending = handover?.pending == true
    val options = inputs.options
    val isoLabel = WorktreeModes.control(draft.form).let { it.current?.label ?: it.options.firstOrNull()?.label ?: tr("Local") }
    val workspace = compactPath(draft.cwd(), inputs.workspaceRoot).ifEmpty { tr("Folder") }
    val hint = handover?.let { com.tether.app.client.Handover.nameHintView(draft.name, it.hint) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LauncherSettingsGrid(
        options = options,
        workspacePath = SafeText.line(workspace),
        isolationLabel = isoLabel,
        isolationOn = if (handover == null) draft.form["useWorktree"] == JsBool.TRUE else null,
        name = draft.name,
        onName = actions.onName,
        onOpen = {},
        columns = if (expanded) 4 else 2,
        chipInline = true,
        autoChip = options.auto?.let { auto -> { DraftAutoChip(auto.on, { actions.onToggleAuto(options.provider) }) } },
        worktreeDetails = if (handover == null && !worktreeNotRepo(inputs)) ({ WorktreeDetailsInView(draft.form, draft.worktreeSource, actions.onWorktreeField) }) else null,
        showIsolation = handover == null,
        showName = inputs.v151 || handover != null,
        tags = mapOf(
            LauncherCellKind.Workspace to DraftComposerTags.WorkspaceChip,
            LauncherCellKind.Isolation to WorktreeTags.Select,
            LauncherCellKind.Mode to DraftOptionsTags.Mode,
            LauncherCellKind.Approvals to ApprovalsControlTags.Pill,
        ),
        nameSpec = LauncherNameSpec(
            label = com.tether.app.client.Handover.NAME_FIELD_LABEL,
            hint = hint,
            enabled = !pending,
            imeDone = handover != null,
            merged = true,
            rowTag = DraftComposerTags.NameRow,
            fieldTag = DraftComposerTags.NameField,
            hintTag = DraftComposerTags.NameHint,
            onNext = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Next) },
            maxChars = 80,
        ),
        cellHost = { kind, cell ->
            when (kind) {
                LauncherCellKind.Workspace -> WorkspaceSelector(
                    draft.cwd(), inputs.quickPicks, inputs.workspaceRoot, actions.onPickFolder, actions.onBrowse,
                    trigger = { _, _, toggle -> cell(toggle) },
                )
                LauncherCellKind.Isolation -> WorktreeSelect(draft.form, actions.onSelectIsolation, trigger = { _, _, toggle -> cell(toggle) })
                LauncherCellKind.Mode -> options.mode?.let { mode ->
                    ControlSelect(
                        control = mode,
                        name = options.modeAriaLabel,
                        enabled = true,
                        lockCopy = null,
                        // r2 (security F1): the provider these rows were drawn for rides the pick.
                        onSelect = { actions.onSelectMode(it, options.provider) },
                        danger = options.modeDanger,
                        testTag = DraftOptionsTags.Mode,
                        trigger = { _, _, toggle -> cell(toggle) },
                    )
                }
                LauncherCellKind.Approvals -> options.approvals?.let { approvals ->
                    ControlSelect(
                        control = approvals.select,
                        name = tr("Approvals"),
                        enabled = !draft.creating,
                        lockCopy = null,
                        onSelect = { actions.onSelectToolApproval(it, options.provider) },
                        danger = approvals.danger,
                        icon = com.tether.app.ui.chat.approvalsIcon(approvals.value),
                        testTag = ApprovalsControlTags.Pill,
                        trigger = { _, _, toggle -> cell(toggle) },
                    )
                }
                LauncherCellKind.Name -> Unit
            }
        },
    )
}

/**
 * The sheet's foot (on `graphite`, a 1dp `line` hairline over it): Issues and PRs at the start and
 * Launch at the end (the expanded card adds Cancel and the long labels). A handover shows its well here instead.
 */
@Composable
private fun DraftComposerFoot(inputs: DraftSheetInputs, actions: DraftSheetActions, side: Dp, expanded: Boolean, explainer: Boolean = true) {
    val t = LocalTetherTokens.current
    val draft = inputs.draft
    val handover = draft.handover
    val narrow = !expanded
    val top = if (expanded) t.css.spaceMd else t.css.spaceSm
    LauncherHairline(t.line)
    if (handover != null) {
        // W34 (dc:624-644): no message box, no attach, no Enter hint: the current lead writes the first message.
        Column(Modifier.fillMaxWidth().padding(start = side, end = side, top = top)) {
            HandoverWell(
                handover,
                (draft.form["provider"] as? JsStr)?.value.orEmpty().ifEmpty { inputs.options.provider },
                narrow,
                actions.onSubmitHandover,
                onInterrupt = actions.onSubmitHandoverInterrupt.takeIf { inputs.handoverInterruptOffered && !handover.pending },
                explainer = explainer,
            )
        }
        return
    }
    val disabled = sendDisabled(draft, inputs.readiness)
    val submit = { if (!sendDisabled(draft, inputs.readiness)) actions.onSubmit() }
    Row(
        Modifier.fillMaxWidth().padding(start = side, end = side, top = top),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        // `.gh-label-long` on the card, `.gh-label-short` on the full form (launcher-frame.css:377); a large font keeps the short
        // words on the card too, so Launch is never pushed out of the row.
        val long = expanded && LocalDensity.current.fontScale < 1.3f
        GitHubWorkButtons(
            draft.cwd(),
            draft.creating,
            issuesLabel = if (long) GitHubWorkCopy.ISSUES_BUTTON else FOOTER_ISSUES,
            pullRequestsLabel = if (long) GitHubWorkCopy.PULL_REQUESTS_BUTTON else FOOTER_PULL_REQUESTS,
            footer = true,
            onOpen = actions.onGitHub,
        )
        Box(Modifier.weight(1f))
        if (expanded) {
            TetherKey(
                onClick = actions.onClose,
                classes = KeyClasses.ButtonSecondary,
                label = tr("Cancel"),
                minHeight = 44.dp,
                modifier = Modifier.testTag(DraftComposerTags.Cancel),
            )
        }
        val label = when {
            draft.creating -> tr("Creating…")
            draft.setupChecking || draft.checkingCommand -> tr("Checking…")
            expanded -> tr("Launch session")
            else -> tr("Launch")
        }
        val description = if (draft.creating) tr("Creating session…") else if (draft.checkingCommand) tr("Checking the command…") else if (draft.setupChecking) tr("Checking the project's setup…") else tr("Launch session — start session and send")
        if (disabled) {
            // Spec section 7: disabled = `slate` with a `faint` label, solid (no alpha, no border); the reason is the readiness line above.
            Box(
                Modifier
                    .widthIn(min = 88.dp)
                    .heightIn(min = 44.dp)
                    .background(t.slate, RoundedCornerShape(t.radiusMd))
                    .padding(horizontal = t.css.spaceLg)
                    .clearAndSetSemantics {
                        role = Role.Button
                        contentDescription = description
                        disabled()
                        testTagProperty = DraftComposerTags.Send
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Spec section 7: busy "Creating…"/"Checking…" carries a spinner (16dp, faint).
                    if (draft.creating || draft.setupChecking || draft.checkingCommand) {
                        Icon(TetherIcons.Loader, contentDescription = null, tint = t.faint, modifier = Modifier.size(16.dp).testTag(DraftComposerTags.SendBusy))
                    }
                    Text(label, color = t.faint, maxLines = 1, style = LocalTetherTypography.current.body.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight(600)))
                    // draft-composer.tsx:759 `<ArrowRight size={16}>` unless creating or checking.
                    if (!draft.creating && !draft.setupChecking && !draft.checkingCommand) Icon(TetherIcons.ArrowRight, contentDescription = null, tint = t.faint, modifier = Modifier.size(16.dp).testTag(DraftComposerTags.SendArrow))
                }
            }
        } else {
            TetherKey(
                onClick = submit,
                classes = KeyClasses.ChatSend,
                label = label,
                enabled = true,
                minHeight = 44.dp,
                contentDescription = description,
                trailing = { if (!draft.creating && !draft.setupChecking && !draft.checkingCommand) Icon(TetherIcons.ArrowRight, contentDescription = null, tint = t.accentInk, modifier = Modifier.size(16.dp).testTag(DraftComposerTags.SendArrow)) },
                modifier = Modifier.widthIn(min = 88.dp).testTag(DraftComposerTags.Send),
            )
        }
    }
}

/** The footer's short labels (spec §7); the buttons' accessible names stay the GitHub copy. */
private val FOOTER_ISSUES: String get() = tr("Issues")
private val FOOTER_PULL_REQUESTS: String get() = tr("PRs")

/** `.section-label`: mono 0.62rem / 650, tracked, uppercase, `--faint`. */
@Composable
private fun SectionLabel(text: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(
        text.uppercase(),
        color = t.faint,
        style = type.mono.let { androidx.compose.ui.text.TextStyle(fontFamily = it, fontSize = 9.92.sp, fontWeight = androidx.compose.ui.text.font.FontWeight(650), letterSpacing = 0.06.em) },
        modifier = Modifier.padding(bottom = t.css.spaceXs).semantics { heading() }.originalWords(text),
    )
}

/** `.chat-waiting` (role=status): a glyph and the words. */
@Composable
private fun StatusLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, tag: String, assertive: Boolean = false, topAligned: Boolean = false) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = t.css.spaceSm)
            .semantics(mergeDescendants = true) { liveRegion = if (assertive) LiveRegionMode.Assertive else LiveRegionMode.Polite }
            .testTag(tag),
        // sc:1210-1211 (v151 only; the W33 line stays centred): the text wraps and the icon is top-aligned.
        verticalAlignment = if (topAligned) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        Icon(icon, contentDescription = null, tint = t.warning, modifier = (if (topAligned) Modifier.padding(top = 2.dp) else Modifier).size(14.dp))
        // ta-28i: the server's words (a refusal) are prose: any bidi control is a token.
        Text(com.tether.app.ui.text.proseText(text), style = type.body.copy(fontSize = 12.48.sp), color = t.ink)
    }
}

/**
 * issue #49 WorkspaceSelector: the folder chip (its compacted path, else "Folder") opening a
 * popover of the quick picks — the folders already set in Tether — with "Browse for another
 * folder…" as its last row (the interim folder picker, T8.2). A pick sets the draft's folder.
 */
@Composable
internal fun WorkspaceSelector(
    cwd: String,
    quickPicks: List<WorkspaceQuickPick>,
    root: String,
    onSelect: (String) -> Unit,
    onBrowse: () -> Unit,
    /** The launcher's grid cell as the trigger (null = the pill). */
    trigger: (@Composable (label: String, open: Boolean, onToggle: () -> Unit) -> Unit)? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shown = compactPath(cwd, root).ifEmpty { tr("Folder") }
    Box {
        if (trigger != null) trigger(shown, open) { open = !open } else ControlPill(
            label = SafeText.line(shown),
            enabled = true,
            contentDescription = if (cwd.isEmpty()) tr("Session working folder, none chosen") else tr("Session working folder, {line}", "line" to SafeText.line(cwd)),
            onClick = { open = !open },
            icon = TetherIcons.Folder,
            active = open,
            maxWidth = ROW_WS_MAX,
            // ta-y3dw: a squeezed path keeps its leaf folder (the end), as the compacted path reads.
            labelOverflow = TextOverflow.StartEllipsis,
            stateDescription = if (open) tr("Expanded") else tr("Collapsed"),
            testTag = DraftComposerTags.WorkspaceChip,
        )
        if (open) {
            val density = LocalDensity.current
            Popup(
                offset = with(density) { IntOffset(0, 48.dp.roundToPx()) },
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                WorkspacePopover(
                    cwd = cwd,
                    quickPicks = quickPicks,
                    root = root,
                    onPick = { path ->
                        open = false
                        onSelect(path)
                    },
                    onBrowse = {
                        open = false
                        onBrowse()
                    },
                )
            }
        }
    }
}

/** `.workspace-popover`: the "Working folder" head, the quick picks (they scroll) and the Browse row. */
@Composable
internal fun WorkspacePopover(cwd: String, quickPicks: List<WorkspaceQuickPick>, root: String, onPick: (String) -> Unit, onBrowse: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusMd)
    Column(
        Modifier
            .widthIn(min = 240.dp, max = 448.dp)
            .heightIn(max = 416.dp)
            .cssSurface(shape, t.graphite, CssBorder(1.dp, t.lineStrong), t.css.shadowMenu)
            .clip(shape)
            .semantics { paneTitle = tr("Session working folder") }
            .testTag(DraftComposerTags.WorkspacePopover),
    ) {
        Box(Modifier.padding(start = t.css.spaceMd, end = t.css.spaceMd, top = t.css.spaceMd)) { SectionLabel(tr("Working folder")) }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            quickPicks.forEach { pick ->
                val selected = pick.path == cwd
                val label = "${pick.label}, ${SafeText.line(compactPath(pick.path, root))}"
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .background(if (selected) t.violetWash else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(pick.path) }
                        .clearAndSetSemantics {
                            role = Role.RadioButton
                            contentDescription = label
                            this.selected = selected
                            onClick(tr("Use this folder")) { onPick(pick.path); true }
                            testTagProperty = DraftComposerTags.quickPick(pick.path)
                        }
                        .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceSm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(pick.label, color = t.white, style = type.body.copy(fontSize = 12.8.sp, fontWeight = androidx.compose.ui.text.font.FontWeight(600)))
                        Text(codeLabel(compactPath(pick.path, root)), color = t.muted, style = type.body.copy(fontSize = 11.2.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (selected) Icon(TetherIcons.Check, contentDescription = null, tint = t.violet, modifier = Modifier.size(14.dp))
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(t.line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
                .heightIn(min = 44.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = tr("Browse for another folder"), onClick = onBrowse)
                .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceSm)
                .testTag(DraftComposerTags.Browse),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
        ) {
            Icon(TetherIcons.FolderOpen, contentDescription = null, tint = t.faint, modifier = Modifier.size(14.dp))
            Text(tr("Browse for another folder…"), color = t.muted, style = type.body.copy(fontSize = 12.8.sp, fontWeight = androidx.compose.ui.text.font.FontWeight(600)))
        }
    }
}

/**
 * draft-composer.tsx DraftLaunching: the hand-off stage between Send and the live session. The
 * operator's own message is already in place as the first bubble (the chat's own user bubble), with
 * "Opening the <provider> session…" under it, in words (never colour alone). The shell draws it on
 * the normal stage while the draft's create is in flight; the session's `created` swaps it out.
 */
@Composable
fun DraftLaunching(text: String, attachments: List<com.tether.app.protocol.Attachment>, providerLabel: String, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(
        modifier
            .fillMaxSize()
            .background(t.graphite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceLg)
            .testTag(DraftComposerTags.Launching),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceMd),
    ) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty() || attachments.isNotEmpty()) {
            UserBubble(
                com.tether.app.protocol.model.TurnBlock(
                    blockId = "draft-launching",
                    kind = "user",
                    text = trimmed.ifEmpty { null },
                    attachments = attachments.map { com.tether.app.protocol.model.AttachmentMeta(it.name, it.mediaType) }.ifEmpty { null },
                ),
            )
        }
        Row(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
        ) {
            Icon(TetherIcons.Loader, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp))
            Text(tr("Opening the {providerLabel} session…", "providerLabel" to providerLabel), color = t.muted, style = type.body.copy(fontSize = 13.12.sp))
        }
    }
}

/** sc:1207 / sc:1146: while a handover request is pending the option chips sit at alpha 0.6 and take no input. */
private fun Modifier.pendingDim(pending: Boolean): Modifier =
    if (!pending) this else this
        .alpha(0.6f)
        .focusProperties { canFocus = false }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }

/** hu:22 / sc:1162-1172: "Works in this folder — a handover never creates a worktree." beside the folder chip. */
@Composable
private fun IsolationNote() {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier.heightIn(min = 40.dp).testTag(DraftComposerTags.IsolationNote),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.2.dp),
    ) {
        Icon(TetherIcons.Split, contentDescription = null, tint = t.muted, modifier = Modifier.size(13.dp))
        Text(
            com.tether.app.client.Handover.ISOLATION_NOTE,
            color = t.muted,
            style = cssText(type.ui, 0.75f, 400).copy(lineHeight = 1.4.em),
        )
    }
}

/**
 * dc:624-644 + sc:1175-1217: handover mode's well. NO text box: the current lead writes the first message, so the well is
 * an explainer (title, body, Pi's note) over the CTA. Pending: "Handing over..." (disabled). Blocked (the source turned
 * ineligible): the CTA takes the disabled look, does nothing, and stays focusable (the web's aria-disabled).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HandoverWell(handover: HandoverDraftState, provider: String, narrow: Boolean, onSubmit: () -> Unit, onInterrupt: (() -> Unit)? = null, explainer: Boolean = true) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val source = com.tether.app.client.LabelText.label(handover.sourceName)
    val body = com.tether.app.client.Handover.explainerBody("\u2068" + source + "\u2069")
    val blocked = handover.blockedLine != null
    Column(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(t.radiusMd), t.mineralDeep, CssBorder(1.dp, t.lineStrong), emptyList())
            .padding(t.css.spaceMd),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        if (explainer) {
            Column(Modifier.testTag(DraftComposerTags.Explainer), verticalArrangement = Arrangement.spacedBy(t.css.spaceXs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                    Icon(TetherIcons.FileText, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
                    Text(com.tether.app.client.Handover.EXPLAINER_TITLE, color = t.ink, style = cssText(type.ui, 0.9f, 680))
                }
                Text(body, color = t.muted, style = type.body.copy(fontSize = 14.sp, lineHeight = 1.6.em))
            }
            if (provider == "pi") {
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                Row(
                    Modifier.testTag(DraftComposerTags.PiNote),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
                ) {
                    Icon(TetherIcons.Info, contentDescription = null, tint = t.muted, modifier = Modifier.padding(top = 2.dp).size(15.dp))
                    Text(com.tether.app.client.Handover.PI_NOTE, color = t.ink, style = type.body.copy(fontSize = 13.sp, lineHeight = 1.4.em))
                }
            }
        }
        val cta = if (narrow) Modifier.fillMaxWidth() else Modifier
        val label = if (handover.pending) com.tether.app.client.Handover.PENDING_LABEL else com.tether.app.client.Handover.CTA_LABEL
        val handOver: @Composable (Modifier) -> Unit = { slot ->
            val key: @Composable (Modifier) -> Unit = { m ->
                TetherKey(
                    onClick = { if (!handover.pending && !blocked) onSubmit() },
                    classes = KeyClasses.ChatSend,
                    label = label,
                    icon = TetherIcons.ArrowRightLeft,
                    iconSize = 18.dp,
                    enabled = !handover.pending && !blocked,
                    minHeight = 44.dp,
                    contentDescription = "$label. $body",
                    modifier = m.widthIn(min = 44.dp).testTag(DraftComposerTags.HandoverCta),
                )
            }
            if (blocked && !handover.pending) {
                // aria-disabled, not disabled: still in the focus and TalkBack order, and it does nothing.
                Box(slot.focusable().semantics(mergeDescendants = true) { disabled() }) { key(slot) }
            } else {
                key(slot)
            }
        }
        if (onInterrupt == null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { handOver(cta) }
        } else {
            // ta-dznd (draft-composer.tsx footer): the secondary action before Hand over, at the end of one row, which
            // wraps when the two do not fit (a narrow phone, a large font). The phone has no Cancel and keeps this.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
            ) {
                val interrupt: @Composable (Modifier) -> Unit = { m ->
                    TetherKey(
                        onClick = { if (!blocked) onInterrupt() },
                        classes = KeyClasses.ButtonSecondary,
                        label = com.tether.app.client.Handover.INTERRUPT_CTA_LABEL,
                        icon = TetherIcons.Square,
                        iconSize = 14.dp,
                        enabled = !blocked,
                        minHeight = 44.dp,
                        contentDescription = "${com.tether.app.client.Handover.INTERRUPT_CTA_LABEL}. ${com.tether.app.client.Handover.INTERRUPT_CTA_TITLE}",
                        modifier = m.testTag(DraftComposerTags.HandoverInterrupt),
                    )
                }
                if (blocked) {
                    Box(Modifier.focusable().semantics(mergeDescendants = true) { disabled() }) { interrupt(Modifier) }
                } else {
                    interrupt(Modifier)
                }
                handOver(Modifier)
            }
        }
    }
}

/** The harness block's caption: how many harnesses this server has. */
internal fun configuredCaption(n: Int): String = trn(n, "{n} configured", "{n} configured")
