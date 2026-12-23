package com.tether.app.ui.settings

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import com.tether.app.client.ClaudeAccount
import com.tether.app.client.ClaudeAccountRefusal
import com.tether.app.client.ClaudeAccountStatus
import com.tether.app.client.ClaudeAccountsResult
import com.tether.app.client.ClaudeAccountsSource
import com.tether.app.client.ClaudeAccountsSync
import com.tether.app.client.DeviceSecuritySource
import com.tether.app.client.SecurityResult
import com.tether.app.client.ServerSetting
import com.tether.app.client.StorageReport
import com.tether.app.protocol.ClientMessage
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The dialog's seeded states at the web's device classes (phone 412×915 @2.625: full screen;
 * tablet 1280×800 @1: the centred dialog), both Studio skins, plus 1.3× font. Fresh preferences
 * but the skin's mode (the web reference's own state: ended sessions and confirm on, thinking off,
 * no default folder).
 * `settings-general` / `-appearance` / `-devices` / `-engines` are those tabs; `settings-restart` is
 * General under the restart banner. ta-9q2: the Engines shots are scrolled to Claude accounts:
 * `-engines` the seeded list (two accounts checked: one signed in, one refused), `-engines-sync`
 * its sync rows, `-engines-loading` / `-blocked` / `-error` the other states. ta-7rh: `-engines-owner`
 * a pre-#236 server's owner refusal, `-engines-login` a login waiting for its code, `-engines-adding`
 * the nickname row with a refusal, `-engines-rename` Rename open (and a card's failure line).
 */
enum class SettingsShot(
    val id: String,
    val tab: SettingsTab,
    val restart: Boolean = false,
    val accounts: AccountsShot? = null,
    val server: ServerShot? = null,
    val profiles: ProfilesShot? = null,
    val nodes: NodesShot? = null,
    val devices: DevicesShot? = null,
    val github: GitHubShot? = null,
    /** The Browser section's seeded runtime status. */
    val browser: BrowserShot? = null,
    /** v171: the Browser section's profiles block (the list it was seeded with); the server speaks protocol 171. */
    val browserProfiles: List<com.tether.app.protocol.BrowserProfileInfo>? = null,
    /** T12.2: the push registration's status behind the Devices tab's push row. */
    val push: com.tether.app.push.PushRegistrationStatus = com.tether.app.push.PushRegistrationStatus.Registered,
    /** The Tether server update section's seeded state (the controller starts from it and asks for nothing). */
    val serverUpdate: com.tether.app.client.ServerUpdateState? = null,
    /** The one tap of the Confirm shot: the Update key, so the "Update the server?" pair is open. */
    val pressUpdate: Boolean = false,
    /** D3-08: press "See how to fix it" on the no-visitor-address warning. */
    val pressFix: Boolean = false,
    /** A node to bring to the top of the frame (a shot with no seeded scroll target of its own). */
    val scrollToTag: String? = null,
    /** A node to press once before the picture (the armed Remove profile key). */
    val pressTag: String? = null,
    /** D3-15: the Storage report's seeded answer (the source behind the Devices controller the report reads through). */
    val storage: StorageShot? = null,
    /** v144: the Authentication shots (ServerSecretScreenshotTest sets their own sizes and skins; the generic classes skip them). */
    val own: Boolean = false,
) {
    Desk("runtime-desk", SettingsTab.General),
    EngineList("runtime-desk-engines", SettingsTab.Engines, server = ServerShot.Engines),
    AccountCombined("runtime-desk-account", SettingsTab.Engines, accounts = AccountsShot.Loaded, profiles = ProfilesShot.Account),
    General("settings-general", SettingsTab.General),
    Appearance("settings-appearance", SettingsTab.Appearance),
    Devices("settings-devices", SettingsTab.Devices, devices = DevicesShot.Top),
    DevicesSessions("settings-devices-sessions", SettingsTab.Devices, devices = DevicesShot.Sessions),
    DevicesPaired("settings-devices-paired", SettingsTab.Devices, devices = DevicesShot.Paired),
    DevicesSelf("settings-devices-self", SettingsTab.Devices, devices = DevicesShot.Self),
    DevicesTokenPassword("settings-devices-token-password", SettingsTab.Devices, devices = DevicesShot.TokenPassword),
    DevicesCode("settings-devices-code", SettingsTab.Devices, devices = DevicesShot.Code),
    DevicesCodeExpired("settings-devices-code-expired", SettingsTab.Devices, devices = DevicesShot.CodeExpired),
    DevicesOwner("settings-devices-owner", SettingsTab.Devices, devices = DevicesShot.Owner),
    DevicesChecking("settings-devices-checking", SettingsTab.Devices, devices = DevicesShot.Checking),
    DevicesError("settings-devices-error", SettingsTab.Devices, devices = DevicesShot.Error),
    DevicesPasskeyEmpty("settings-devices-passkey-empty", SettingsTab.Devices, devices = DevicesShot.PasskeyEmpty),
    DevicesPasskeyAdding("settings-devices-passkey-adding", SettingsTab.Devices, devices = DevicesShot.PasskeyAdding),
    DevicesPasskeyDuplicate("settings-devices-passkey-duplicate", SettingsTab.Devices, devices = DevicesShot.PasskeyDuplicate),
    DevicesPasskeyAdded("settings-devices-passkey-added", SettingsTab.Devices, devices = DevicesShot.PasskeyAdded),
    /** T12.2: the push row stale (the server names another Firebase project): Re-enable. */
    DevicesPushStale("settings-devices-push-stale", SettingsTab.Devices, devices = DevicesShot.Top, push = com.tether.app.push.PushRegistrationStatus.ProjectChanged),
    DevicesBlocked("settings-devices-blocked", SettingsTab.Devices, devices = DevicesShot.Blocked, own = true),
    DevicesBlockedEmpty("settings-devices-blocked-empty", SettingsTab.Devices, devices = DevicesShot.BlockedEmpty, own = true),
    DevicesBlockedWarning("settings-devices-blocked-warning", SettingsTab.Devices, devices = DevicesShot.BlockedWarning, own = true),
    DevicesBlockedWarningOpen("settings-devices-blocked-warning-open", SettingsTab.Devices, devices = DevicesShot.BlockedWarningOpen, own = true, pressFix = true),
    DevicesOfferOff("settings-devices-offer-off", SettingsTab.Devices, devices = DevicesShot.OfferOff, own = true),
    DevicesBlockedPaused("settings-devices-blocked-paused", SettingsTab.Devices, devices = DevicesShot.BlockedPaused, own = true),
    DevicesActivityPaused("settings-devices-activity-paused", SettingsTab.Devices, devices = DevicesShot.ActivityPaused, own = true),
    DevicesActivity("settings-devices-activity", SettingsTab.Devices, devices = DevicesShot.Activity, own = true),
    DevicesActivityError("settings-devices-activity-error", SettingsTab.Devices, devices = DevicesShot.ActivityError, own = true),
    SignInScreen("settings-signin-screen", SettingsTab.Appearance, own = true, scrollToTag = SettingsPanelTags.loginVariant("default")),
    EnginesOpencodeBinary("settings-engines-opencode-binary", SettingsTab.Engines, server = ServerShot.OpencodeBundled, own = true),
    EnginesOpencodeCustom("settings-engines-opencode-custom", SettingsTab.Engines, server = ServerShot.OpencodeCustom, own = true),
    ProfilesArmed("settings-profiles-armed", SettingsTab.Engines, profiles = ProfilesShot.Loaded, own = true, scrollToTag = ProfileTags.remove("gemini"), pressTag = ProfileTags.remove("gemini")),
    AccountSyncOne("settings-account-sync-one", SettingsTab.Engines, accounts = AccountsShot.SyncOne, own = true),
    Storage("settings-storage", SettingsTab.Advanced, server = ServerShot.Storage, storage = StorageShot.Loaded, own = true),
    StorageMeasuring("settings-storage-measuring", SettingsTab.Advanced, server = ServerShot.Storage, storage = StorageShot.Measuring, own = true),
    StorageError("settings-storage-error", SettingsTab.Advanced, server = ServerShot.Storage, storage = StorageShot.Error, own = true),
    StorageStale("settings-storage-stale", SettingsTab.Advanced, server = ServerShot.Storage, storage = StorageShot.Stale, own = true),
    Engines("settings-engines", SettingsTab.Engines, accounts = AccountsShot.Loaded),
    EnginesSync("settings-engines-sync", SettingsTab.Engines, accounts = AccountsShot.Sync),
    EnginesLoading("settings-engines-loading", SettingsTab.Engines, accounts = AccountsShot.Loading),
    EnginesBlocked("settings-engines-blocked", SettingsTab.Engines, accounts = AccountsShot.Blocked),
    EnginesError("settings-engines-error", SettingsTab.Engines, accounts = AccountsShot.Error),
    EnginesOwner("settings-engines-owner", SettingsTab.Engines, accounts = AccountsShot.Owner),
    EnginesLogin("settings-engines-login", SettingsTab.Engines, accounts = AccountsShot.Login),
    EnginesLoginElsewhere("settings-engines-login-elsewhere", SettingsTab.Engines, accounts = AccountsShot.LoginElsewhere),
    EnginesAdding("settings-engines-adding", SettingsTab.Engines, accounts = AccountsShot.Adding),
    EnginesRename("settings-engines-rename", SettingsTab.Engines, accounts = AccountsShot.Rename),
    Restart("settings-restart", SettingsTab.General, restart = true),
    Advanced("settings-advanced", SettingsTab.Advanced, server = ServerShot.Advanced, github = GitHubShot.Fresh),
    AdvancedAuth("settings-advanced-auth", SettingsTab.Advanced, server = ServerShot.Auth, github = GitHubShot.Fresh, own = true),
    AdvancedAuthEnv("settings-advanced-auth-env", SettingsTab.Advanced, server = ServerShot.AuthEnv, github = GitHubShot.Fresh, own = true),
    AdvancedAuthUnset("settings-advanced-auth-unset", SettingsTab.Advanced, server = ServerShot.AuthUnset, github = GitHubShot.Fresh, own = true),
    AdvancedAuthSaved("settings-advanced-auth-saved", SettingsTab.Advanced, server = ServerShot.AuthSaved, github = GitHubShot.Fresh, own = true),
    AdvancedAuthClientIpCustom("settings-advanced-auth-client-ip-custom", SettingsTab.Advanced, server = ServerShot.ClientIpCustom, github = GitHubShot.Fresh, own = true),
    AdvancedAuthClientIpWarning("settings-advanced-auth-client-ip-warning", SettingsTab.Advanced, server = ServerShot.ClientIpWarning, github = GitHubShot.Fresh, own = true),
    AdvancedAuthClientIpForced("settings-advanced-auth-client-ip-forced", SettingsTab.Advanced, server = ServerShot.ClientIpForced, github = GitHubShot.Fresh, own = true),
    AdvancedLocked("settings-advanced-locked", SettingsTab.Advanced, server = ServerShot.Locked, github = GitHubShot.Fresh),
    AdvancedLifecycle("settings-advanced-lifecycle", SettingsTab.Advanced, server = ServerShot.Lifecycle, github = GitHubShot.Fresh),
    AdvancedDefaults("settings-advanced-defaults", SettingsTab.Advanced, server = ServerShot.Defaults, github = GitHubShot.Fresh),
    AdvancedHandoverChoice("settings-advanced-handover-choice", SettingsTab.Advanced, server = ServerShot.HandoverChoice, github = GitHubShot.Fresh),
    AdvancedSteerMode("settings-advanced-steer-mode", SettingsTab.Advanced, server = ServerShot.SteerMode, github = GitHubShot.Fresh, own = true),
    AdvancedRestartMessage("settings-advanced-restart-message", SettingsTab.Advanced, server = ServerShot.RestartMessage, github = GitHubShot.Fresh),
    AdvancedCli("settings-advanced-cli", SettingsTab.Advanced, server = ServerShot.Cli, github = GitHubShot.Fresh),
    AdvancedGitHub("settings-advanced-github", SettingsTab.Advanced, server = ServerShot.GitHub, github = GitHubShot.Fresh),
    AdvancedGitHubDevice("settings-advanced-github-device", SettingsTab.Advanced, server = ServerShot.GitHub, github = GitHubShot.Device),
    AdvancedGitHubConnected("settings-advanced-github-connected", SettingsTab.Advanced, server = ServerShot.GitHub, github = GitHubShot.Connected),
    AdvancedGitHubErrors("settings-advanced-github-errors", SettingsTab.Advanced, server = ServerShot.GitHubToken, github = GitHubShot.Errors),
    AdvancedBrowserFound("settings-advanced-browser-found", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.Found),
    AdvancedBrowserFoundByTether("settings-advanced-browser-found-by-tether", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.FoundByTether),
    AdvancedBrowserMissing("settings-advanced-browser-missing", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.Missing),
    AdvancedBrowserTools("settings-advanced-browser-tools", SettingsTab.Advanced, server = ServerShot.BrowserTools, browser = BrowserShot.Found),
    AdvancedBrowserProfilesEmpty("settings-advanced-browser-profiles-empty", SettingsTab.Advanced, server = ServerShot.BrowserProfiles, browser = BrowserShot.Found, browserProfiles = emptyList()),
    AdvancedBrowserProfiles("settings-advanced-browser-profiles", SettingsTab.Advanced, server = ServerShot.BrowserProfiles, browser = BrowserShot.Found, browserProfiles = listOf(
        com.tether.app.protocol.BrowserProfileInfo("p1", "Work", heldBy = "Fix login"),
        com.tether.app.protocol.BrowserProfileInfo("p2", "Personal"),
    )),
    AdvancedBrowserInstallable("settings-advanced-browser-installable", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.Installable),
    AdvancedBrowserInstalling("settings-advanced-browser-installing", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.Installing),
    AdvancedBrowserInstallFailed("settings-advanced-browser-install-failed", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.InstallFailed),
    AdvancedBrowserInstallFailedLong("settings-advanced-browser-install-failed-long-output", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.InstallFailedLong),
    AdvancedBrowserInstallNotFound("settings-advanced-browser-install-not-found", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.InstallNotFound),
    AdvancedServerUpdateAvailable("settings-advanced-server-update-available", SettingsTab.Advanced, server = ServerShot.ServerUpdate, serverUpdate = ServerUpdateStates.available),
    AdvancedServerUpdateConfirm("settings-advanced-server-update-confirm", SettingsTab.Advanced, server = ServerShot.ServerUpdate, serverUpdate = ServerUpdateStates.available, pressUpdate = true),
    AdvancedServerUpdateRunning("settings-advanced-server-update-running", SettingsTab.Advanced, server = ServerShot.ServerUpdate, serverUpdate = ServerUpdateStates.running),
    AdvancedServerUpdateRestarting("settings-advanced-server-update-restarting", SettingsTab.Advanced, server = ServerShot.ServerUpdate, serverUpdate = ServerUpdateStates.restarting),
    AdvancedServerUpdateDone("settings-advanced-server-update-done", SettingsTab.Advanced, server = ServerShot.ServerUpdate, serverUpdate = ServerUpdateStates.done),
    AdvancedServerUpdateFailed("settings-advanced-server-update-failed", SettingsTab.Advanced, server = ServerShot.ServerUpdate, serverUpdate = ServerUpdateStates.failed),
    AdvancedServerUpdateRefused("settings-advanced-server-update-refused", SettingsTab.Advanced, server = ServerShot.ServerUpdate, serverUpdate = ServerUpdateStates.refused),
    AdvancedBrowserInstall409("settings-advanced-browser-install-409", SettingsTab.Advanced, server = ServerShot.Browser, browser = BrowserShot.Install409),
    Metadata("settings-metadata", SettingsTab.Metadata, server = ServerShot.Metadata),
    MetadataText("settings-metadata-text", SettingsTab.Metadata, server = ServerShot.MetadataText),
    EnginesCards("settings-engines-cards", SettingsTab.Engines, server = ServerShot.Engines),
    EnginesMissing("settings-engines-missing", SettingsTab.Engines, server = ServerShot.EnginesMissing),
    EnginesLocked("settings-engines-locked", SettingsTab.Engines, server = ServerShot.EnginesLocked),
    Profiles("settings-profiles", SettingsTab.Engines, profiles = ProfilesShot.Loaded),
    ProfilesEnv("settings-profiles-env", SettingsTab.Engines, profiles = ProfilesShot.Env),
    Nodes("settings-nodes", SettingsTab.Nodes, nodes = NodesShot.List),
    NodesEmpty("settings-nodes-empty", SettingsTab.Nodes, nodes = NodesShot.Empty),
    NodesAdding("settings-nodes-adding", SettingsTab.Nodes, nodes = NodesShot.Adding),
    NodesResult("settings-nodes-result", SettingsTab.Nodes, nodes = NodesShot.Result),
    NodesError("settings-nodes-error", SettingsTab.Nodes, nodes = NodesShot.Error),
}

private fun SettingsShot.runtimeRoute(): RuntimeDeskRoute = when {
    this == SettingsShot.Desk -> RuntimeDeskRoute.Root
    this == SettingsShot.EngineList -> RuntimeDeskRoute(RuntimeDeskDestinations.Engines, "claude", RuntimeDeskLevel.Entities)
    this == SettingsShot.AccountCombined -> RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, RuntimeDeskEntities.account("claude", "claude-work"), RuntimeDeskLevel.Detail)
    accounts == AccountsShot.Sync || accounts == AccountsShot.SyncOne -> RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, RuntimeDeskEntities.AccountSync, RuntimeDeskLevel.Detail)
    accounts in setOf(AccountsShot.Loading, AccountsShot.Blocked, AccountsShot.Error, AccountsShot.Adding) ->
        RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, RuntimeDeskEntities.Credentials, RuntimeDeskLevel.Detail)
    accounts != null -> RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, RuntimeDeskEntities.account("claude", "claude-work"), RuntimeDeskLevel.Detail)
    profiles != null -> RuntimeDeskRoute(RuntimeDeskDestinations.Engines, RuntimeDeskEntities.CustomProfiles, RuntimeDeskLevel.Detail)
    this == SettingsShot.AdvancedLifecycle || this == SettingsShot.AdvancedDefaults || this == SettingsShot.AdvancedHandoverChoice || this == SettingsShot.AdvancedSteerMode || this == SettingsShot.AdvancedRestartMessage || tab == SettingsTab.Metadata ->
        RuntimeDeskRoute(RuntimeDeskDestinations.SessionsRouting, level = RuntimeDeskLevel.Detail)
    this == SettingsShot.AdvancedCli ->
        RuntimeDeskRoute(RuntimeDeskDestinations.Engines, RuntimeDeskEntities.ClaudeCli, RuntimeDeskLevel.Detail)
    this == SettingsShot.EnginesOpencodeBinary || this == SettingsShot.EnginesOpencodeCustom || this == SettingsShot.EnginesMissing ->
        RuntimeDeskRoute(RuntimeDeskDestinations.Engines, com.tether.app.client.EngineCard.Opencode.id, RuntimeDeskLevel.Detail)
    this == SettingsShot.EnginesLocked ->
        RuntimeDeskRoute(RuntimeDeskDestinations.Engines, com.tether.app.client.EngineCard.Codex.id, RuntimeDeskLevel.Detail)
    tab == SettingsTab.Engines ->
        RuntimeDeskRoute(RuntimeDeskDestinations.Engines, "claude", RuntimeDeskLevel.Detail)
    else -> RuntimeDeskRoute.fromLegacyTab(tab)
}

/**
 * T10.3: the Nodes seeds, timing-free like the others: the list and the last answer are built HERE
 * and handed in (the answer as the actions' initial notice), so the first frame is the drawn tab;
 * the writer behind them fails the shot on any request. `settings-nodes` the list (every status,
 * the skew warning), `-empty` no nodes, `-adding` the form filled (ta-coik.5: the credential shown
 * as the web's textarea shows it, an obviously FAKE bundle), `-result` a probe's answer, `-error` the
 * refusal a phone sign-in gets before tether #236 is deployed. The form is filled by synchronous
 * semantics actions on the hand-driven clock, then the focus cleared (no cursor in the shot).
 */
enum class NodesShot(
    val scrollTo: String?,
    val list: List<com.tether.app.protocol.NodeSummary> = NodeFixtures.LIST,
    val fill: Boolean = false,
    val notice: NodeNotice? = null,
) {
    List(NodeTags.row("node_ws")),
    Empty(NodeTags.Add, list = emptyList()),
    Adding(null, fill = true),
    Result(NodeTags.Add, notice = NodeNotice(NodeFixtures.ORIGIN, NodeAction.Probe, "node_ws", ok = true, text = "Reachable.", heldByServer = false, serial = 1)),
    Error(NodeTags.Add, notice = NodeNotice(NodeFixtures.ORIGIN, NodeAction.Add, null, ok = false, text = NodeFixtures.REFUSAL, heldByServer = false, serial = 1)),
    ;

    fun binding(actions: NodesActions) = NodesBinding(list, NodeFixtures.ORIGIN, actions, NodeFixtures.CONSOLE, now = { NodeFixtures.NOW })
}

/**
 * T10.4: the Devices seeds, timing-free like the others: the controller is handed a state built HERE
 * (so the first frame is the drawn tab and nothing is read), over a source that fails the shot on
 * any call, the clock fixed. `settings-devices` the top (Notifications, Passkeys), `-sessions` the
 * signed-in sessions (the app's passkey session marked), `-paired` the paired devices with the pair
 * hint, `-self` a device-token sign-in whose only device is this phone, `-token-password` the
 * password switch from a device-token sign-in (ta-coik.5: usable, as on the web),
 * `-code` a fresh code, shown at once as on the web (an obviously FAKE code), `-code-expired` the expired card (the code kept with Copy, as on the web),
 * `-owner` the owner-grade refusal before tether #236 is deployed, `-checking` the opening reads in
 * flight, `-error` a refusal in each area. T10.5 (the panel's passkey prompt available, as on a
 * device): `-passkey-empty` none yet, the add row ready (the web reference's own state),
 * `-passkey-adding` the ceremony in flight ("Adding…", every key held), `-passkey-duplicate`
 * the web's words for an authenticator that already has one, `-passkey-added` the notice and the new
 * row after the re-read.
 */
enum class DevicesShot(val scrollTo: String?) {
    Top(null),
    Sessions(DevicesTags.Sessions),
    Paired(DevicesTags.Paired),
    Self(DevicesTags.Paired),
    TokenPassword(DevicesTags.PasswordToggle),
    Code(DevicesTags.Paired),
    CodeExpired(DevicesTags.Paired),
    Owner(null),
    Checking(null),
    Error(DevicesTags.Paired),
    PasskeyEmpty(DevicesTags.Passkeys),
    PasskeyAdding(DevicesTags.Passkeys),
    PasskeyDuplicate(DevicesTags.Passkeys),
    PasskeyAdded(DevicesTags.Passkeys),
    Blocked(DevicesTags.Blocked),
    BlockedEmpty(DevicesTags.Blocked),
    BlockedWarning(DevicesTags.Blocked),
    BlockedWarningOpen(DevicesTags.Blocked),
    Activity(DevicesTags.Activity),
    OfferOff(DevicesTags.PasswordToggle),
    BlockedPaused(DevicesTags.Blocked),
    ActivityPaused(DevicesTags.Activity),
    ActivityError(DevicesTags.Blocked),
    ;

    fun seed(): DevicesSeed = when (this) {
        Top, Sessions, Paired -> DevicesFixtures.seed()
        Self -> DevicesFixtures.seed(com.tether.app.client.AppSignIn.DeviceToken, devices = listOf(DevicesFixtures.PHONE), sessions = listOf(DevicesFixtures.BROWSER))
        TokenPassword -> DevicesFixtures.seed(com.tether.app.client.AppSignIn.DeviceToken, sessions = listOf(DevicesFixtures.BROWSER))
        Code -> DevicesFixtures.seed(code = DevicesFixtures.code(DevicesFixtures.FAKE_CODE))
        CodeExpired -> DevicesFixtures.seed(code = DevicesFixtures.code(DevicesFixtures.FAKE_CODE, expiresAt = DevicesFixtures.NOW - 1_000))
        Owner -> DevicesSeed(ownerNeeded = true, signIn = com.tether.app.client.AppSignIn.DeviceToken)
        Checking -> DevicesSeed()
        Error -> DevicesFixtures.seed().copy(
            devicesLine = DevicesLine("No such device.", error = true),
            securityLine = DevicesLine("Sign in with a passkey first, then turn password sign-in off — this proves the passkey works before it becomes the only way in.", error = true),
        )
        PasskeyEmpty -> DevicesFixtures.seed().copy(passkeys = DevicesFixtures.NO_PASSKEYS)
        PasskeyAdding -> DevicesFixtures.seed().copy(securityBusy = DevicesAction.AddPasskey)
        PasskeyDuplicate -> DevicesFixtures.seed().copy(passkeys = DevicesFixtures.NO_PASSKEYS, securityLine = DevicesLine(DevicesCopy.PASSKEY_DUPLICATE, error = true))
        Blocked -> DevicesFixtures.seed().copy(
            lockouts = listOf(DevicesFixtures.BLOCKED),
            clientIp = com.tether.app.client.ClientIpStatus("cloudflare", "Sign-in limits: per visitor (proxy)", true, "proxy", null),
            clearNotice = "Cleared 198.51.100.7. It can try to sign in again.",
        )
        BlockedEmpty -> DevicesFixtures.seed()
        BlockedWarning, BlockedWarningOpen -> DevicesFixtures.seed().copy(
            clientIp = com.tether.app.client.ClientIpStatus("nginx", "Sign-in limits: shared by all visitors", false, null, com.tether.app.client.ClientIpStatus.WARNING_NO_VISITOR_ADDRESS),
        )
        Activity -> DevicesFixtures.seed().copy(activity = DevicesFixtures.ACTIVITY)
        OfferOff -> DevicesFixtures.seed().copy(offerAllowed = false)
        BlockedPaused -> DevicesFixtures.seed().copy(passwordPausedUntil = DevicesFixtures.NOW + 5 * 3_600_000L, lockouts = listOf(DevicesFixtures.BLOCKED))
        ActivityPaused -> DevicesFixtures.seed().copy(activity = DevicesFixtures.ACTIVITY_PAUSED)
        ActivityError -> DevicesFixtures.seed().copy(
            lockouts = emptyList(),
            lockoutsError = DevicesCopy.LOCKOUTS_FAILED,
            activityError = DevicesCopy.ACTIVITY_FAILED,
            clearError = DevicesCopy.clearFailed("203.0.113.42", "That address is not blocked."),
        )
        PasskeyAdded -> DevicesFixtures.seed().copy(
            passkeys = DevicesFixtures.PASSKEYS.copy(passkeys = listOf(PasskeyShapes.NEW_KEY) + DevicesFixtures.PASSKEYS.passkeys),
            securityLine = DevicesLine(DevicesCopy.PASSKEY_ADDED, error = false),
        )
    }
}

/**
 * ta-q6p: the Custom providers seeds, timing-free like the others: the list is built HERE and handed
 * in, so the first frame is the drawn editor and nothing is fetched or written (the writer behind it
 * fails the shot if asked). `settings-profiles` the section's top (the caption and the Gemini CLI
 * acp card), `-env` the env editor, its value shown as the web's plain field shows it (an obviously
 * FAKE key; ta-coik.5).
 */
enum class ProfilesShot(val scrollTo: String?) {
    Loaded(ProfileTags.Section),
    Env(ProfileTags.row("gemini", ProfileTags.ENV)),
    Account(null),
    ;

    fun binding() = ProvidersBinding(
        if (this == Account) {
            ProfileFixtures.list(
                ProfileFixtures.profiles(
                    """{"id":"claude-work","extends":"claude","label":"Claude Code (work)","env":{"CLAUDE_CONFIG_DIR":"/fake/work","FAKE_TEAM":"blue"},"homeDir":"/fake/work","dropEnv":["ANTHROPIC"],"disallowedTools":["WebSearch"],"enabled":true,"order":2,"models":[{"id":"opus","isDefault":true}]}""",
                    ProfileFixtures.gemini(),
                ),
            )
        } else {
            ProfileFixtures.list()
        },
        ProfileFixtures.ORIGIN,
        NeverWritesProviders,
    )
}

/** The providers writer behind a seeded shot: a write is a timing dependency (and a bug), so it fails the shot. */
private object NeverWritesProviders : ProvidersWriter {
    override fun setProviders(write: com.tether.app.client.ProvidersWrite, origin: String): com.tether.app.client.ProvidersRefusal? = error("a seeded shot must not write")
}

/**
 * ta-t7l: the Advanced and Metadata seeds, timing-free like the accounts ones: the frames are built
 * HERE and handed in, so the first frame is the drawn tab and nothing is fetched or written (the
 * writer behind them fails the shot if asked). [scrollTo]: the section brought to the top;
 * [reveal]: the one tap of a shot (the Reveal key, a synchronous state change on the hand-driven
 * clock), on an obviously fake password.
 * `-advanced` the top (Network, the masked secrets, Storage), `-revealed` the password shown,
 * `-locked` env-forced rows (and the CLI forced), `-lifecycle` / `-defaults` / `-cli` the later
 * sections, `-metadata` the provider select (manual), `-metadata-text` the free-text fallback.
 * ta-dh1: `settings-engines-cards` the Engines tab's top (Scan again, Claude Code and Codex on),
 * `-missing` OpenCode (not found, no home: its switch blocked, the detected home offered),
 * `-locked` the engines and Codex's home and command set by the environment.
 */
enum class ServerShot(val scrollTo: String? = null) {
    Advanced,
    /** v144: Authentication scrolled to the top: password configured + token configured (P-ok + T-on). */
    Auth(ServerSettingsTags.section("auth")),
    /** v144: both credentials set by the environment (P-env + T-env). */
    AuthEnv(ServerSettingsTags.section("auth")),
    /** v144: no password (P-unset), so the token row has no keys either (T-nopw). */
    AuthUnset(ServerSettingsTags.section("auth")),
    /** v144: each write just succeeded: the password's saved line and the token's caption + line. */
    AuthSaved(ServerSettingsTags.section("auth")),
    /** L7c: the Client IP source row (scrolled to it) with "Something else" chosen: the Header name row appears. */
    ClientIpCustom(ServerSettingsTags.row(ServerSetting.ClientIpSource)),
    /** L7c: nginx chosen (the code span in the description), the proxy not sending the visitor's address: the warning with its fix open. */
    ClientIpWarning(ServerSettingsTags.row(ServerSetting.ClientIpSource)),
    /** L7c: the source pinned by the environment (TETHER_CLIENT_IP_SOURCE): the lock and "Managed by environment.". */
    ClientIpForced(ServerSettingsTags.row(ServerSetting.ClientIpSource)),
    Locked,
    Lifecycle(ServerSettingsTags.section("lifecycle")),
    Defaults(ServerSettingsTags.section("defaults")),
    /** The last Session defaults row (agent model choice on handover), scrolled into frame. */
    HandoverChoice(ServerSettingsTags.row(com.tether.app.client.ServerSetting.AgentHandoverChoice)),
    /** v165: the "Messages sent during a turn" row (Session lifecycle), on a server that speaks it. */
    SteerMode(ServerSettingsTags.row(com.tether.app.client.ServerSetting.QueueSteerMode)),
    /** v167: the "Message agents after a restart" row (Session lifecycle, after Shutdown drain), on a server that speaks it; anchored on Shutdown drain so both rows are in frame. */
    RestartMessage(ServerSettingsTags.row(com.tether.app.client.ServerSetting.ShutdownDrainMs)),
    Cli(ServerSettingsTags.section("cli")),
    Metadata,
    MetadataText,
    Engines,
    EnginesMissing(EngineTags.card(com.tether.app.client.EngineCard.Opencode)),
    EnginesLocked(EngineTags.card(com.tether.app.client.EngineCard.Codex)),
    /** ta-coik.21: Advanced scrolled to the GitHub connection. */
    GitHub(ServerSettingsTags.GitHub),
    /** ta-coik.21: Advanced scrolled to the GitHub token rows (a refusal under the field in frame). */
    GitHubToken(GitHubTags.Pat),
    /** The Browser section, brought to the top of the frame. */
    Browser(BrowserTags.Section),
    /** v168: the Browser section with the "Browser tools for agents" switch, on a server that speaks it. */
    BrowserTools(BrowserTags.Section),
    /** v171: the Browser section scrolled to the profiles block, on a server that speaks it. */
    BrowserProfiles(BrowserProfilesTags.Block),
    /** The Tether server update section, brought to the top of the frame. */
    ServerUpdate(ServerUpdateTags.Section),
    /** D3-48: OpenCode's Binary row on a server that speaks it, the command Bundled (so the Command field is off) or a custom one. */
    OpencodeBundled(EngineTags.OpencodeBinary),
    OpencodeCustom(EngineTags.OpencodeBinary),
    /** D3-15: Storage, with its report. */
    Storage(ServerSettingsTags.section("storage")),
    ;

    fun binding(): ServerSettingsBinding = when (this) {
        AuthEnv -> ServerFixtures.binding(
            view = ServerFixtures.view(envForced = mapOf("password" to true, "proxyToken" to true, "stateDir" to true)),
            writer = NeverWrites,
        )
        AuthUnset -> ServerFixtures.binding(
            view = ServerFixtures.view(secretsSet = mapOf("password" to false, "proxyToken" to true)),
            writer = NeverWrites,
        )
        AuthSaved -> ServerFixtures.binding(
            writer = NeverWrites,
            secrets = ServerSecretsState().apply {
                saved[ServerSetting.Password] = SecretSaved.PasswordChanged
                saved[ServerSetting.ProxyToken] = SecretSaved.TokenSaved
            },
        )
        ClientIpCustom -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("clientIpSource" to "custom", "clientIpHeader" to "x-real-ip", "clientIpSourceConfirmed" to true, "clientIpStatus" to ServerFixtures.clientIpStatus(mode = "custom", perVisitor = true, statusText = "Sign-in limits: per visitor (proxy)")))),
            writer = NeverWrites,
        )
        ClientIpWarning -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("clientIpSource" to "nginx", "clientIpSourceConfirmed" to true, "clientIpStatus" to ServerFixtures.clientIpStatus(mode = "nginx", perVisitor = false, warning = "no_visitor_address")))),
            writer = NeverWrites,
            clientIpFocus = 1,
        )
        ClientIpForced -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("clientIpSource" to "nginx")), envForced = mapOf("stateDir" to true, "clientIpSource" to true)),
            writer = NeverWrites,
        )
        Locked -> ServerFixtures.binding(
            view = ServerFixtures.view(envForced = mapOf("host" to true, "port" to true, "password" to true, "stateDir" to true, "workspaceRoot" to true)),
            advanced = ServerFixtures.ADVANCED_FORCED,
            writer = NeverWrites,
        )
        EnginesLocked -> ServerFixtures.binding(
            view = ServerFixtures.view(envForced = mapOf("stateDir" to true, "headlessModes" to true, "codexHome" to true, "codexCommand" to true)),
            writer = NeverWrites,
        )
        MetadataText -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("metadataGenerationProviders" to null, "metadataGenerationMode" to "automatic", "metadataGenerationProvider" to null))),
            writer = NeverWrites,
        )
        SteerMode -> ServerFixtures.binding(writer = NeverWrites, serverProtocol = 165)
        OpencodeBundled -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("opencodeCommand" to "bundled"))),
            writer = NeverWrites,
            serverProtocol = 190,
        )
        OpencodeCustom -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("opencodeCommand" to "/opt/opencode/bin/opencode"))),
            writer = NeverWrites,
            serverProtocol = 190,
        )
        Storage -> ServerFixtures.binding(writer = NeverWrites, serverProtocol = 190)
        BrowserTools -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("browserAgentTools" to true))),
            writer = NeverWrites,
            serverProtocol = com.tether.app.client.BROWSER_TOOLS_MIN_PROTOCOL,
        )
        BrowserProfiles -> ServerFixtures.binding(writer = NeverWrites, serverProtocol = com.tether.app.client.BROWSER_PROFILES_MIN_PROTOCOL)
        RestartMessage -> ServerFixtures.binding(
            view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("restartResumeMessage" to true))),
            writer = NeverWrites,
            serverProtocol = com.tether.app.client.RESTART_RESUME_MIN_PROTOCOL,
        )
        else -> ServerFixtures.binding(writer = NeverWrites)
    }
}

/**
 * ta-coik.21: the GitHub connection seeds, timing-free like the others: the controller is built from a
 * state made HERE (so nothing is read on creation), over a source that fails the shot on any call.
 * `-advanced-github` gh installed with no login (the web reference's fresh state: Re-check, Start device
 * flow, the empty token field); `-device` the device flow with its one-time code (GitHub's own example
 * code), Waiting… held, open and Cancel; `-connected` a managed token (Remove Tether token, the form
 * gone); `-errors` (scrolled to the token rows) gh not installed, a failed device flow's line, a typed (masked, obviously FAKE) token
 * and the server's refusal of it. Every Advanced shot draws [Fresh] in its place.
 */
enum class GitHubShot {
    Fresh,
    Device,
    Connected,
    Errors,
    ;

    fun seed(): GitHubSeed = when (this) {
        Fresh -> GitHubSeed(status = GitHubFixtures.NOT_LOGGED_IN)
        Device -> GitHubSeed(status = GitHubFixtures.NOT_LOGGED_IN, deviceFlow = true, poll = GitHubFixtures.pending("WDJB-MJHT", "https://github.com/login/device"))
        Connected -> GitHubSeed(status = GitHubFixtures.MANAGED)
        Errors -> GitHubSeed(
            status = GitHubFixtures.NOT_INSTALLED,
            poll = com.tether.app.client.GitHubDevicePoll(true, com.tether.app.client.GitHubDeviceStatus.Error, null, null, "gh auth login exited with code 1."),
            tokenInput = GitHubFixtures.FAKE_TOKEN,
            tokenError = "That token could not be verified. Check the value and its scopes.",
        )
    }
}

/** The Browser section's seeds, timing-free like the others: the server's two answers (Chromium found; Chromium missing, with the one command). */
enum class BrowserShot {
    Found,
    Missing,

    /** The server can install: Chromium missing, the Install Chromium key. */
    Installable,

    /** The job is running: the progress row and the disabled key. */
    Installing,

    /** The job failed: the reason, the last output lines, Try again, and the command. */
    InstallFailed,

    /** Found, and the binary is the one Tether installed (the " · installed by Tether" suffix). */
    FoundByTether,

    /** Failed with fifteen output lines, long ones, a long unbroken token and indented stack lines: the 12-line bound and the wrapping. */
    InstallFailedLong,

    /** The job finished but the expected Chromium is still not found. */
    InstallNotFound,

    /** The server answered the press with its 409 note while the key is idle. */
    Install409,
    ;

    fun seed(): BrowserSeed = when (this) {
        Found -> BrowserSeed(status = BrowserFixtures.FOUND)
        FoundByTether -> BrowserSeed(status = InstallFixtures.INSTALLED)
        InstallFailedLong -> BrowserSeed(status = InstallFixtures.INSTALLABLE, install = InstallFixtures.LONG_OUTPUT)
        InstallNotFound -> BrowserSeed(status = InstallFixtures.INSTALLABLE, install = InstallFixtures.DONE.copy(output = listOf("Chromium downloaded")))
        Install409 -> BrowserSeed(status = InstallFixtures.INSTALLABLE, install = InstallFixtures.IDLE, installNote = "Chromium is already being installed.")
        Missing -> BrowserSeed(status = BrowserFixtures.MISSING)
        Installable -> BrowserSeed(status = InstallFixtures.INSTALLABLE, install = InstallFixtures.IDLE)
        Installing -> BrowserSeed(status = InstallFixtures.INSTALLABLE, install = InstallFixtures.RUNNING)
        InstallFailed -> BrowserSeed(status = InstallFixtures.INSTALLABLE, install = InstallFixtures.FAILED)
    }
}

/** The Browser source behind a seeded shot: any call is a timing dependency, so it fails the shot. */
private object NeverCalledBrowser : com.tether.app.client.BrowserRuntimeSource {
    override suspend fun status(origin: String): com.tether.app.client.SecurityResult<com.tether.app.client.BrowserRuntimeStatus> = error("a seeded shot must not read the status")
}

/** The GitHub source behind a seeded shot: any call is a timing dependency, so it fails the shot. */
private object NeverCalledGitHub : com.tether.app.client.GitHubConnectionSource {
    override suspend fun status(origin: String): com.tether.app.client.SecurityResult<com.tether.app.client.GitHubConnectionStatus> = error("a seeded shot must not read the status")
    override suspend fun startLogin(origin: String): com.tether.app.client.SecurityResult<Unit> = error("a seeded shot must not start a login")
    override suspend fun pollLogin(origin: String): com.tether.app.client.SecurityResult<com.tether.app.client.GitHubDevicePoll> = error("a seeded shot must not poll")
    override suspend fun cancelLogin(origin: String): com.tether.app.client.SecurityResult<Unit> = error("a seeded shot must not cancel")
    override suspend fun saveToken(origin: String, token: com.tether.app.client.GitHubToken): com.tether.app.client.SecurityResult<com.tether.app.client.GitHubTokenSaved> = error("a seeded shot must not send a token")
    override suspend fun logout(origin: String): com.tether.app.client.SecurityResult<Unit> = error("a seeded shot must not log out")
}

/** The writer behind a seeded shot: a write is a timing dependency (and a bug), so it fails the shot. */
private object NeverWrites : ServerSettingsWriter {
    override fun patch(patch: JsonObject, origin: String): Boolean = error("a seeded shot must not write")
    override fun cliVersion(message: ClientMessage.SetAdvancedSettings, origin: String): Boolean = error("a seeded shot must not write")
    override fun detectEngines(origin: String): Boolean = error("a seeded shot must not scan")
}

/**
 * The Claude accounts seeds of the Engines shots, and where each is scrolled to. Timing-free by
 * construction, like the preferences: the section's state is built HERE and handed in as its
 * initial state, so the first frame is the seeded section and the source is never asked (no fetch,
 * no tap, no round trip). The source behind it would fail the shot if it were.
 */
enum class AccountsShot(val scrollTo: String) {
    Loaded(ClaudeAccountsTags.Section),
    Sync(ClaudeAccountsTags.Sync),
    /** D3-54: one account only: the "Add at least two Claude accounts" note. */
    SyncOne(ClaudeAccountsTags.SyncTooFew),
    Loading(ClaudeAccountsTags.Section),
    Blocked(ClaudeAccountsTags.Section),
    Error(ClaudeAccountsTags.Section),
    /** ta-7rh: a server without #236 refused a change: the note and Try again, every change at rest. */
    Owner(ClaudeAccountsTags.Section),
    /** ta-7rh: a login waiting for its code: the link's host, Open, the empty code field and Submit. */
    Login(ClaudeAccountsTags.loginPanel("claude-work")),
    /** ta-7rh r2: a login link to a long host that is not Anthropic's: its end shown, the quiet warning. */
    LoginElsewhere(ClaudeAccountsTags.loginPanel("claude-work")),
    /** ta-7rh: the nickname row open with a name typed, and the server's refusal under it. */
    Adding(ClaudeAccountsTags.AddField),
    /** ta-7rh: Rename open on "work" (filled with the nickname), its Remove armed ("Confirm remove"), and a failure line under another card. */
    Rename(ClaudeAccountsTags.card("claude-work")),
    ;

    /** The changes' state of the shot (null: none; the reads' seed alone). */
    fun writeSeed(): AccountsWriteSeed? = when (this) {
        Owner -> AccountsWriteSeed(ownerNeeded = true)
        Login -> AccountsWriteSeed(
            logins = mapOf("claude-work" to LoginPanel(com.tether.app.client.ClaudeLoginStatus.AwaitingCode, com.tether.app.client.ClaudeLoginLink.parse("https://claude.ai/oauth/authorize?code=true&client_id=FAKE&state=FAKE"))),
        )
        LoginElsewhere -> AccountsWriteSeed(
            logins = mapOf("claude-work" to LoginPanel(com.tether.app.client.ClaudeLoginStatus.AwaitingCode, com.tether.app.client.ClaudeLoginLink.parse("https://claude.ai.oauth.sign-in-for-your-account-to-continue-securely.evil.example/oauth/authorize"))),
        )
        Adding -> AccountsWriteSeed(adding = true, addText = "home", line = AccountsLine(ClaudeAccountsCopy.ADD_FAILED, error = true))
        Rename -> AccountsWriteSeed(
            renaming = "claude-work",
            renameText = "work",
            // r2: the web's armed Remove ("Confirm remove", tap again within 4 s).
            armedRemove = "claude-work",
            deleteCredentials = mapOf("claude-fresh" to true),
            lines = mapOf("claude-fresh" to AccountsLine(com.tether.app.client.ClaudeAccountActionCopy.NOT_A_CLAUDE_ACCOUNT, error = true)),
        )
        else -> null
    }

    fun seed(): ClaudeAccountsState {
        val origin = AccountsFixtures.ORIGIN
        val loaded = ClaudeAccountsState(
            origin = origin,
            accounts = AccountsFixtures.LIST,
            statuses = mapOf(
                "claude-work" to AccountStatusState.Known(AccountsFixtures.LOGGED_IN),
                "claude-fresh" to AccountStatusState.Failed(AccountsFault.Refused(ClaudeAccountRefusal.NoSuchAccount)),
            ),
            sync = AccountsFixtures.SYNC,
        )
        return when (this) {
            Loaded, Sync, Owner, Login, LoginElsewhere, Adding, Rename -> loaded
            SyncOne -> loaded.copy(accounts = AccountsFixtures.LIST.take(1))
            Loading -> ClaudeAccountsState(origin = origin)
            Blocked -> ClaudeAccountsState(origin = origin, listFault = AccountsFault.Blocked(302))
            Error -> ClaudeAccountsState(origin = origin, listFault = AccountsFault.Unavailable(500))
        }
    }

    fun binding() = ClaudeAccountsBinding(NeverAsked, AccountsFixtures.ORIGIN, AccountsFixtures.TIME, initial = seed(), actions = NeverChanged, writeSeed = writeSeed())
}

/** The changes behind a seeded shot: any call is a timing dependency (and a write), so it fails the shot. */
private object NeverChanged : com.tether.app.client.ClaudeAccountActions by com.tether.app.client.ClaudeAccountActions.Unavailable {
    override suspend fun add(origin: String, nickname: String): com.tether.app.client.SecurityResult<Unit> = error("a seeded shot must not change anything")
    override suspend fun pollLogin(origin: String, accountId: String): com.tether.app.client.SecurityResult<com.tether.app.client.ClaudeLoginState> = error("a seeded shot must not poll")
    override suspend fun runSync(origin: String): com.tether.app.client.SecurityResult<com.tether.app.client.ClaudeSyncSaved> = error("a seeded shot must not sync")
}

/** The source behind a seeded shot: any call is a timing dependency, so it fails the shot. */
private object NeverAsked : ClaudeAccountsSource {
    override suspend fun list(): ClaudeAccountsResult<List<ClaudeAccount>> = error("a seeded shot must not read the list")
    override suspend fun sync(): ClaudeAccountsResult<ClaudeAccountsSync> = error("a seeded shot must not read the sync state")
    override suspend fun status(accountId: String): ClaudeAccountsResult<ClaudeAccountStatus> = error("a seeded shot must not read a status")
    override suspend fun alias(accountId: String): ClaudeAccountsResult<com.tether.app.client.ClaudeAccountAlias> = error("a seeded shot must not read an alias")
}

fun ComposeContentTestRule.snapSettings(
    store: PrefsStore,
    shot: SettingsShot,
    skin: TetherSkin,
    size: String,
    name: String = shot.id,
    /** The shell's own switch: the existing shots say it by their size name; the band shots (ta-smj8) by the width. */
    layout: TetherLayoutClass = if (size == "tablet") TetherLayoutClass.Expanded else TetherLayoutClass.Phone,
    /** After the section is at the top, scroll on until this node's bottom edge is inside the body (W38 L3r: the 2.0x token keys). */
    ensureVisible: String? = null,
    style: com.tether.app.ui.theme.VisualStyle = com.tether.app.ui.theme.VisualStyle.LiquidGlass,
    probe: @androidx.compose.runtime.Composable () -> Unit = {},
) {
    // The stored mode is the skin shown (the web reference's seeded state), so Appearance agrees.
    store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
    // ta-hcps: so is the style; the default stays unwritten.
    if (style != com.tether.app.ui.theme.VisualStyle.LiquidGlass) store.seed(PreferenceKeys.VISUAL_STYLE to style.id)
    // Timing-free by construction (T10.1 r4): the stored preferences are read HERE, and the frame
    // gets them as its live value and its seeded draft, so its first frame is already the loaded
    // dialog (the not-loaded state never renders). Nothing in it animates from a start value then:
    // keys, switches and choice rows compose at their resting look. The clock is driven by hand.
    val stored = runBlocking { store.prefs.preferences.first() }
    val state = SettingsDialogState(shot.tab, GeneralDraft.of(stored), shot.runtimeRoute())
    mainClock.autoAdvance = false
    // T12.2: notifications allowed, so the push row shows the registration (not the permission).
    grantNotificationPermission()
    var focus: androidx.compose.ui.focus.FocusManager? = null
    setContent {
        focus = androidx.compose.ui.platform.LocalFocusManager.current
        val nodeActions = shot.nodes?.let { rememberNodesActions(NeverWritesNodes, it.notice) }
        val devicesController = shot.devices?.let { rememberDevicesController(NeverCalledSecurity, DevicesFixtures.ORIGIN, it.seed(), authenticator = NeverPromptsPasskeys) }
            ?: shot.storage?.let { rememberDevicesController(it.source(), DevicesFixtures.ORIGIN, DevicesSeed(signIn = com.tether.app.client.AppSignIn.SessionCookie), authenticator = NeverPromptsPasskeys) }
        val githubScope = androidx.compose.runtime.rememberCoroutineScope()
        val github = shot.github?.let { g -> androidx.compose.runtime.remember { GitHubConnectionController(NeverCalledGitHub, ServerFixtures.ORIGIN, githubScope, seed = g.seed()) } }
        val browser = shot.browser?.let { b -> androidx.compose.runtime.remember { BrowserRuntimeController(NeverCalledBrowser, ServerFixtures.ORIGIN, githubScope, seed = b.seed()) } }
        val profiles = shot.browserProfiles?.let { l -> androidx.compose.runtime.remember { BrowserProfilesController({ error("the picture asks for nothing") }, githubScope, seed = l) } }
        val updateController = shot.serverUpdate?.let { u ->
            androidx.compose.runtime.remember { com.tether.app.client.ServerUpdateController(com.tether.app.client.ServerUpdateSource.Unavailable, { null }, githubScope, seed = u) }
        }
        SettingsUnderTest(
            store.prefs,
            state,
            style = style,
            probe = probe,
            serverUpdate = updateController,
            mode = skin.mode,
            layout = layout,
            restartRequired = shot.restart,
            initialPreferences = stored,
            claudeAccounts = shot.accounts?.binding() ?: ClaudeAccountsBinding.None,
            serverSettings = shot.server?.binding() ?: ServerSettingsBinding.None,
            providers = shot.profiles?.binding() ?: ProvidersBinding.None,
            nodes = if (shot.nodes != null && nodeActions != null) shot.nodes.binding(nodeActions) else NodesBinding.None,
            devices = devicesController?.let { DevicesBinding(it, now = { DevicesFixtures.NOW }) } ?: DevicesBinding.None,
            github = github?.let { GitHubBinding(it) } ?: GitHubBinding.None,
            browser = browser?.let { BrowserBinding(it, profiles) } ?: BrowserBinding.None,
            push = androidx.compose.runtime.remember { FakePushRegistration(shot.push) },
            accountLimitEntities = if (shot == SettingsShot.AccountCombined) {
                listOf(RuntimeDeskNavItem(RuntimeDeskEntities.usage("claude", "claude-work"), "Claude Code (work)", "Usage only"))
            } else {
                emptyList()
            },
            accountsLimits = { target ->
                if (shot == SettingsShot.AccountCombined) {
                    SettingsRow(
                        kind = RowKind.Server,
                        narrow = size == "phone",
                        text = { modifier ->
                            SettingsRowText(
                                "5 hour limit",
                                androidx.compose.ui.text.AnnotatedString("42% used · resets in 2h 18m · ${target.activeEntity}"),
                                modifier,
                            )
                        },
                    )
                }
            },
        )
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    if (shot.pressUpdate) {
        onNodeWithTag(ServerUpdateTags.Update, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    shot.pressTag?.let { tag ->
        onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    if (shot.pressFix) {
        onNodeWithTag(ClientIpWarningTags.Fix, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    if (shot.accounts != null) {
        // ta-7rh: a field that took focus on opening (Add, Rename) is drawn at rest: no cursor in the shot.
        runOnIdle { focus?.clearFocus(force = true) }
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    if (shot.nodes?.fill == true) {
        onNodeWithTag(NodeTags.Label, useUnmergedTree = true).performTextReplacement("Workstation")
        onNodeWithTag(NodeTags.BaseUrl, useUnmergedTree = true).performTextReplacement("http://10.0.0.2:4173")
        onNodeWithTag(NodeTags.Credential, useUnmergedTree = true).performTextReplacement(NodeFixtures.FAKE_CREDENTIAL)
        runOnIdle { focus?.clearFocus(force = true) }
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    (shot.scrollToTag ?: shot.accounts?.scrollTo ?: shot.server?.scrollTo ?: shot.profiles?.scrollTo ?: shot.nodes?.scrollTo ?: shot.devices?.scrollTo)?.let { scrollTo ->
        val body = onNode(
            hasScrollAction() and hasAnyDescendant(hasTestTag(scrollTo)),
            useUnmergedTree = true,
        )
        val target = onNodeWithTag(scrollTo, useUnmergedTree = true)
        repeat(2) {
            val delta = target.fetchSemanticsNode().positionInRoot.y - body.fetchSemanticsNode().positionInRoot.y
            if (kotlin.math.abs(delta) > 0.5f) body.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
        }
    }
    ensureVisible?.let { tag ->
        val body = onNode(
            hasScrollAction() and hasAnyDescendant(hasTestTag(tag)),
            useUnmergedTree = true,
        )
        val target = onNodeWithTag(tag, useUnmergedTree = true)
        repeat(2) {
            val b = body.fetchSemanticsNode()
            val t = target.fetchSemanticsNode()
            val delta = (t.positionInRoot.y + t.size.height) - (b.positionInRoot.y + b.size.height) + 24f
            if (delta > 0.5f) body.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
        }
    }
    onRoot().captureRoboImage(
        "src/test/screenshots/$name/${skin.id}-$size.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

abstract class SettingsShotBase {
    private val tmp = TemporaryFolder()
    protected val store = PrefsStore(tmp)
    protected val rule = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(rule)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SettingsPhoneScreenshotTest(private val shot: SettingsShot, private val skin: TetherSkin) : SettingsShotBase() {
    @Test fun settings() = rule.snapSettings(store, shot, skin, "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = SettingsShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1000dp-mdpi")
class SettingsTabletScreenshotTest(private val shot: SettingsShot, private val skin: TetherSkin) : SettingsShotBase() {
    @Test fun settings() = rule.snapSettings(store, shot, skin, "expanded")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        // v144: of the Authentication shots only the main one is shot on a tablet.
        fun params(): List<Array<Any>> = SettingsShot.entries.filter { !it.own || it == SettingsShot.AdvancedAuth }.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** PLAN §4: 1.3× font scale does not break the dialog (General, Appearance, the Claude accounts list and a login (ta-7rh), Advanced and its GitHub device flow (ta-coik.21), Metadata, the engine cards, the custom providers, the Nodes list and form, and the Devices top, paired devices and pairing code; Studio light + dark). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class SettingsFontScaleScreenshotTest(private val shot: SettingsShot, private val skin: TetherSkin) : SettingsShotBase() {
    @Test fun settings() = rule.snapSettings(store, shot, skin, "phone", name = "${shot.id}-font-1.3x")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = listOf(SettingsShot.General, SettingsShot.Appearance, SettingsShot.Engines, SettingsShot.EnginesLogin, SettingsShot.Advanced, SettingsShot.AdvancedGitHubDevice, SettingsShot.Metadata, SettingsShot.EnginesCards, SettingsShot.Profiles, SettingsShot.Nodes, SettingsShot.NodesAdding, SettingsShot.Devices, SettingsShot.DevicesPaired, SettingsShot.DevicesCode).flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/**
 * ta-smj8 (W22): the rows at the web's two row breakpoints, 35rem (560) and 640px, either side of each: 560 and 561,
 * 640 and 641 dp, 900 tall, mdpi, Studio only (layout does not vary by skin). The shell's layout class mirrors
 * `settingsLayout()` (Phone at 640 and under); the 35rem row switch is left to its default, which reads the same width.
 */
abstract class SettingsBandShotBase(private val shot: SettingsShot, private val width: Int) : SettingsShotBase() {
    @Test fun settings() = rule.snapSettings(
        store, shot, TetherSkin.Studio, "w$width",
        name = shot.id, layout = if (width <= 640) TetherLayoutClass.Phone else TetherLayoutClass.Expanded,
    )
}

object SettingsBandShots {
    val shots = listOf(
        SettingsShot.General, SettingsShot.Devices, SettingsShot.DevicesPaired, SettingsShot.Nodes,
        SettingsShot.AdvancedCli, SettingsShot.Metadata, SettingsShot.EnginesCards,
    )

    @JvmStatic fun params(): List<Array<Any>> = shots.map { arrayOf<Any>(it) }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w560dp-h900dp-mdpi")
class SettingsBand560ScreenshotTest(shot: SettingsShot) : SettingsBandShotBase(shot, 560) {
    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun params() = SettingsBandShots.params() }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w561dp-h900dp-mdpi")
class SettingsBand561ScreenshotTest(shot: SettingsShot) : SettingsBandShotBase(shot, 561) {
    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun params() = SettingsBandShots.params() }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w640dp-h900dp-mdpi")
class SettingsBand640ScreenshotTest(shot: SettingsShot) : SettingsBandShotBase(shot, 640) {
    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun params() = SettingsBandShots.params() }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w641dp-h900dp-mdpi")
class SettingsBand641ScreenshotTest(shot: SettingsShot) : SettingsBandShotBase(shot, 641) {
    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun params() = SettingsBandShots.params() }
}


/** D3-15: what the Storage report's source answers in a shot (fake paths and sizes only). */
enum class StorageShot {
    Loaded,
    Measuring,
    Error,
    Stale,
    ;

    fun source(): DeviceSecuritySource = object : DeviceSecuritySource by NeverCalledSecurity {
        override suspend fun storage(origin: String): SecurityResult<StorageReport> = when (this@StorageShot) {
            Loaded -> SecurityResult.Ok(StorageFixtures.report(computedAt = DevicesFixtures.NOW - 30_000), origin, null)
            Stale -> SecurityResult.Ok(
                StorageFixtures.report(
                    computedAt = DevicesFixtures.NOW - 3_600_000,
                    incomplete = true,
                ),
                origin,
                null,
            )
            Error -> SecurityResult.Unavailable(500, origin)
            Measuring -> kotlinx.coroutines.awaitCancellation()
        }
    }
}
