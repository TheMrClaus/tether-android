package com.tether.app.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.theme.LocalTetherTokens

const val SAVE_STRIP_TAG = "file-save-progress"

/** "Saving “x”… 40 %" with Cancel, one line per save still running. */
@Composable
internal fun SaveStrip(saves: FileSaves) {
    val running by saves.running.collectAsState()
    running.forEach { save -> SaveRow(save, saves, Modifier.padding(horizontal = 16.dp)) }
}

@Composable
internal fun SaveRow(save: RunningSave, saves: FileSaves, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(SAVE_STRIP_TAG),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(saveLine(save), Modifier.weight(1f), color = t.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        TetherKey(onClick = { saves.cancel(save.id) }, label = tr("Cancel"), classes = KeyClasses.ButtonSecondary)
    }
}

internal fun saveLine(save: RunningSave): String {
    val name = LocalNames.safe(save.name)
    return save.percent?.let { tr("Saving “{name}”… {percent} %", "name" to name, "percent" to it) }
        ?: tr("Saving “{name}”…", "name" to name)
}
