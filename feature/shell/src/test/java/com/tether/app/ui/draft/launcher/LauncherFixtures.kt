package com.tether.app.ui.draft.launcher

import com.tether.app.client.ControlOption
import com.tether.app.client.DraftApprovals
import com.tether.app.client.DraftModes
import com.tether.app.client.DraftSessionOptions
import com.tether.app.client.PERMISSION_ARIA
import com.tether.app.client.AutoToggle
import com.tether.app.client.AUTO_HINT
import com.tether.app.client.SelectControl

/** Fixtures of the W10d-A P4 parts: plain model values, no server. */
object LauncherFixtures {
    private val LEVELS = listOf("Default" to "", "Off" to "off", "Low" to "low", "Medium" to "medium", "High" to "high", "XHigh" to "xhigh", "Max" to "max", "Ultra code" to "ultra")

    /** An Effort select with the first [count] levels of the real list shape; [value] is the one in force. */
    fun effort(count: Int, value: String = "high"): SelectControl {
        val rows = when (count) {
            4 -> listOf("Default" to "", "Low" to "low", "Medium" to "medium", "High" to "high")
            6 -> listOf("Default" to "", "Low" to "low", "Medium" to "medium", "High" to "high", "XHigh" to "xhigh", "Max" to "max")
            else -> LEVELS
        }
        return SelectControl(value, rows.map { (label, v) -> ControlOption(v, label) })
    }

    private fun mode(provider: String, value: String): Pair<SelectControl, Boolean> {
        val rows = checkNotNull(DraftModes.options(provider))
        val shown = DraftModes.display(provider, value)
        return SelectControl(shown, rows.map { ControlOption(it.value, it.label, it.hint, danger = it.danger) }) to (rows.firstOrNull { it.value == shown }?.danger == true)
    }

    fun claude(modeValue: String = "default"): DraftSessionOptions {
        val (m, danger) = mode("claude", modeValue)
        return DraftSessionOptions("claude", effort(8), m, PERMISSION_ARIA, danger, null)
    }

    fun opencode(autoOn: Boolean = false): DraftSessionOptions {
        val (m, _) = mode("opencode", if (autoOn) "bypassPermissions" else "default")
        return DraftSessionOptions("opencode", null, m, PERMISSION_ARIA, false, AutoToggle(autoOn, AUTO_HINT))
    }

    fun reasonix(): DraftSessionOptions =
        DraftSessionOptions("reasonix", null, null, PERMISSION_ARIA, false, null, approvals = DraftApprovals.of("reasonix", "ask"))

    fun gemini(): DraftSessionOptions = DraftSessionOptions("gemini", null, null, PERMISSION_ARIA, false, null)
}
