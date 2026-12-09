package com.tether.app.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdatePhases
import com.tether.app.client.UpdateView
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.settings.ServerVersionWindow
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.Manrope
import com.tether.app.ui.theme.TetherDimens
import com.tether.app.ui.theme.TetherWeights

object ServerUpdateBannerTags {
    const val Banner = "server-update-banner"
    const val Action = "server-update-banner-action"
    const val Dismiss = "server-update-banner-dismiss"
}

/** The words of one banner state: title, body, key label and its TalkBack label, icon. Null when the banner is not shown. */
data class ServerUpdateBannerModel(val title: String, val body: String, val action: String, val actionA11y: String, val icon: ImageVector, val tone: Tone, val dismissible: Boolean = false) {
    enum class Tone { Info, Ok, Bad }

    companion object {
        /** [dismissedKey]: the version the user waved off ([ServerUpdateState.availableKey]); only the "available" banner can be. */
        fun of(state: ServerUpdateState, dismissedKey: String? = null): ServerUpdateBannerModel? {
            if (!state.bannerVisible) return null
            val doc = state.doc ?: return null
            return when (val v = state.view) {
                UpdateView.Idle -> null
                is UpdateView.Pending -> if (dismissedKey != null && dismissedKey == state.availableKey) null else ServerUpdateBannerModel(
                    ServerUpdateCopy.bannerAvailable(doc.latestVersion), "A new Tether release is ready for the server.${doc.currentVersion?.let { " It is on $it." }.orEmpty()}",
                    ServerUpdateCopy.BANNER_ACTION, ServerUpdateCopy.BANNER_ACTION_A11Y, TetherIcons.Download, Tone.Info, dismissible = true,
                )
                is UpdateView.Running -> ServerUpdateBannerModel(
                    "Updating the Tether server${v.version?.let { " to $it" }.orEmpty()}",
                    if (state.outage) (if (v.index == UpdatePhases.RESTARTING) ServerUpdateCopy.RESTARTING else ServerUpdateCopy.RECONNECTING)
                    else "${UpdatePhases.label(v.index)} · step ${v.index + 1} of ${v.count}",
                    ServerUpdateCopy.BANNER_VIEW, ServerUpdateCopy.BANNER_VIEW_A11Y, TetherIcons.RefreshCw, Tone.Info,
                )
                is UpdateView.Done -> ServerUpdateBannerModel(
                    ServerUpdateCopy.updated(v.version), ServerUpdateCopy.nowOn(doc.currentVersion ?: v.version),
                    ServerUpdateCopy.BANNER_VIEW, ServerUpdateCopy.BANNER_DONE_A11Y, TetherIcons.Check, Tone.Ok,
                )
                is UpdateView.Failed -> ServerUpdateBannerModel(
                    ServerUpdateCopy.bannerFailed(v.title), v.line, ServerUpdateCopy.BANNER_VIEW, ServerUpdateCopy.BANNER_DONE_A11Y, TetherIcons.TriangleAlert, Tone.Bad,
                )
            }
        }
    }
}

/**
 * The app-level notice for the Tether server update: a release is ready, or a run is going, done or failed. Icon + title + body +
 * a 44 dp key (never colour alone), announced politely. A release ready: the key opens the version window (the web's badge opens
 * its window), whose Update key starts the run. A run going, done or failed: the key opens Settings on the update.
 */
@Composable
fun ServerUpdateBanner(
    state: ServerUpdateState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    dismissedKey: String? = null,
    /** Hides the "available" banner for the version on offer; the other states have no such control. */
    onDismiss: () -> Unit = {},
    /** The version window's Update key. */
    onStart: () -> Unit = {},
) {
    var window by remember { mutableStateOf(false) }
    if (window) ServerVersionWindow(state, onStart = onStart, onDismiss = { window = false })
    val m = ServerUpdateBannerModel.of(state, dismissedKey) ?: return
    val t = LocalTetherTokens.current
    val edge = when (m.tone) {
        ServerUpdateBannerModel.Tone.Info -> t.accent
        ServerUpdateBannerModel.Tone.Ok -> t.accent
        ServerUpdateBannerModel.Tone.Bad -> t.danger
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(t.graphite, RoundedCornerShape(TetherDimens.radiusSm))
            .border(1.dp, edge, RoundedCornerShape(TetherDimens.radiusSm))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(ServerUpdateBannerTags.Banner)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(m.icon, contentDescription = null, tint = edge, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, color = t.white, fontFamily = Manrope, fontWeight = TetherWeights.heading, fontSize = 13.1.sp)
            Text(m.body, color = t.muted, fontFamily = Manrope, fontWeight = TetherWeights.body, fontSize = 12.5.sp)
        }
        TetherKey(
            onClick = { if (state.view is UpdateView.Pending) window = true else onOpen() },
            modifier = Modifier.testTag(ServerUpdateBannerTags.Action).semantics { contentDescription = m.actionA11y },
            classes = KeyClasses.ButtonPrimary,
            label = m.action,
            minHeight = TetherDimens.touchTargetDp,
        )
        if (m.dismissible) {
            Box(
                Modifier
                    .size(TetherDimens.touchTargetDp)
                    .clickable(role = Role.Button, onClickLabel = ServerUpdateCopy.BANNER_DISMISS_A11Y, onClick = onDismiss)
                    .testTag(ServerUpdateBannerTags.Dismiss)
                    .semantics { contentDescription = ServerUpdateCopy.BANNER_DISMISS_A11Y },
                contentAlignment = Alignment.Center,
            ) {
                Icon(TetherIcons.X, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
            }
        }
    }
}
