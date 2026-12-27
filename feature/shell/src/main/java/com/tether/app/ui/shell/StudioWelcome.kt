package com.tether.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tether.app.client.LabelText
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.ProviderLogo
import com.tether.app.ui.icons.ProviderLogos
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.icons.providerBrandTile
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

/** Test tags of the Studio welcome. */
object StudioWelcomeTags {
    const val Root = "studio-welcome"
    const val OpenWorkspace = "studio-welcome-open-workspace"
    const val Providers = "studio-welcome-providers"
    const val DemoLink = "studio-welcome-demo-link"
    fun provider(index: Int) = "studio-welcome-provider:$index"
}

/**
 * components/studio-welcome.tsx (tether 887c222): Studio's empty Sessions stage — "Room for your
 * next big idea.", Start a session (the draft sheet, the sidebar's "+ New") and Open workspace
 * (the workspace folder picker), both disabled while the link is down; the three workflow tiles;
 * the providers footer. Styled by app/studio.css 413-430 (desktop) and 471-479 (below 48rem;
 * here: the phone shell, PLAN D10).
 *
 * dashboard.tsx 1721-1728 mounts it with no theme condition: Studio light and dark are the only
 * families at 887c222, so it is the empty stage in both.
 *
 * The web's "Explore the interactive demo" link (`/web#demo` on the server) is ported with the web's behaviour: it opens
 * that page of the user's own server in the browser (owner ruling for the parity run: follow the web; the earlier ta-3e7 omission is withdrawn).
 */
@Composable
fun StudioWelcome(
    connected: Boolean,
    providers: List<ProviderAvailability>,
    onNewSession: () -> Unit,
    onOpenWorkspace: () -> Unit,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    /** `/web#demo` on the server (studio-welcome.tsx:42 `<Link href="/web#demo">`): the link opens it in the browser. Null = nothing to open. */
    demoUrl: String? = null,
) {
    val t = LocalTetherTokens.current
    val window = LocalWindowInfo.current.containerSize
    val (vw, vh) = with(LocalDensity.current) { window.width.toDp().value to window.height.toDp().value }
    // `.studio-welcome { padding: clamp(2rem, 5vw, 5rem) }`; phone `2.25rem 1.5rem`.
    val padH = if (expanded) (vw * 0.05f).coerceIn(32f, 80f).dp else 24.dp
    val padV = if (expanded) padH else 36.dp
    BoxWithConstraints(modifier.fillMaxSize().background(t.graphite).testTag(StudioWelcomeTags.Root)) {
        val minHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight)
                .padding(horizontal = padH, vertical = padV),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // `.studio-welcome-inner { width: min(100%, 64rem); margin: auto }`.
            Column(Modifier.widthIn(max = 1024.dp).fillMaxWidth()) {
                WelcomeHeading(expanded, vw)
                WelcomeCopy(expanded)
                // `.studio-welcome-actions { flex-wrap: wrap; gap: 0.75rem }`.
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WelcomeKey(tr("Start a session"), TetherIcons.Plus, KeyClasses.ButtonPrimary, connected, onNewSession, ShellTags.StartSessionKey)
                    WelcomeKey(tr("Open workspace"), TetherIcons.FolderOpen, KeyClasses.ButtonSecondary, connected, onOpenWorkspace, StudioWelcomeTags.OpenWorkspace)
                }
                Spacer(Modifier.height(if (expanded) (vh * 0.07f).coerceIn(48f, 96f).dp else 40.dp))
                Workflow(expanded)
                // `.studio-welcome-footer { padding-top: 1.5rem }`.
                Spacer(Modifier.height(24.dp))
                // `.studio-welcome-footer`: providers left, the demo link right; stacked with a 0.5rem gap below 48rem (studio.css:628,688).
                if (expanded) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Box(Modifier.weight(1f)) { ProvidersFooter(providers) }
                        DemoLink(demoUrl)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProvidersFooter(providers)
                        DemoLink(demoUrl)
                    }
                }
            }
        }
    }
}

/** `.studio-demo-link` (studio.css:633): "Explore the interactive demo" and an arrow, `--violet` 0.78rem / 650, a 44px target. */
@Composable
private fun DemoLink(url: String?) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clickable(role = androidx.compose.ui.semantics.Role.Button) { if (url != null) runCatching { uri.openUri(url) } }
            .testTag(StudioWelcomeTags.DemoLink),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(tr("Explore the interactive demo"), color = t.violet, maxLines = 1, style = cssText(type.ui, 0.78f, 650))
        Icon(TetherIcons.ArrowRight, contentDescription = null, tint = t.violet, modifier = Modifier.size(15.dp))
    }
}

/** `.studio-welcome-heading`: 650, line-height 1.08, −0.04em, `max-width: 14ch`, the second line violet. */
@Composable
private fun WelcomeHeading(expanded: Boolean, vw: Float) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // Desktop `clamp(2.8rem, 4.7vw, 4.9rem)`; phone `clamp(2.5rem, 9vw, 3.7rem)`.
    val px = if (expanded) (vw * 0.047f).coerceIn(44.8f, 78.4f) else (vw * 0.09f).coerceIn(40f, 59.2f)
    Text(
        buildAnnotatedString {
            // One sentence; the highlighted words stand where {highlight} is.
            val headline = tr("Room for your\n{highlight}")
            append(headline.substringBefore("{highlight}"))
            withStyle(SpanStyle(color = t.violet)) { append(tr("next big idea.")) }
            append(headline.substringAfter("{highlight}", ""))
        },
        color = t.white,
        style = cssText(type.ui, px / 16f, 650, trackingEm = -0.04f, lineHeight = 1.08f).copy(lineBreak = LineBreak.Heading),
        modifier = Modifier.widthIn(max = (14 * CH_EM * px).dp).semantics { heading() },
    )
}

/** `.studio-welcome-copy`: `--muted`, line-height 1.8, `max-width: 44ch`; 1rem (phone 0.9rem). */
@Composable
private fun WelcomeCopy(expanded: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val rem = if (expanded) 1f else 0.9f
    Text(
        tr("Your projects, your agents, one place to make progress. Open a workspace and pick up where inspiration takes you."),
        color = t.muted,
        style = cssText(type.ui, rem, 400, lineHeight = 1.8f).copy(lineBreak = LineBreak.Paragraph),
        modifier = Modifier
            .padding(top = if (expanded) 24.dp else 20.dp, bottom = if (expanded) 32.dp else 24.dp)
            .widthIn(max = (44 * CH_EM * rem * 16f).dp),
    )
}

/** `.studio-welcome-actions .button-*`: 3rem tall, `padding-inline: 1.15rem`, a 17px glyph. */
@Composable
private fun WelcomeKey(label: String, icon: ImageVector, classes: Set<com.tether.app.ui.components.KeyClass>, enabled: Boolean, onClick: () -> Unit, tag: String) {
    TetherKey(
        // A disabled key's semantics click still reaches `clickable`'s action; offline it does nothing.
        onClick = { if (enabled) onClick() },
        classes = classes,
        label = label,
        icon = icon,
        iconSize = 17.dp,
        minHeight = 48.dp,
        enabled = enabled,
        contentPadding = 18.4.dp,
        modifier = Modifier.testTag(tag),
    )
}

private class WorkflowItem(val icon: ImageVector, val title: String, val body: String)

/**
 * The tiles' glyphs as the web draws them: lucide-react 1.47.0 (tether 887c222's lock) at
 * `strokeWidth={1.7}`. The app's lucide build is older and its git-branch is a different shape, so
 * the three are drawn here from the web's own path data (circles as two arcs).
 */
private fun lucide1_7(name: String, vararg paths: String): ImageVector =
    ImageVector.Builder("Welcome.$name", 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { d ->
            addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx + r} ${cy}a$r $r 0 1 1 ${-2 * r} 0a$r $r 0 1 1 ${2 * r} 0"

private val WelcomeGitBranch = lucide1_7("GitBranch", "M15 6a9 9 0 0 0-9 9V3", circle(18f, 6f, 3f), circle(6f, 18f, 3f))
private val WelcomeMessageSquare = lucide1_7(
    "MessageSquare",
    "M22 17a2 2 0 0 1-2 2H6.828a2 2 0 0 0-1.414.586l-2.202 2.202A.71.71 0 0 1 2 21.286V5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2z",
)
private val WelcomeRadio = lucide1_7(
    "Radio",
    "M16.247 7.761a6 6 0 0 1 0 8.478",
    "M19.075 4.933a10 10 0 0 1 0 14.134",
    "M4.925 19.067a10 10 0 0 1 0-14.134",
    "M7.753 16.239a6 6 0 0 1 0-8.478",
    circle(12f, 12f, 2f),
)

private val WorkflowItems by perLanguage {
    listOf(
        WorkflowItem(WelcomeGitBranch, tr("Start with your project"), tr("Work in an existing folder or give an idea its own worktree.")),
        WorkflowItem(WelcomeMessageSquare, tr("Choose your collaborator"), tr("Bring your preferred coding agent, models, and tools.")),
        WorkflowItem(WelcomeRadio, tr("Stay in the conversation"), tr("Follow progress and answer your agents from any screen.")),
    )
}

/**
 * `.studio-workflow`: a `1px --line` rule above and below, `padding-block: 1.75rem`; three columns
 * `gap: 2rem` (phone: one column, `gap: 1.4rem`, the glyph in a 1.4rem column beside the text).
 */
@Composable
private fun Workflow(expanded: Boolean) {
    val t = LocalTetherTokens.current
    val rules = Modifier
        .fillMaxWidth()
        .drawBehind {
            val px = 1.dp.toPx()
            drawRect(t.line, Offset.Zero, Size(size.width, px))
            drawRect(t.line, Offset(0f, size.height - px), Size(size.width, px))
        }
        .padding(vertical = 28.dp)
    if (expanded) {
        Row(rules, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            WorkflowItems.forEach { item ->
                Column(Modifier.weight(1f)) {
                    WorkflowIcon(item.icon)
                    WorkflowTitle(item.title, Modifier.padding(top = 14.4.dp, bottom = 8.dp))
                    // `max-width: 28ch` at 0.8rem.
                    WorkflowBody(item.body, Modifier.widthIn(max = (28 * CH_EM * 12.8f).dp))
                }
            }
        }
    } else {
        Column(rules, verticalArrangement = Arrangement.spacedBy(22.4.dp)) {
            WorkflowItems.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.width(22.4.dp).padding(top = 1.6.dp)) { WorkflowIcon(item.icon) }
                    Column(Modifier.weight(1f)) {
                        WorkflowTitle(item.title, Modifier.padding(bottom = 4.8.dp))
                        WorkflowBody(item.body)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkflowIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = LocalTetherTokens.current.violet, modifier = Modifier.size(21.dp))
}

/** `.studio-workflow-item h2`: 0.875rem / 700, `--white`. */
@Composable
private fun WorkflowTitle(text: String, modifier: Modifier) {
    val t = LocalTetherTokens.current
    Text(text, color = t.white, style = cssText(LocalTetherTypography.current.ui, 0.875f, 700), modifier = modifier.semantics { heading() })
}

/** `.studio-workflow-item p`: 0.8rem, line-height 1.7, `--muted`. */
@Composable
private fun WorkflowBody(text: String, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Text(
        text,
        color = t.muted,
        style = cssText(LocalTetherTypography.current.ui, 0.8f, 400, lineHeight = 1.7f).copy(lineBreak = LineBreak.Paragraph),
        modifier = modifier,
    )
}

/**
 * `.studio-welcome-providers` ("Available agents"): wrapped, `gap: 1rem`; each entry the logo
 * (1rem) and the label at 0.72rem, `--ink` when available, else `--muted`, titled "Available" or
 * "Not configured" (TalkBack hears that state; never the colour alone). A provider with no mark
 * shows the web's fallback letter run into its label. Labels come from the server: drawn through
 * the label rule ([LabelText.label]); one that cleans to nothing spells out its id.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvidersFooter(providers: List<ProviderAvailability>) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    FlowRow(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = tr("Available agents") }
            .testTag(StudioWelcomeTags.Providers),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        providers.forEachIndexed { index, p ->
            val label = LabelText.label(p.label).ifEmpty { LabelText.visibleValue(p.id) }
            // The span holding the mark is its container: the brand tile (globals.css 11207-11224,
            // which outranks `.studio-welcome-providers .is-available`) covers the label too.
            val tile = providerBrandTile(p.id)
            val ink = tile?.content ?: if (p.available) t.ink else t.muted
            val mark = ProviderLogos.mark(p.id)
            Row(
                Modifier
                    .then(if (tile != null) Modifier.background(tile.background) else Modifier)
                    .clearAndSetSemantics {
                        contentDescription = label
                        stateDescription = if (p.available) tr("Available") else tr("Not configured")
                        testTag = StudioWelcomeTags.provider(index)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.4.dp),
            ) {
                val style = cssText(type.ui, 0.72f, 400)
                if (mark != null) {
                    // ProviderLogo, not a bare Icon: a `colored` mark (gemini) keeps its own fills.
                    ProviderLogo(p.id, color = ink, markSize = LogoSize)
                    Text(label, color = ink, style = style)
                } else {
                    // provider-logo.tsx renders the bare letter: one text run with the label.
                    Text(ProviderLogos.fallbackLetter(p.id) + label, color = ink, style = style)
                }
            }
        }
    }
}

private val LogoSize: Dp = 16.dp

/** CSS `ch` in Manrope: the "0" advance, 578/1000 em (manrope_variable.ttf hmtx). */
private const val CH_EM = 0.578f
