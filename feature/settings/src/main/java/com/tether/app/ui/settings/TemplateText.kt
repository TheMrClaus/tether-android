package com.tether.app.ui.settings

import androidx.compose.ui.text.AnnotatedString

/**
 * Appends a whole translated [template], drawing each `{name}` with its entry in [slots] (a styled or
 * escaped part). A `{name}` with no entry stays as written.
 */
internal fun AnnotatedString.Builder.appendSlots(template: String, vararg slots: Pair<String, AnnotatedString.Builder.() -> Unit>) {
    var end = 0
    Regex("\\{(\\w+)\\}").findAll(template).forEach { match ->
        val draw = slots.firstOrNull { it.first == match.groupValues[1] }?.second ?: return@forEach
        append(template.substring(end, match.range.first))
        draw()
        end = match.range.last + 1
    }
    append(template.substring(end))
}
