package com.tether.app.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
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
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(SAVE_STRIP_TAG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SaveText(save, t.muted, Modifier.weight(1f))
            TetherKey(onClick = { saves.cancel(save.id) }, label = tr("Cancel"), classes = KeyClasses.ButtonSecondary)
        }
        save.percent?.let { percent ->
            LinearProgressIndicator(
                progress = { percent.coerceIn(0, 100) / 100f },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = t.accent,
                trackColor = t.accentWash,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

/**
 * The saving line on one line: the file name gives way in its middle (the extension stays) so the percent is
 * never cut. Where even the shortest name does not fit (very large text) the line wraps instead.
 */
@Composable
private fun SaveText(save: RunningSave, color: Color, modifier: Modifier) {
    val style = LocalTextStyle.current
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val name = LocalNames.safe(save.name)
        val width = constraints.maxWidth
        fun line(keep: Int) = saveLine(save, shortenedName(name, keep))
        fun fits(keep: Int) = measurer.measure(line(keep), style, constraints = Constraints(maxWidth = width)).lineCount <= 1
        var keep = name.length
        if (!fits(keep)) {
            var low = 0
            var high = name.length - 1
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (fits(mid)) low = mid else high = mid - 1
            }
            keep = low
        }
        val full = saveLine(save)
        val shown = line(keep)
        // A screen reader still hears the whole name.
        Text(shown, if (shown == full) Modifier else Modifier.semantics { contentDescription = full }, color = color)
    }
}

/** [name] with only [keep] characters of its stem left, taken from both ends around "…"; the extension stays. */
internal fun shortenedName(name: String, keep: Int): String {
    val dot = name.lastIndexOf('.')
    val extension = if (dot > 0 && name.length - dot <= MAX_EXTENSION) name.substring(dot) else ""
    val stem = name.dropLast(extension.length)
    if (keep >= stem.length) return name
    val end = keep.coerceAtLeast(0) / 3
    var head = stem.take(keep.coerceAtLeast(0) - end)
    var tail = stem.takeLast(end)
    // Never half of a character outside the BMP.
    if (head.isNotEmpty() && head.last().isHighSurrogate()) head = head.dropLast(1)
    if (tail.isNotEmpty() && tail.first().isLowSurrogate()) tail = tail.drop(1)
    return "$head…$tail$extension"
}

private const val MAX_EXTENSION = 10

internal fun saveLine(save: RunningSave, name: String = LocalNames.safe(save.name)): String {
    return save.percent?.let { tr("Saving “{name}”… {percent} %", "name" to name, "percent" to it) }
        ?: tr("Saving “{name}”…", "name" to name)
}
