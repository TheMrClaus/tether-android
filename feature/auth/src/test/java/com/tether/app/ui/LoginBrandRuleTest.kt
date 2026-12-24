package com.tether.app.ui

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.client.InMemorySettings
import com.tether.app.client.RealTetherClient
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import com.tether.app.ui.theme.tokensFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-4eho: the phone brand panel's hairline, v0.2.40 studio-login.module.css: under it in Liquid Glass (:124), on its right edge in classic (:140). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class LoginBrandRuleTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() = scope.cancel()

    @Test fun theHairlineIsOnTheWebsEdge() {
        rule.setContent {
            TetherTheme(skin.mode, style) {
                LoginScreen(client = RealTetherClient(settings = InMemorySettings(), httpClient = OkHttpClient(), scope = scope), surface = LoginSurface.Studio)
            }
        }
        rule.waitForIdle()
        val px = rule.onNodeWithTag(LoginTags.BrandPanel, useUnmergedTree = true).captureToImage().toPixelMap()
        val line = tokensFor(skin, style).css.border
        val under = px[px.width / 2, px.height - 1]
        val side = px[px.width - 1, px.height / 2]
        val classic = style == VisualStyle.Classic
        assertEquals("the edge that has the hairline", line, if (classic) side else under)
        assertNotEquals("the edge that has none", line, if (classic) under else side)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
