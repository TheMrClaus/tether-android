package com.tether.app.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdatePhases
import com.tether.app.client.UpdateView
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens

/**
 * The Menu's update entry (components/update-badge.tsx `UpdateUi`, topbar.tsx `versionMenuLink`): the server's version row,
 * a red dot on the Menu button and a circle on the row while an update is waiting. There is no banner on the web.
 */
data class TopbarUpdate(
    /** The server's version as the row prints it (`BUILD_VERSION.text`). */
    val version: String,
    /** An update is on offer, running, done or failed (web `visible`): the dot and the circle. */
    val visible: Boolean,
    val tone: Tone,
    /** The row's hint: "Update available" while one is waiting, else "Version details". */
    val hint: String,
    /** The row's accessible name (web `versionLabel`). */
    val label: String,
    /** The words the Menu button's name ends with while visible (web `menuNote`). */
    val menuNote: String,
    /** The ring's fill while running (web `ringPct`). */
    val ringPct: Int,
) {
    enum class Tone { Pending, Running, Done }

    companion object {
        /** Null when the server's version is not known (the web shows the row only with a `BUILD_VERSION`). */
        fun of(state: ServerUpdateState): TopbarUpdate? {
            val version = state.doc?.currentVersion ?: return null
            val view = state.view
            // Whenever the web shows them (update-badge.tsx:70 `view.kind !== "idle"`): refused, ahead and not-a-service pending updates included.
            val visible = view !is UpdateView.Idle
            val tone = when (view) {
                is UpdateView.Running -> Tone.Running
                is UpdateView.Done -> Tone.Done
                else -> Tone.Pending
            }
            val name = when (view) {
                is UpdateView.Running -> tr("Update running: {label}, step {index} of {count}. Show progress", "label" to UpdatePhases.label(view.index), "index" to (view.index + 1), "count" to view.count)
                is UpdateView.Done -> view.version?.let { tr("Updated to {version}. Reload to finish", "version" to it) } ?: tr("Updated to the new version. Reload to finish")
                is UpdateView.Failed -> tr("Update failed. Show details")
                else -> state.doc?.latestVersion?.let { tr("Update available: {value}. Show what's changed", "value" to it) } ?: tr("Update available. Show what's changed")
            }
            val note = when (view) {
                is UpdateView.Running -> tr("update running")
                is UpdateView.Done -> tr("updated, reload to finish")
                is UpdateView.Failed -> tr("update failed")
                else -> tr("update available")
            }
            // Each hint is its own text: a translation need not be its note with a capital.
            val hint = when (view) {
                is UpdateView.Idle -> tr("Version details")
                is UpdateView.Running -> tr("Update running")
                is UpdateView.Done -> tr("Updated, reload to finish")
                is UpdateView.Failed -> tr("Update failed")
                else -> tr("Update available")
            }
            val pct = if (view is UpdateView.Running) maxOf(8, Math.round(view.index.toFloat() / view.count * 100)) else 0
            return TopbarUpdate(
                version = version,
                visible = visible,
                tone = tone,
                hint = hint,
                label = if (visible) "Tether $version. $name" else tr("Tether {version}. Version details", "version" to version),
                menuNote = note,
                ringPct = pct,
            )
        }
    }
}

/** `--update` / `--update-ink` (app/tokens.css:76-78,127-129): the red of an update waiting. */
@Composable
fun updateRed(): Color = if (LocalTetherTokens.current.skin.isDark) Color(0xFFF04438) else Color(0xFFD92D20)

/** `.circle` (update-badge.module.css:45-61): 1.125rem, red with an up arrow; accent with a reload glyph when done; a ring while running. */
@Composable
fun UpdateCircle(tone: TopbarUpdate.Tone, ringPct: Int, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    when (tone) {
        TopbarUpdate.Tone.Running -> androidx.compose.foundation.Canvas(modifier.size(18.dp)) {
            val stroke = 2.5f * (size.width / 20f)
            val d = size.width * 0.8f
            val tl = androidx.compose.ui.geometry.Offset((size.width - d) / 2f, (size.height - d) / 2f)
            drawArc(t.lineStrong, 0f, 360f, false, tl, androidx.compose.ui.geometry.Size(d, d), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawArc(t.accent, -90f, 360f * ringPct / 100f, false, tl, androidx.compose.ui.geometry.Size(d, d), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        TopbarUpdate.Tone.Done -> Box(modifier.size(18.dp).background(t.accent, CircleShape), Alignment.Center) {
            Icon(TetherIcons.RotateCw, null, tint = t.accentInk, modifier = Modifier.size(12.dp))
        }
        TopbarUpdate.Tone.Pending -> Box(modifier.size(18.dp).background(updateRed(), CircleShape), Alignment.Center) {
            Icon(TetherIcons.ArrowUp, null, tint = Color.White, modifier = Modifier.size(12.dp))
        }
    }
}
