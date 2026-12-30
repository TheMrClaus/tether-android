package com.tether.app.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tether.app.client.SetupView
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

internal object SetupHandTags {
    const val Page = "shared-setup-hand-page"
    const val Share = "shared-setup-hand-share"
    const val Manage = "shared-setup-hand-manage"
}

/** A file Tether did not write (the web's HandView): its text, read only, and what he may do with it. */
@Composable
internal fun SetupHandPage(c: SharedSetupController, page: SetupPage.Hand, view: SetupView, narrow: Boolean) {
    val group = page.group
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val agent = page.kind == SetupKind.Agent
    val textLabel = if (agent) SetupAgentText.ruleText else SetupText.ruleText
    val wide = if (narrow) Modifier.fillMaxWidth() else Modifier
    Column(Modifier.fillMaxWidth().testTag(SetupHandTags.Page), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            if (agent) SetupAgentText.chipHand else SetupText.chipHand,
            color = t.muted,
            style = settingsText(type.ui, 12f, 650),
            modifier = Modifier.border(1.dp, t.lineStrong, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TetherKey(
                onClick = { c.askShare(true) }, modifier = wide.testTag(SetupHandTags.Share), classes = KeyClasses.ButtonSecondary,
                icon = TetherIcons.Share2, enabled = !c.busy, label = SetupText.accShare,
            )
            if (group.accountIds.size == 1) {
                TetherKey(
                    onClick = { c.takeHand(SetupTake.Here) }, modifier = wide.testTag(SetupHandTags.Manage), classes = KeyClasses.ButtonSecondary,
                    icon = TetherIcons.Check, enabled = !c.busy, label = SetupText.accManage,
                )
            }
        }
        if (page.asking) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetupLine(SetupText.accShareAsk(SafeText.line(group.file.removeSuffix(".md"))))
                SetupBandKey(SetupText.accShareAll, primary = true, enabled = !c.busy) { c.takeHand(SetupTake.All) }
                SetupBandKey(SetupText.accShareChoose, enabled = !c.busy) { c.takeHand(SetupTake.Choose) }
                SetupBandKey(tr("Cancel")) { c.askShare(false) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SetupLabel(textLabel)
            SetupTextArea(0, page.text.orEmpty(), textLabel, "", openKeyboard = false, readOnly = true) {}
            if (page.unread) SetupWarn(SetupText.readUnreadable)
            SetupLine(group.accountIds.joinToString(", ") { id -> view.accounts.firstOrNull { it.id == id }?.let(::setupAccountName) ?: id })
        }
    }
}
