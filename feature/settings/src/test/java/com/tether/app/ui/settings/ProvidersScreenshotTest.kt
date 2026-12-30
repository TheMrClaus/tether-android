package com.tether.app.ui.settings

import com.tether.app.ui.theme.mode
import com.tether.app.ui.prefs.PreferenceKeys
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ProviderCliAccountStatus
import com.tether.app.client.ProviderCliActionAck
import com.tether.app.client.ProviderCliJson
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ProviderCliOverview
import com.tether.app.client.ProviderCliSource
import com.tether.app.protocol.i18n.I18n
import com.tether.app.client.SecurityResult
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Providers page as the web draws it (providers-settings.tsx at v0.2.42). The answers are the files in
 * `test/resources/providers-look/`, the same ones the web reference captures were stubbed with, against one fixed clock.
 */
object ProvidersLook {
    const val NOW = 1_800_000_000_000L

    fun json(name: String): JsonObject =
        Json.parseToJsonElement(checkNotNull(javaClass.getResource("/providers-look/$name.json")).readText()).jsonObject

    fun overview(name: String): ProviderCliOverview = checkNotNull(ProviderCliJson.overview(json(name)))

    /** The state of the captured server: no engine switched on, no home set. */
    fun server(): ServerSettingsBinding = ServerFixtures.binding(
        view = ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("headlessModes" to "fake", "codexHome" to null))),
    )

    class Source(private val answer: SecurityResult<ProviderCliOverview>) : ProviderCliSource by ProviderCliSource.Unavailable {
        override suspend fun removeAccount(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck> =
            SecurityResult.Refused(409, "Work is used by a running session. End it, then try again.", ServerFixtures.ORIGIN)
        override suspend fun overview(origin: String, forceRefresh: Boolean) = answer
        override suspend fun startLogin(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliLoginState> =
            SecurityResult.Ok(ProviderCliJson.loginState(json("login")), ServerFixtures.ORIGIN, null)
        override suspend fun pollLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliLoginState> =
            SecurityResult.Ok(ProviderCliJson.loginState(json("login")), ServerFixtures.ORIGIN, null)
        override suspend fun accountStatus(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliAccountStatus> =
            error("a picture asks for no status")
    }
}

enum class ProvidersShot(
    val id: String,
    val provider: String? = null,
    val answer: String? = "overview",
    val act: ComposeContentTestRule.(ProviderCliController) -> Unit = {},
) {
    List("providers-list"),
    SearchNone("providers-search-none", act = {
        onNode(hasContentDescription("Search providers")).performSemanticsAction(SemanticsActions.RequestFocus)
        it.query = "zzz"
    }),
    Codex("providers-detail-accounts", "codex"),
    Claude("providers-detail-claude", "claude"),
    Gemini("providers-detail-needs-setup", "gemini"),
    SignOut("providers-sign-out", "codex", act = { onNodeWithTag(ProviderCliTags.signOut("default")).performClick() }),
    Remove("providers-remove", "codex", act = { onNodeWithTag(ProviderCliTags.remove("work")).performClick() }),
    RowError("providers-row-error", "codex", act = { c -> runOnUiThread { c.removeAccount("codex", "work") } }),
    Login("providers-sign-in", "codex", act = { c -> runOnUiThread { c.startLogin("codex", "work", null) } }),
    AddForm("providers-add-account", "codex", act = { c ->
        onNodeWithTag(ProviderCliTags.addAccount("codex")).performClick()
        c.formFor(ProvidersLook.overview("overview").providers.first { it.id == "codex" }).authKind = "api-key"
    }),
    Running("providers-install-running", "antigravity", "running"),
    Failed("providers-install-failed", "antigravity", "failed"),
    LoadError("providers-load-error", answer = null),
    HarnessNpm("providers-remove-harness-npm", "codex", "remove-npm", { onNodeWithTag(ProviderCliTags.removeHarness("codex")).performClick() }),
    HarnessManual("providers-remove-harness-manual", "codex", "remove-manual", { onNodeWithTag(ProviderCliTags.removeHarness("codex")).performClick() });

    /** Drawn once per language by [ProvidersRemoveHarnessScreenshotTest], not on every size and skin. */
    val harness: Boolean get() = name.startsWith("Harness")
}

private fun ComposeContentTestRule.snapProviders(store: PrefsStore, shot: ProvidersShot, skin: TetherSkin, size: String, style: VisualStyle, id: String = shot.id) {
    store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
    if (style != VisualStyle.LiquidGlass) store.seed(PreferenceKeys.VISUAL_STYLE to style.id)
    val stored = runBlocking { store.prefs.preferences.first() }
    val route = RuntimeDeskRoute(
        RuntimeDeskDestinations.Engines,
        shot.provider ?: "claude",
        if (shot.provider == null) RuntimeDeskLevel.Entities else RuntimeDeskLevel.Detail,
    )
    val state = SettingsDialogState(SettingsTab.Engines, GeneralDraft.of(stored), route)
    val answer = shot.answer?.let { SecurityResult.Ok(ProvidersLook.overview(it), ServerFixtures.ORIGIN, null) }
        ?: SecurityResult.Unavailable(500, ServerFixtures.ORIGIN)
    val controller = ProviderCliController(ProvidersLook.Source(answer), ServerFixtures.ORIGIN, CoroutineScope(Dispatchers.Unconfined)) { ProvidersLook.NOW }
    controller.load()
    mainClock.autoAdvance = false
    grantNotificationPermission()
    setContent {
        SettingsUnderTest(
            store.prefs,
            state,
            style = style,
            mode = skin.mode,
            layout = if (size == "phone") TetherLayoutClass.Phone else TetherLayoutClass.Expanded,
            initialPreferences = stored,
            claudeAccounts = AccountsShot.Loaded.binding(),
            serverSettings = ProvidersLook.server(),
            providerCli = ProviderCliBinding(controller, { true }, 194),
        )
    }
    mainClock.advanceTimeBy(1_000)
    waitForIdle()
    shot.act(this, controller)
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    mainClock.advanceTimeBy(1_000)
    waitForIdle()
    onRoot().captureRoboImage(
        "src/test/screenshots/$id/${skin.id}-$size.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

/** The web's 390 wide phone, in a window tall enough for the whole page. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1420dp-xhdpi")
class ProvidersPhoneScreenshotTest(private val shot: ProvidersShot, private val skin: TetherSkin) : SettingsShotBase() {
    @Test fun providers() = rule.snapProviders(store, shot, skin, "phone", VisualStyle.LiquidGlass)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ProvidersShot.entries.filterNot { it.harness }.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1100dp-xhdpi")
class ProvidersTabletScreenshotTest(private val shot: ProvidersShot, private val skin: TetherSkin) : SettingsShotBase() {
    @Test fun providers() = rule.snapProviders(store, shot, skin, "tablet", VisualStyle.LiquidGlass)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ProvidersShot.entries.filterNot { it.harness }.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** Classic on a phone, dark: the removal question and a row's error. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1420dp-xhdpi")
class ProvidersClassicAccountScreenshotTest(private val shot: ProvidersShot) : SettingsShotBase() {
    @Test fun classic() = rule.snapProviders(store, shot, TetherSkin.StudioDark, "phone", VisualStyle.Classic, "classic-${shot.id}")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(ProvidersShot.Remove, ProvidersShot.RowError).map { arrayOf<Any>(it) }
    }
}

/** Classic on a phone, and the 1280 wide tablet: the list and one provider, dark. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ProvidersOtherScreenshotTest(private val shot: ProvidersShot) : SettingsShotBase() {
    @Config(qualifiers = "w390dp-h1420dp-xhdpi")
    @Test fun classic() = rule.snapProviders(store, shot, TetherSkin.StudioDark, "phone", VisualStyle.Classic, "classic-${shot.id}")

    @Config(qualifiers = "w1280dp-h1000dp-xhdpi")
    @Test fun wide() = rule.snapProviders(store, shot, TetherSkin.StudioDark, "wide", VisualStyle.LiquidGlass)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(ProvidersShot.List, ProvidersShot.Codex).map { arrayOf<Any>(it) }
    }
}

/** The Remove panel on a phone, in both languages. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1420dp-xhdpi")
class ProvidersRemoveHarnessScreenshotTest(private val shot: ProvidersShot, private val language: String) : SettingsShotBase() {
    @Test fun panel() = I18n.use(language) {
        rule.snapProviders(store, shot, TetherSkin.StudioDark, "phone", VisualStyle.LiquidGlass, "${shot.id}-$language")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ProvidersShot.entries.filter { it.harness }
            .flatMap { s -> listOf(I18n.ENGLISH, I18n.PT_BR).map { arrayOf<Any>(s, it) } }
    }
}
