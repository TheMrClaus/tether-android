package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.usage.UsageDashboardState
import com.tether.app.ui.usage.UsageRange
import com.tether.app.ui.usage.UsageRangeSwitch
import com.tether.app.ui.usage.UsageTags
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The phone bar with the Usage range switch in it: the switch and every key stay whole; the name, then "New", give way. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h915dp-420dpi")
class TopbarSlotFitTest {
    @get:Rule val rule = createComposeRule()

    private var width by mutableStateOf(412)
    private var scale by mutableStateOf(1f)
    private var workspace by mutableStateOf("ws")
    private var language by mutableStateOf("")

    private fun bar() = rule.setContent {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, scale), LocalReducedMotion provides true) {
            key(language) {
                TetherTheme(ThemeMode.Light) {
                    Box(Modifier.width(width.dp)) {
                        val actions = TopbarActions(onOpenDrawer = {}, onOpenLog = {}, onLogout = {}, onOpenSettings = {}, onNewSession = {}, onNavigate = {})
                        val state = TopbarState(TopBarDestination.Usage, LinkReadout.Connected, wide = false, workspaceLabel = workspace, drawerKey = false, viewportWidth = width)
                        TetherTopbar(actions, state, onToggleMenu = {}, phoneSlot = { UsageRangeSwitch(UsageDashboardState()) })
                    }
                }
            }
        }
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private val px get() = RuntimeEnvironment.getApplication().resources.displayMetrics.density

    /** The three labels and the slot, as wide as they ask to be (the keys clear their text's semantics, so width is the measure). */
    private fun switchWidths() = (UsageRange.entries.map(UsageTags::range) + ShellTags.PhoneSlot).associateWith { bounds(it).width / px }

    @Test
    fun theSwitchAndTheKeysStayWholeBesideAnyName() {
        bar()
        val faults = mutableListOf<String>()
        for (tag in listOf("pt-BR", "en")) for (at in listOf(1f, 1.3f)) I18n.use(tag) {
            language = tag
            scale = at
            workspace = "ws"
            width = 700
            rule.waitForIdle()
            val wish = switchWidths()
            val wordKey = bounds(ShellTags.NewSession).width / px
            for (w in listOf(360, 393, 412)) for (name in listOf("ws", "alpha", "abcdefghijklmnopqrstuvwxyzabcd")) {
                width = w
                workspace = name
                rule.waitForIdle()
                val case = "$tag ${at}x ${w}dp ${name.length}"
                val bar = bounds(ShellTags.Topbar)
                val got = switchWidths()
                // The one case with no room for it: at 1.3x "Tudo" brings the switch to 173dp, and 360dp less the sides (20), the three keys
                // at their least (137), the brand tile (44) and the bar's gap (6.4) leaves 152dp. Its last key is cut there, nothing else.
                val noRoom = tag == "pt-BR" && at > 1f && w == 360
                val cut = if (noRoom) setOf(ShellTags.PhoneSlot, UsageTags.range(UsageRange.All)) else emptySet()
                got.filter { (k, v) -> k !in cut && v < wish.getValue(k) - 0.5f }.forEach { (k, v) -> faults += "$case: $k $v of ${wish[k]}" }
                for (key in listOf(ShellTags.Brand, ShellTags.NewSession, ShellTags.SettingsKey, ShellTags.ToolsMenuKey) + UsageRange.entries.map(UsageTags::range)) {
                    val b = bounds(key)
                    if ((key !in cut && b.width / px < 43.5f) || b.height / px < 43.5f) faults += "$case: $key is ${b.width / px}x${b.height / px}"
                    if (b.left < bar.left - 0.5f || b.right > bar.right + 0.5f) faults += "$case: $key leaves the bar"
                }
                val new = bounds(ShellTags.NewSession).width / px
                val brand = bounds(ShellTags.Brand).width / px
                // The name gives way first: the word goes only when the whole name's room would not have saved it.
                val spare = brand - 44f + bounds(ShellTags.NewSession).left / px - bounds(ShellTags.PhoneSlot).right / px - 6.4f
                if (new < wordKey - 0.5f && spare >= wordKey - new + 0.5f) faults += "$case: New lost its word with ${spare}dp spare"
                println("$case: brand $brand, new $new of $wordKey, switch ${got[ShellTags.PhoneSlot]} of ${wish[ShellTags.PhoneSlot]}")
            }
        }
        assertEquals("", faults.joinToString("\n"))
    }
}
