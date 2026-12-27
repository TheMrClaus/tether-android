package com.tether.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.client.EngineDetection
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherInputWell
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.ProviderLogo
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.codeLabel
import com.tether.app.ui.theme.JetBrainsMono
import com.tether.app.ui.theme.LocalTetherTokens

/** Test tags of the wizard's controls. */
object SetupTags {
    const val Begin = "setup-begin"
    const val Retry = "setup-retry"
    const val Back = "setup-back"
    const val Continue = "setup-continue"
    const val Apply = "setup-apply"
    const val Error = "setup-error"
    const val Username = "setup-username"
    const val Password = "setup-password"
    const val Confirm = "setup-confirm"
    const val Reveal = "setup-reveal"
    const val Rescan = "setup-rescan"
    const val Bundled = "setup-bundled"
    const val IsolationOpen = "setup-isolation-open"
    const val IsolationGuided = "setup-isolation-guided"
    const val Browse = "setup-browse"
    const val Plate = "setup-plate"
    const val SignIn = "setup-sign-in"
    const val Waiting = "setup-waiting"
    const val Command = "setup-command"
    const val GitHub = "setup-step-github"
    const val ClaudeAccounts = "setup-step-claude"
    const val GitHubDevice = "setup-github-device"
    const val GitHubToken = "setup-github-token"
    const val GitHubTokenField = "setup-github-token-field"
    const val GitHubTokenSave = "setup-github-token-save"
    const val GitHubCode = "setup-github-code"
    const val GitHubOpen = "setup-github-open"
    const val GitHubCopy = "setup-github-copy"
    const val GitHubCancel = "setup-github-cancel"
    const val GitHubRetry = "setup-github-retry"
    const val ClaudeNickname = "setup-claude-nickname"
    const val ClaudeAdd = "setup-claude-add"
    const val ClaudeCode = "setup-claude-code"
    const val ClaudeSubmit = "setup-claude-submit"
    const val ClaudeOpen = "setup-claude-open"
    const val ClaudeCancel = "setup-claude-cancel"
    const val ClaudeRetry = "setup-claude-retry"
    fun claudeLogin(id: String) = "setup-claude-login:$id"
    fun engine(engine: String) = "setup-engine:$engine"
    fun locator(engine: String) = "setup-locator:$engine"
    fun locate(engine: String) = "setup-locate:$engine"
    fun candidate(path: String) = "setup-candidate:$path"
}

/** page.tsx's words, in one place (the page is the authority; nothing here is the app's own). */
object SetupWords {
    val WELCOME: String get() = tr("Welcome to Tether.")
    val LEDE: String get() = tr("Your coding agents, connected in one workspace. Set up your account, choose your tools, and pick up your work from any device.")
    val BEGIN: String get() = tr("Begin setup")
    val REACHING: String get() = tr("Reaching the console…")
    val FOOTNOTE: String get() = tr("Takes about two minutes. Nothing is written until the final step.")
    val TRY_AGAIN: String get() = tr("Try again")
    val CONNECTIONS_TITLE: String get() = tr("Bring your tools together.")
    val CONNECTIONS_LEAD: String get() = tr("Tether connects to the coding agents on this machine.")
    val CONNECTIONS_FOOT: String get() = tr("Choose which agents to connect in the next steps. Your projects stay on your machine.")
    val RAIL_NOTE: String get() = tr("Single-operator console")
    val BACK: String get() = tr("Back")
    val CONTINUE: String get() = tr("Continue")
    val APPLY: String get() = tr("Apply & start Tether")
    val APPLYING: String get() = tr("Applying…")
    val GITHUB_FOOT: String get() = tr("Optional — skip and set up later from Settings if you prefer.")
    val CLAUDE_FOOT: String get() = tr("Optional — skip and add accounts later from Settings if you prefer.")

    fun browseFor(bin: String): String = tr("Browse to the folder that contains the {bin} executable.", "bin" to bin)

    fun workspaceForced(folder: String): String = tr("The workspace folder is set by the environment (TETHER_WORKSPACE_ROOT): {folder}", "folder" to folder)

    fun reviewLead(runtime: String): String = if (runtime == "container") {
        tr("Nothing has been written yet. Apply to save this configuration and start your console — the server restarts itself.")
    } else {
        tr("Nothing has been written yet. Apply to save this configuration and start your console — you will restart Tether by hand.")
    }

    /** The server's runtime name; only "native" is a word, the others are product names. */
    private fun runtimeWord(runtime: String) = if (runtime == "native") tr("native", ctx = "runtime") else runtime

    fun runtimeLine(runtime: String): String = if (runtime == "container") {
        tr("{runtime} · restarts automatically", "runtime" to runtimeWord(runtime))
    } else {
        tr("{runtime} · manual restart", "runtime" to runtimeWord(runtime))
    }

    fun gitHubLogin(account: String, details: String): String =
        tr("Using existing GitHub login: {account}{details} — no setup needed.", "account" to account, "details" to details)

    /** The optional " · …" items after the signed-in account. */
    fun gitHubDetails(scopes: List<String>, managedToken: Boolean, ghVersion: String?): String = buildString {
        if (scopes.isNotEmpty()) append(tr(" · scopes: {scopes}", "scopes" to scopes.joinToString(", ")))
        if (managedToken) append(tr(" · managed token"))
        ghVersion?.takeIf { it.isNotEmpty() }?.let { append(" · gh $it") }
    }

    fun ghMissing(tool: String): String = tr(
        "The {tool} CLI is not installed. Install {tool}, or paste a token below — Tether can call GitHub through a managed token alone.",
        "tool" to tool,
    )

    fun loggedIn(email: String?): String =
        if (email.isNullOrEmpty()) tr("Logged in") else tr("Logged in as {email}", "email" to email)

    fun githubLead(tool: String): String = tr(
        "Tether reads issues and pull requests through the {tool} CLI. Reusing an existing host login needs no setup; " +
            "otherwise connect here, paste a token, or skip — you can finish this later from Settings.",
        "tool" to tool,
    )
}

// ---------------------------------------------------------------------------------------------
// Welcome (page.tsx :298-330, ProviderConnections :437-467)
// ---------------------------------------------------------------------------------------------

@Composable
internal fun WelcomeCopy(model: SetupWizardModel, phone: Boolean, modifier: Modifier = Modifier) {
    // globals.css 2347-2348: below the stacking point the hero is centred (`justify-items: center; text-align: center`).
    val align = if (phone) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start
    val t = LocalTetherTokens.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (phone) 20.dp else 24.dp), horizontalAlignment = if (phone) Alignment.CenterHorizontally else Alignment.Start) {
        Text(
            SetupWords.WELCOME,
            modifier = Modifier.semantics { heading() }.widthIn(max = (if (phone) 290f else 380f).dp),
            style = androidx.compose.ui.text.TextStyle(
                color = t.white,
                fontFamily = com.tether.app.ui.theme.Manrope,
                fontWeight = androidx.compose.ui.text.font.FontWeight(650),
                fontSize = (if (phone) 42f else 64f).sp,
                lineHeight = (if (phone) 42f else 64f).times(1.08f).sp,
                letterSpacing = (-0.035).em,
                textAlign = align,
            ),
        )
        SetupText(SetupWords.LEDE, if (phone) 15f else 16f, Modifier.widthIn(max = (380f).dp), lineHeight = if (phone) 1.7f else 1.8f, textAlign = align)
        if (model.stateError.isNotEmpty()) {
            Column(Modifier.testTag(SetupTags.Error).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = if (phone) Alignment.CenterHorizontally else Alignment.Start) {
                SetupText(model.stateError, 12f, color = t.danger, weight = 600, lineHeight = 1.5f, textAlign = align)
                SetupText(
                    SetupWords.TRY_AGAIN,
                    12f,
                    Modifier
                        .testTag(SetupTags.Retry)
                        .heightIn(min = 44.dp)
                        .clickable(role = Role.Button, onClick = model::retryLoad)
                        .padding(top = 12.dp),
                    color = t.ink,
                    weight = 650,
                )
            }
        }
        val ready = model.state != null
        TetherKey(
            onClick = model::begin,
            classes = KeyClasses.ButtonPrimary,
            label = if (ready) SetupWords.BEGIN else SetupWords.REACHING,
            icon = if (ready) null else TetherIcons.Loader,
            iconSize = 16.dp,
            enabled = ready,
            minHeight = 50.dp,
            contentPadding = 24.dp,
            trailing = if (ready) {
                { Icon(TetherIcons.ArrowRight, contentDescription = null, tint = primaryKeyInk(enabled = true), modifier = Modifier.size(16.dp)) }
            } else {
                null
            },
            modifier = Modifier.testTag(SetupTags.Begin),
        )
        SetupText(SetupWords.FOOTNOTE, 12f, Modifier.widthIn(max = (380f).dp), color = t.faint, lineHeight = 1.7f, textAlign = align)
    }
}

/** `.setup-connections`: the detected tools, plainly (the same /api/setup/detect result Harnesses reads). */
@Composable
internal fun ProviderConnections(model: SetupWizardModel, phone: Boolean, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Column(
        modifier.setupCard(16).padding(if (phone) 24.dp else 32.dp),
    ) {
        Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SetupText(
                SetupWords.CONNECTIONS_TITLE,
                20f,
                Modifier.semantics { heading() },
                color = t.white,
                weight = 700,
                lineHeight = 1.3f,
            )
            SetupText(SetupWords.CONNECTIONS_LEAD, 13f)
        }
        for ((engine, meta) in SetupEngines.meta) {
            val found = model.detected[engine]?.found == true
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .drawTopLine(t.line),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    ProviderLogo(engine, color = t.ink, markSize = 22.dp)
                }
                SetupText(meta.label, 14f, Modifier.weight(1f), color = t.ink, weight = 600, lineHeight = 1.4f)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (found) Icon(TetherIcons.Check, contentDescription = null, tint = t.running, modifier = Modifier.size(14.dp))
                    SetupText(
                        if (found) tr("Detected") else if (model.detecting) tr("Checking…") else tr("Set up later"),
                        12f,
                        color = if (found) t.running else t.muted,
                    )
                }
            }
        }
        SetupText(
            SetupWords.CONNECTIONS_FOOT,
            12f,
            Modifier.fillMaxWidth().padding(top = 16.dp).drawTopLine(t.line).padding(top = 20.dp),
            lineHeight = 1.7f,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Operator (page.tsx :469-510)
// ---------------------------------------------------------------------------------------------

@Composable
internal fun StepOperator(model: SetupWizardModel, phone: Boolean) {
    val t = LocalTetherTokens.current
    val mismatch = model.confirmPassword.isNotEmpty() && model.password != model.confirmPassword
    StepColumn(phone) {
        StepTitle(tr("Name the operator."), phone)
        SetupCopy(
            tr("Tether is a single-operator console — one account, every device. Choose how you sign in. " +
                "A signed-cookie secret is generated and stored for you."),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(tr("Username"))
            TetherInputWell(
                value = model.username,
                onValueChange = { model.username = it },
                placeholder = tr("operator"),
                singleLine = true,
                style = setupInputStyle(),
                contentType = ContentType.Username,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Username") }.testTag(SetupTags.Username),
            )
        }
        if (model.forced("password")) {
            SetupNote(TetherIcons.Lock, tr("The password is set by the environment (TETHER_PASSWORD) and cannot be changed here."))
        } else {
            val visual = if (model.showPassword) VisualTransformation.None else PasswordVisualTransformation()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Password"))
                Box(Modifier.fillMaxWidth()) {
                    TetherInputWell(
                        value = model.password,
                        onValueChange = { model.password = it },
                        singleLine = true,
                        style = setupInputStyle(),
                        visualTransformation = visual,
                        contentType = ContentType.NewPassword,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Password") }.testTag(SetupTags.Password),
                    )
                    // `.setup-reveal button`: 44dp, at the field's end; pressed when the password is shown.
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .size(44.dp)
                            .testTag(SetupTags.Reveal)
                            .toggleable(
                                value = model.showPassword,
                                role = Role.Switch,
                                onValueChange = { model.showPassword = it },
                            )
                            .semantics { contentDescription = if (model.showPassword) tr("Hide password") else tr("Show password") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (model.showPassword) TetherIcons.EyeOff else TetherIcons.Eye,
                            contentDescription = null,
                            tint = t.muted,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Confirm password"))
                TetherInputWell(
                    value = model.confirmPassword,
                    onValueChange = { model.confirmPassword = it },
                    singleLine = true,
                    style = setupInputStyle(),
                    visualTransformation = visual,
                    contentType = ContentType.NewPassword,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Confirm password") }.testTag(SetupTags.Confirm),
                )
                FieldNote(if (mismatch) tr("Passwords do not match yet.") else "", warning = mismatch)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Harnesses (page.tsx :512-697)
// ---------------------------------------------------------------------------------------------

@Composable
internal fun StepHarnesses(model: SetupWizardModel, state: com.tether.app.client.SetupState, phone: Boolean) {
    val t = LocalTetherTokens.current
    val modesForced = model.forced("headlessModes")
    val available = state.supportedModes.filter { it != "fake" || state.dev }
    StepColumn(phone) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StepTitle(tr("Choose your harnesses."), phone, Modifier.weight(1f))
            TetherKey(
                onClick = model::runDetect,
                classes = KeyClasses.ButtonSecondary,
                label = tr("Scan again"),
                icon = if (model.detecting) TetherIcons.Loader else TetherIcons.RefreshCw,
                iconSize = 14.dp,
                fontSize = 12.sp,
                enabled = !model.detecting && !modesForced,
                modifier = Modifier.testTag(SetupTags.Rescan),
            )
        }
        SetupCopy(
            tr("Tether drives the agent CLIs already on this machine. Installs found in their usual " +
                "homes are ticked — tick another and Tether will look for it, or point it at the folder yourself."),
        )
        if (modesForced) {
            SetupNote(TetherIcons.Lock, tr("Harnesses are set by the environment: {engines}", "engines" to model.engines.joinToString(", ").ifEmpty { tr("none") }))
        }
        Column(Modifier.fillMaxWidth().setupCard(12), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            available.forEachIndexed { index, engine ->
                HarnessItem(model, engine, first = index == 0)
            }
        }
        OptionToggle(
            checked = model.useBundled,
            onChange = { model.useBundled = it },
            title = tr("Use Tether’s bundled harnesses instead"),
            detail = tr("Skip the host CLIs and run the versions Tether ships and manages."),
            modifier = Modifier.testTag(SetupTags.Bundled),
        )
        if (model.useBundled) {
            Row(
                Modifier.fillMaxWidth().background(t.attentionBg, RoundedCornerShape(10.dp)).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.warning, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                SetupText(
                    tr("Bundled harnesses start factory-fresh. Nothing carries over from this machine — no " +
                        "settings, logins, MCP servers, skills or slash commands — and you will sign in to " +
                        "each agent again from inside Tether."),
                    13f,
                    Modifier.weight(1f),
                    color = t.ink,
                    lineHeight = 1.65f,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetupText(tr("Isolation"), 13f, Modifier.semantics { heading() }, color = t.ink, weight = 600)
                ChoiceCard(
                    selected = model.isolation == Isolation.Open,
                    onSelect = { model.isolation = Isolation.Open },
                    title = tr("Run open"),
                    detail = tr("Bundled agents see this machine like any process you run yourself."),
                    modifier = Modifier.testTag(SetupTags.IsolationOpen),
                )
                ChoiceCard(
                    selected = model.isolation == Isolation.Guided,
                    onSelect = { model.isolation = Isolation.Guided },
                    title = tr("Guided isolation"),
                    detail = tr("After setup, Tether walks you through confining sessions to your workspace folder and enabling each engine’s sandbox — it applies every setting for you."),
                    modifier = Modifier.testTag(SetupTags.IsolationGuided),
                )
            }
        } else {
            SetupNote(
                null,
                tr("Your own CLIs keep their host access, logins and configuration — Tether inherits them as-is, so there is nothing to sandbox here."),
            )
        }
    }
}

/** The state mark of a harness row; the screen compares the state, never [text]. */
internal enum class EngineFlag {
    None, Bundled, Detected, Manual, NotFound, Scanning;

    val text: String
        get() = when (this) {
            None -> ""
            Bundled -> tr("BUNDLED")
            Detected -> tr("DETECTED")
            Manual -> tr("MANUAL")
            NotFound -> tr("NOT FOUND")
            Scanning -> tr("SCANNING")
        }
}

internal fun engineFlag(useBundled: Boolean, selected: Boolean, det: EngineDetection?, located: String): EngineFlag = when {
    useBundled -> if (selected) EngineFlag.Bundled else EngineFlag.None
    // A "bundled" detection found no host install, only Tether's own copy.
    det?.found == true -> if (det.source == "bundled") EngineFlag.Bundled else EngineFlag.Detected
    located.isNotEmpty() -> EngineFlag.Manual
    det != null -> EngineFlag.NotFound
    else -> EngineFlag.Scanning
}

@Composable
private fun HarnessItem(model: SetupWizardModel, engine: String, first: Boolean) {
    val t = LocalTetherTokens.current
    val meta = SetupEngines.meta[engine]
    val label = meta?.label ?: if (engine == "fake") tr("Fake (test engine)") else engine
    val modesForced = model.forced("headlessModes")
    val selected = engine in model.engines
    val det: EngineDetection? = model.detected[engine]
    val located = (model.locators[engine] ?: "").trim()
    val check = model.locatorChecks[engine]
    val needsLocation = selected && !model.useBundled && meta != null && det != null && !det.found
    // A detection whose source is "bundled" found no HOST install but Tether's own npm-installed copy
    // runs with zero configuration (issue #23): flagged honestly as BUNDLED, never DETECTED.
    val bundledFallback = det?.found == true && det.source == "bundled"
    val flag = engineFlag(model.useBundled, selected, det, located)
    val detail: CharSequence = when {
        model.useBundled -> tr("Runs the version Tether ships.")
        bundledFallback -> tr("No host install found — runs Tether’s bundled v{version}.", "version" to (det?.version ?: "?"))
        det?.found == true -> codeLabel("v${det.version ?: "?"} — ${det.binPath}")
        located.isNotEmpty() -> codeLabel(located)
        det != null -> tr("Not detected in the usual install folders.")
        else -> meta?.blurb ?: ""
    }
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (first) Modifier else Modifier.drawTopLine(t.line)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .testTag(SetupTags.engine(engine))
                .toggleable(
                    value = selected,
                    enabled = !modesForced,
                    role = Role.Checkbox,
                    onValueChange = { model.toggleEngine(engine) },
                )
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetupCheckGlyph(selected)
            Box(
                Modifier.size(34.dp).background(t.graphiteRaised, RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                ProviderLogo(engine, fallback = SetupEngines.glyph[engine] ?: "?", color = t.ink, markSize = 20.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SetupText(label, 14f, color = t.white, weight = 650, lineHeight = 1.4f)
                SetupText(detail, 12f, color = t.faint, lineHeight = 1.5f, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (flag != EngineFlag.None) {
                val tone = when {
                    det?.found == true && !model.useBundled -> t.running
                    flag == EngineFlag.NotFound -> t.warning
                    else -> t.muted
                }
                SetupText(
                    flag.text,
                    11f,
                    Modifier.background(t.mineral, RoundedCornerShape(5.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                    color = tone,
                    weight = 650,
                    lineHeight = 1.2f,
                )
            }
        }
        if (needsLocation && meta != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    .drawTopLine(t.line)
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SetupCopy(withCode(meta.bin, SetupWords::browseFor))
                TetherKey(
                    onClick = { model.openPicker(PickerTarget.Locate(engine), model.state?.defaultFolder) },
                    classes = KeyClasses.ButtonSecondary,
                    label = tr("Browse folders"),
                    icon = TetherIcons.FolderOpen,
                    iconSize = 15.dp,
                    fontSize = 12.sp,
                    modifier = Modifier.testTag(SetupTags.locate(engine)),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FieldLabel(tr("…or paste the folder path"))
                    TetherInputWell(
                        value = model.locators[engine] ?: "",
                        onValueChange = { model.setLocator(engine, it) },
                        placeholder = "/absolute/path",
                        singleLine = true,
                        style = setupInputStyle(),
                        fontFamily = JetBrainsMono,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("…or paste the folder path") }.testTag(SetupTags.locator(engine)),
                    )
                    if (check != null) {
                        FieldNote(
                            check.message ?: if (check.ok) tr("Found {bin} here.", "bin" to meta.bin) else tr("No {bin} executable in that folder.", "bin" to meta.bin),
                            warning = !check.ok,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Workspace (page.tsx :699-755)
// ---------------------------------------------------------------------------------------------

@Composable
internal fun StepWorkspace(model: SetupWizardModel, state: com.tether.app.client.SetupState, phone: Boolean) {
    val t = LocalTetherTokens.current
    StepColumn(phone) {
        StepTitle(tr("Point at your projects."), phone)
        if (model.forced("workspaceRoot")) {
            SetupNote(
                TetherIcons.Lock,
                withCode(model.workspaceRoot.ifEmpty { state.defaultFolder }, SetupWords::workspaceForced),
            )
            return@StepColumn
        }
        SetupCopy(tr("Pick the folder your repositories live in. New sessions start here — you can always open anything else later."))
        if (state.workspaceCandidates.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(tr("Mounted project folders"))
                Column(Modifier.fillMaxWidth().setupCard(12).padding(8.dp)) {
                    state.workspaceCandidates.forEach { candidate ->
                        PickRow(
                            TetherIcons.FolderOpen,
                            candidate,
                            pressed = model.workspaceRoot == candidate,
                            onClick = { model.pickWorkspace(candidate) },
                            modifier = Modifier.testTag(SetupTags.candidate(candidate)),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SetupText(tr("Workspace"), 12f, color = t.faint, lineHeight = 1.6f)
            Text(
                codeLabel(model.workspaceRoot.ifEmpty { state.defaultFolder }),
                color = t.ink,
                fontFamily = JetBrainsMono,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .background(t.mineralDeep, RoundedCornerShape(5.dp))
                    .border(1.dp, t.line, RoundedCornerShape(5.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
        TetherKey(
            onClick = { model.openPicker(PickerTarget.Workspace, model.workspaceRoot.ifEmpty { state.defaultFolder }) },
            classes = KeyClasses.ButtonSecondary,
            label = tr("Browse folders"),
            icon = TetherIcons.FolderOpen,
            iconSize = 15.dp,
            modifier = Modifier.testTag(SetupTags.Browse),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Review (page.tsx :1220-1282)
// ---------------------------------------------------------------------------------------------

@Composable
internal fun StepReview(model: SetupWizardModel, state: com.tether.app.client.SetupState, phone: Boolean) {
    val t = LocalTetherTokens.current
    StepColumn(phone) {
        StepTitle(tr("Review and switch on."), phone)
        SetupCopy(
            SetupWords.reviewLead(state.runtime),
        )
        Column(Modifier.fillMaxWidth().testTag(SetupTags.Plate)) {
            PlateRow(tr("Operator"), phone, first = true) {
                SetupText(model.username.trim().ifEmpty { "—" }, 14f, color = t.ink, lineHeight = 1.6f)
            }
            PlateRow(tr("Password"), phone) {
                SetupText(if (model.forced("password")) tr("set by environment") else "••••••••", 14f, color = t.ink, lineHeight = 1.6f)
            }
            PlateRow(tr("Harnesses"), phone) {
                if (model.engines.isEmpty()) {
                    SetupText(tr("none"), 14f, color = t.ink, lineHeight = 1.6f)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        model.engines.forEach { engine ->
                            val det = model.detected[engine]
                            val located = (model.locators[engine] ?: "").trim()
                            val source = when {
                                model.useBundled -> tr("bundled", ctx = "harness")
                                det?.found == true -> if (det.source == "bundled") tr("v{version} · bundled", "version" to (det.version ?: "?")) else tr("v{version} · detected", "version" to (det.version ?: "?"))
                                located.isNotEmpty() -> tr("located manually")
                                else -> "—"
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                SetupText(SetupEngines.meta[engine]?.label ?: engine, 14f, color = t.ink, lineHeight = 1.6f)
                                SetupText(source, 12f, color = t.faint, lineHeight = 1.8f)
                            }
                        }
                    }
                }
            }
            PlateRow(tr("Environment"), phone) {
                SetupText(
                    if (model.useBundled) tr("Bundled — factory-fresh, nothing inherited from this machine")
                    else tr("Your CLIs — host settings, logins and access inherited as-is"),
                    14f,
                    color = t.ink,
                    lineHeight = 1.6f,
                )
            }
            if (model.useBundled) {
                PlateRow(tr("Isolation"), phone) {
                    SetupText(
                        if (model.isolation == Isolation.Guided) tr("Guided — Tether configures it with you after setup") else tr("Run open"),
                        14f,
                        color = t.ink,
                        lineHeight = 1.6f,
                    )
                }
            }
            PlateRow(tr("Workspace"), phone) {
                Text(codeLabel(model.workspaceRoot), color = t.ink, fontFamily = JetBrainsMono, fontSize = 12.sp)
            }
            PlateRow(tr("Runtime"), phone) {
                SetupText(
                    SetupWords.runtimeLine(state.runtime),
                    14f,
                    color = t.ink,
                    lineHeight = 1.6f,
                )
            }
        }
    }
}

/** `.setup-plate > div`: a label column (116dp; stacked on a phone) and its value, parted by a line. */
@Composable
private fun PlateRow(label: String, phone: Boolean, first: Boolean = false, value: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    val modifier = Modifier
        .fillMaxWidth()
        .then(if (first) Modifier else Modifier.drawTopLine(t.line))
        .padding(vertical = if (phone) 16.dp else 18.dp)
    if (phone) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            SetupText(label, 13f, color = t.muted, lineHeight = 1.4f)
            value()
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            SetupText(label, 13f, Modifier.width(116.dp), color = t.muted, lineHeight = 1.6f)
            Box(Modifier.weight(1f)) { value() }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Configured (page.tsx :272-302)
// ---------------------------------------------------------------------------------------------

@Composable
internal fun SetupDone(model: SetupWizardModel, finish: com.tether.app.client.SetupFinish, phone: Boolean, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(24.dp), horizontalAlignment = Alignment.Start) {
        Box(
            Modifier.size(60.dp).background(t.violetWash, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(TetherIcons.Check, contentDescription = null, tint = t.violetStrong, modifier = Modifier.size(26.dp))
        }
        Text(
            tr("Configured."),
            modifier = Modifier.semantics { heading() },
            style = androidx.compose.ui.text.TextStyle(
                color = t.white,
                fontFamily = com.tether.app.ui.theme.Manrope,
                fontWeight = androidx.compose.ui.text.font.FontWeight(560),
                fontSize = (if (phone) 36f else 42f).sp,
                lineHeight = (if (phone) 40f else 46f).sp,
            ),
        )
        if (finish.automatic) {
            SetupText(tr("Tether is restarting into your console."), 16f, lineHeight = 1.8f)
            Row(
                Modifier.testTag(SetupTags.Waiting).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.tether.app.ui.components.SpinningIcon(TetherIcons.Loader, t.ink, 16.dp)
                SetupText(tr("Waiting for the server to come back…"), 13f, color = t.ink)
            }
        } else {
            SetupText(tr("Restart Tether to boot your console, then sign in."), 16f, lineHeight = 1.8f)
            // issue #28: the actual service-manager command, not the native hint, for a systemd deployment.
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(t.mineralDeep, RoundedCornerShape(8.dp))
                    .border(1.dp, t.lineStrong, RoundedCornerShape(8.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag(SetupTags.Command),
            ) {
                Text(
                    if (finish.runtime == "systemd") "systemctl --user restart tether.service" else "npm start",
                    color = t.white,
                    fontFamily = JetBrainsMono,
                    fontSize = 13.sp,
                    softWrap = false,
                )
            }
            TetherKey(
                onClick = model::goToSignIn,
                classes = KeyClasses.ButtonPrimary,
                label = tr("Go to sign-in"),
                modifier = Modifier.testTag(SetupTags.SignIn),
            )
        }
    }
}

/** A step's column: the page's `.setup-step` (620dp wide at most, 22dp apart; 20dp on a phone). */
@Composable
internal fun StepColumn(phone: Boolean, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().widthIn(max = (620f).dp),
        verticalArrangement = Arrangement.spacedBy(if (phone) 20.dp else 22.dp),
        content = content,
    )
}

/** A top rule of [color] (`border-top: 1px solid var(--line)`). */
internal fun Modifier.drawTopLine(color: androidx.compose.ui.graphics.Color): Modifier = this.then(
    Modifier.drawBehind { drawRect(color, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) },
)
