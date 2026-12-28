package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.LauncherAccount
import com.tether.app.client.LauncherAccounts
import com.tether.app.client.LauncherAccounts.TagKind
import com.tether.app.client.LauncherAccounts.UsageStatus
import com.tether.app.client.LauncherAccounts.WindowKind
import com.tether.app.client.LauncherHarness
import com.tether.app.client.UsageBarUi
import com.tether.app.client.UsageTone
import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.theme.FiraCode
import com.tether.app.ui.theme.Archivo
import com.tether.app.ui.theme.LocalTetherTokens

/** Test tags (W10d-A P3). */
object AccountCardsTags {
    const val Block = "launcher-accounts"
    const val Caption = "launcher-accounts-caption"
    fun card(key: String) = "launcher-account-$key"
}

/** Phone columns (owner ruling 12-01 "Wrap 2 per row"); tablet is 3 (spec §4). */
const val PHONE_ACCOUNT_COLUMNS = 2
const val EXPANDED_ACCOUNT_COLUMNS = 3

/** Spec §4 block caption: usage is polite live text. */
internal fun captionStatus(harness: LauncherHarness): UsageStatus = when {
    harness.usageLoading -> UsageStatus.Loading
    harness.accounts.none { it.reported } -> UsageStatus.Error
    else -> UsageStatus.Ready
}

/** The caption text of a harness's account block ("Used · 5h / Weekly", "Reading usage…", "Usage not available"). */
fun accountsCaption(harness: LauncherHarness): String = LauncherAccounts.usageCaption(captionStatus(harness))

/**
 * The block's right caption (spec §2 "right caption same style" as the label row: mono 11sp/650, +0.08em, `muted`,
 * mixed case). The launcher draws it at the end of the block label row; [AccountCards] does not draw it. Polite live
 * text, tagged [AccountCardsTags.Caption].
 */
@Composable
fun AccountsCaption(harness: LauncherHarness, modifier: Modifier = Modifier) {
    val sink = LocalLabelStyleSink.current
    Text(
        accountsCaption(harness),
        modifier.testTag(AccountCardsTags.Caption).semantics { liveRegion = LiveRegionMode.Polite },
        style = launcherLabelStyle(),
        onTextLayout = { sink?.invoke("caption", it.layoutInput.style) },
    )
}

/** Test seam: a card's interaction source by account key (a touch-mode Robolectric golden cannot take real focus). */
internal val LocalAccountCardSources = androidx.compose.runtime.compositionLocalOf<Map<String, MutableInteractionSource>> { emptyMap() }

/**
 * W10d-A P3 (spec §4): a harness's account cards, wrapped [columns] per row (a lone card spans the row); the usage
 * caption is [AccountsCaption], drawn by the caller on the block's label row. While usage loads ([LauncherHarness.usageLoading], decision D3) every card holds its slot with the
 * same rows (values "—", track only), so the block never changes height when the reading lands.
 * [selectedKey] is the chosen account; an unselectable (unavailable) card is disabled and announced as such.
 */
@Composable
fun AccountCards(
    harness: LauncherHarness,
    selectedKey: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = PHONE_ACCOUNT_COLUMNS,
) {
    val t = LocalTetherTokens.current
    Column(modifier.testTag(AccountCardsTags.Block), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = tr("{label} account", "label" to harness.label) },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val perRow = columns.coerceAtLeast(1)
            harness.accounts.chunked(perRow).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { account ->
                        AccountCard(
                            account, selected = account.key == selectedKey, loading = harness.usageLoading,
                            onClick = { onSelect(account.key) }, modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    // A lone card spans the row; the odd last card of a longer list keeps its column width.
                    if (harness.accounts.size > 1) repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AccountCard(account: LauncherAccount, selected: Boolean, loading: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.css.rMd) // `.lnc-card { border-radius: var(--r-md) }`
    val injected = LocalAccountCardSources.current[account.key]
    val source = remember(injected) { injected ?: MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val enabled = account.selectable
    val tag = LauncherAccounts.accountTag(account, selected)
    val textColor = if (enabled) t.white else t.faint
    val spoken = buildString {
        append(accountLabelText(account.label))
        if (LauncherAccounts.showIdentity(account)) append(", ").append(account.identity)
        append(". ").append(if (loading) tr("Reading usage") else account.readout)
        // The readout already says "near limit" / "almost out"; "selected" is TalkBack's own state announcement,
        // so the Selected chip is never spoken (filtered by kind, loading or not).
        if (tag != null && tag.kind != TagKind.Selected && !spokenHas(account, loading, tag.text)) append(", ").append(tag.text.lowercase())
    }
    val fill = if (selected) t.accentWash else t.graphite
    Column(
        modifier
            .testTag(AccountCardsTags.card(account.key))
            .heightIn(min = 44.dp)
            .focusRing(focused, shape, t.accent)
            .background(fill, shape)
            .then(if (pressed && !selected) Modifier.background(t.pressShade, shape) else Modifier)
            .border(if (selected) 2.dp else 1.dp, if (selected) t.accent else t.line, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, interactionSource = source, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The merged sentence above is what TalkBack reads; the drawn rows are hidden from it (bars hidden, spec §8).
        Column(Modifier.clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(accountLabelText(account.label), style = TextStyle(fontFamily = Archivo, fontSize = 14.sp, fontWeight = FontWeight(650), color = textColor))
                if (LauncherAccounts.showIdentity(account)) {
                    Text(account.identity, style = TextStyle(fontFamily = FiraCode, fontSize = 12.sp, color = if (enabled) t.muted else t.faint))
                }
            }
            val labelW = textWidth(tr("Weekly"))
            val valueW = textWidth("100%")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ReadoutRow(WindowKind.FiveHour, account.fiveHour.takeUnless { loading }, account.stale, enabled, labelW, valueW)
                ReadoutRow(WindowKind.Weekly, account.weekly.takeUnless { loading }, account.stale, enabled, labelW, valueW)
            }
            if (tag != null) AccountTagChip(tag.kind, tag.text)
        }
    }
}

private fun spokenHas(account: LauncherAccount, loading: Boolean, tagText: String): Boolean =
    !loading && account.readout.contains(tagText, ignoreCase = true)

private val readoutStyle = TextStyle(fontFamily = FiraCode, fontSize = 12.sp, fontFeatureSettings = "tnum")

/** The intrinsic width of [sample] in the readout face, so the label and value columns line up on both rows. */
@Composable
private fun textWidth(sample: String): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(sample, density.density, density.fontScale) { with(density) { measurer.measure(sample, readoutStyle).size.width.toDp() } }
}

@Composable
private fun ReadoutRow(kind: WindowKind, bar: UsageBarUi?, stale: Boolean, enabled: Boolean, labelW: Dp, valueW: Dp) {
    val t = LocalTetherTokens.current
    val text = LauncherAccounts.readoutText(kind, bar, stale, 0L, null)
    val barShape = RoundedCornerShape(2.dp)
    val valueColor = when {
        !enabled || bar == null || stale -> if (enabled) t.muted else t.faint
        bar.tone == UsageTone.Critical -> t.danger
        bar.tone == UsageTone.Warn -> t.amber
        else -> t.ink
    }
    val fillColor = when (bar?.tone) {
        UsageTone.Critical -> t.danger
        UsageTone.Warn -> t.amber
        else -> t.running
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text.word, Modifier.width(labelW), maxLines = 1, softWrap = false, style = readoutStyle.copy(color = if (enabled) t.muted else t.faint))
        Box(Modifier.weight(1f).height(4.dp).background(t.slate, barShape).border(1.dp, t.line, barShape)) {
            if (bar != null) {
                Box(
                    Modifier.fillMaxHeight().fillMaxWidth(bar.percent / 100f).alpha(if (stale) 0.5f else 1f).background(fillColor, barShape),
                )
            }
        }
        Text(text.value, Modifier.width(valueW), maxLines = 1, softWrap = false, textAlign = TextAlign.End, style = readoutStyle.copy(color = valueColor))
    }
}

@Composable
private fun AccountTagChip(kind: TagKind, text: String) {
    val t = LocalTetherTokens.current
    val (bg: Color, fg: Color) = when (kind) {
        TagKind.Almost -> t.dangerWash to t.danger
        TagKind.Near -> t.amberWash to t.amber
        TagKind.Expired, TagKind.Unavailable -> t.slate to t.muted
        TagKind.Selected -> t.accentWash to t.accent
    }
    val shape = RoundedCornerShape(4.dp)
    Text(
        text,
        Modifier.background(bg, shape).border(1.dp, fg, shape).padding(horizontal = 6.dp, vertical = 2.dp),
        style = TextStyle(fontFamily = FiraCode, fontSize = 11.sp, color = fg),
    )
}
