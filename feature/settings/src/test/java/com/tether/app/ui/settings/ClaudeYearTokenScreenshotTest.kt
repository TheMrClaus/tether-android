package com.tether.app.ui.settings

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.AccountUsage
import com.tether.app.client.ClaudeCredential
import com.tether.app.client.ClaudeLoginLink
import com.tether.app.client.ClaudeYearToken
import com.tether.app.client.FixedRouteHttp
import com.tether.app.client.UsageJson
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.mode
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

private const val NOW = 1_800_000_000_000L // Jan 15, 2027
private const val DAY = 86_400_000L
private const val ID = "claude-work"

private fun reading(days: Long?, known: Boolean = true, inUse: ClaudeCredential = ClaudeCredential.Login): Map<String, AccountUsage> {
    val base = UsageJson.accounts(
        FixedRouteHttp.parseObject("""{"ok":true,"generatedAt":1,"codex":[],"claude":[{"id":"$ID","label":"Work","managed":true}]}""")!!,
    )!!.claude.single()
    val token = days?.let { ClaudeYearToken((NOW + it * DAY).toDouble(), known, ended = it < 0) }
    return mapOf(ID to base.copy(yearToken = token, credentialInUse = if (token == null) ClaudeCredential.Login else inUse))
}

private fun flow(step: YearTokenStep, message: String? = null) = YearTokenSeed(
    readings = reading(null),
    flows = mapOf(ID to YearTokenPanel(step, ClaudeLoginLink.parse("https://claude.ai/oauth/authorize?code=true"), message = message)),
)

enum class YearTokenShot(val id: String, val seed: YearTokenSeed) {
    None("none", YearTokenSeed(reading(null))),
    Healthy("healthy", YearTokenSeed(reading(340))),
    Soon("soon-about", YearTokenSeed(reading(7, known = false))),
    Ended("ended", YearTokenSeed(reading(-1, inUse = ClaudeCredential.None))),
    InUse("in-use", YearTokenSeed(reading(340, inUse = ClaudeCredential.YearToken))),
    Replace("replace", YearTokenSeed(reading(340), replacing = ID)),
    Remove("remove", YearTokenSeed(reading(340), removing = ID)),
    // Opened by its button, so the day the app offers is in the picture.
    Paste("paste", YearTokenSeed(reading(null))),
    PendingUrl("pending-url", YearTokenSeed(reading(null), flows = mapOf(ID to YearTokenPanel(YearTokenStep.PendingUrl)))),
    Code("awaiting-code", flow(YearTokenStep.AwaitingCode)),
    Checking("checking", flow(YearTokenStep.Checking)),
    Confirm("confirm-account", flow(YearTokenStep.ConfirmAccount)),
    Success("success", flow(YearTokenStep.Success)),
    Error("error", flow(YearTokenStep.Error, "The code was not accepted.")),
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1800dp-420dpi")
class ClaudeYearTokenScreenshotTest(private val shot: YearTokenShot, private val skin: TetherSkin) : SettingsShotBase() {
    @Test fun yearToken() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
        val stored = runBlocking { store.prefs.preferences.first() }
        val state = SettingsDialogState(
            SettingsTab.Engines,
            GeneralDraft.of(stored),
            RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, RuntimeDeskEntities.account("claude", ID), RuntimeDeskLevel.Detail),
        )
        rule.mainClock.autoAdvance = false
        grantNotificationPermission()
        rule.setContent {
            SettingsUnderTest(
                store.prefs,
                state,
                mode = skin.mode,
                initialPreferences = stored,
                claudeAccounts = AccountsShot.Loaded.binding().copy(yearSeed = shot.seed, today = { "2027-01-15" }, now = { NOW }),
            )
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val part = rule.onNodeWithTag(YearTokenTags.part(ID), useUnmergedTree = true)
        part.performScrollTo()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        if (shot == YearTokenShot.Paste) {
            rule.onNodeWithTag(YearTokenTags.paste(ID), useUnmergedTree = true).performScrollTo().performClick()
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            part.performScrollTo()
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
        }
        part.captureRoboImage(
            "src/test/screenshots/claude-year-token-${shot.id}/${skin.id}-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = YearTokenShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
