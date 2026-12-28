package com.tether.app.ui.scheduled

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/** The counted and composed sentences of the schedules view. */
internal object ScheduledPhrases {
    fun completed(n: Int): String = trn(n, "{n} completed", "{n} completed")

    /** The status pill's word for the server's status code; an unknown code is drawn as it came. */
    fun statusLabel(word: String): String = when (word) {
        "Running" -> tr("Running", ctx = "state")
        "active" -> tr("Active", ctx = "schedule")
        "paused" -> tr("Paused", ctx = "schedule")
        "completed" -> tr("Completed", ctx = "schedule")
        else -> word
    }

    private val SLOT = Regex("\\{(file|ref)\\}")

    /**
     * The consent sentence as consentSentence takes it: plain and monospace parts in turn. The whole
     * sentence is one template, so a translation may order {file} and {ref} as it needs.
     */
    fun setupConsent(ref: String): Array<String> {
        val sentence = tr(
            "Its committed {file} on {ref} declares setup that runs outside the agent's sandbox. Approving saves these exact commands " +
                "with the schedule; a run whose setup differs runs none. The files they run come from the branch as it is at each run. " +
                "Teardown is not approved here: it is asked for when a run's session is ended.",
        )
        val parts = ArrayList<String>()
        var from = 0
        for (match in SLOT.findAll(sentence)) {
            parts += sentence.substring(from, match.range.first)
            parts += if (match.groupValues[1] == "file") "tether.json" else ref
            from = match.range.last + 1
        }
        parts += sentence.substring(from)
        return parts.toTypedArray()
    }
}
