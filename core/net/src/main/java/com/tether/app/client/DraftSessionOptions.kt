package com.tether.app.client

import com.tether.app.protocol.helpers.CodexModePresets
import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.helpers.get
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr

/**
 * ta-xki (T8.1 slice 4): the new-session draft's Effort and Mode, as components/draft-composer.tsx
 * (887c222 ~113-160, ~373-431) derives them from the draft form and the picked catalog row. Pure.
 *
 * - **Effort** lists the selected model's reasoning-effort variants (the model whose value is the
 *   form's, else the CLI-default row, else the first), and is shown only when there is at least one
 *   (issue #44). An untouched effort ("" = the engine's default) reads "Default".
 * - **Mode** is per provider: Claude's four permission modes (Auto = `bypassPermissions`, the danger
 *   row), Codex's three presets ([CodexModePresets.CODEX_MODE_OPTIONS]), opencode's Build / Plan with
 *   the standalone Auto chip beside them (issue #48: Build + `approvalPolicy: never`); every other
 *   provider has no Mode row. Elevated modes are ordinary choices (owner 2026-10-02): nothing here asks
 *   for a confirmation.
 *
 * Labels the server supplies (the variants) are drawn by the label rule ([LabelText]); the mode rows
 * are the web's own constants.
 */
data class DraftSessionOptions(
    /** The picked row's engine ("" while no row is picked). */
    val provider: String,
    /** The Effort select, or null when it is absent (another provider with no variant) or known-none ([effortNoneHint]). */
    val effort: SelectControl?,
    /** The Mode select, or null for a provider with no Mode row (or no row picked). */
    val mode: SelectControl?,
    /** The Mode select's accessible name: "Permission mode" (Claude, opencode) or "Codex mode". */
    val modeAriaLabel: String,
    /** The selected mode row is the danger one (Claude Auto, Codex Full access): the `is-danger` trigger. */
    val modeDanger: Boolean,
    /** opencode's standalone Auto chip (issue #48), or null where Auto is a Mode row or not offered. */
    val auto: AutoToggle?,
    /** #292 (owner ruling D2): the hint of the present-but-disabled Effort row of a Claude model KNOWN to have no effort; null otherwise. */
    val effortNoneHint: String? = null,
    /** Reasonix's Approvals (Ask / Auto / YOLO), or null for every other provider (and a handover, whose successor inherits the source's). */
    val approvals: ApprovalsControl? = null,
) {
    /** draft-composer.tsx `hasOtherSettings` minus Model: the phone's settings chip is drawn. */
    val hasSettings: Boolean get() = effort != null || effortNoneHint != null || mode != null || approvals != null

    /**
     * The elevated posture in force, in words, for the phone's settings chip (app addition: the web
     * says it only for opencode's Auto toggle): "Auto" for Claude Auto or opencode Auto, the row's own
     * label for another danger row (Codex "Full access"); null for an ordinary mode.
     */
    val elevatedLabel: String?
        get() = when {
            auto?.on == true -> AUTO_LABEL
            modeDanger -> mode?.current?.label
            approvals?.danger == true -> approvals.word
            else -> null
        }

    companion object {
        val None = DraftSessionOptions("", null, null, PERMISSION_ARIA, false, null)
    }
}

/** draft-composer.tsx's mode vocabulary per provider, and the pure rules over it. */
object DraftModes {

    /** lib/protocol.ts PERMISSION_MODE_OPTIONS (887c222 ~956-961): Claude's Mode rows. */
    val CLAUDE: List<ModeChoice> get() = ModeVocabulary.PERMISSION

    /** lib/protocol.ts OPENCODE_MODE_OPTIONS (887c222 ~990-993): opencode's static Build / Plan rows. */
    val OPENCODE: List<ModeChoice> get() = ModeVocabulary.OPENCODE

    /** lib/codex-mode-presets.mjs CODEX_MODE_OPTIONS: the three presets as Mode rows. */
    val CODEX: List<ModeChoice> get() = CodexModePresets.CODEX_MODE_OPTIONS.map { o ->
        ModeChoice(
            value = (o["value"] as JsStr).value,
            label = (o["label"] as JsStr).value,
            hint = (o["hint"] as JsStr).value,
            danger = o["danger"] == JsBool.TRUE,
        )
    }

    /** draft-composer.tsx `modeOptions`: null for every provider without a Mode row. */
    fun options(provider: String, acpModes: Boolean = false): List<ModeChoice>? = when (provider) {
        // W131: a custom ACP agent's Manual / Auto, on a server that takes it.
        AcpModes.PROVIDER -> if (acpModes) AcpModes.OPTIONS else null
        "claude" -> CLAUDE
        "codex" -> CODEX
        "opencode" -> OPENCODE
        // composer-controls.tsx modeOptionsFor: agy's modes plus Auto, in the draft too.
        "antigravity" -> ModeVocabulary.ANTIGRAVITY
        else -> null
    }

    /** draft-composer.tsx `supportsAuto && !autoIsModeRow`: only opencode keeps the standalone chip. */
    fun hasAutoChip(provider: String): Boolean = provider == "opencode"

    /**
     * draft-composer.tsx `modeDisplay`: opencode's Auto shows its Mode select on Build ("default"),
     * since Auto is its own chip there. App addition: opencode's untouched "" (Build on the wire) shows
     * as Build too, where the web's select draws an empty pill.
     */
    fun display(provider: String, mode: String): String = when {
        hasAutoChip(provider) && (mode == ModeVocabulary.AUTO || mode.isEmpty()) -> "default"
        else -> mode
    }
}

/** ta-xki: the options model, from the draft's state (the entries it lists and its form). */
object DraftSessionOptionsModel {

    fun of(state: DraftComposerState): DraftSessionOptions {
        val key = (state.form["key"] as? JsStr)?.value.orEmpty()
        val entry = state.entries.firstOrNull { it.key == key } ?: return DraftSessionOptions.None
        // draft-composer.tsx:530: the Approvals row is drawn in handover mode too (seeded from the source, HandoverDraftForm.seedFromSource).
        val base = of(entry, state.form)
        // W34 (df:869-896): Codex "Current (custom)" is the FIRST, selected Mode row while the source's triple matches no preset.
        val current = (state.handover?.codexCurrentOption ?: state.proposalCodexCurrent?.let(HandoverDraftForm::codexCurrentOption))?.takeIf { entry.provider == "codex" } ?: return base
        val mode = base.mode ?: return base
        val row = ControlOption(current.value, current.label, current.hint, danger = current.danger)
        val withCurrent = mode.copy(options = listOf(row) + mode.options.filter { it.value != current.value })
        return base.copy(
            mode = withCurrent,
            modeDanger = base.modeDanger || (mode.value == current.value && current.danger),
        )
    }

    fun of(entry: ProviderCatalogEntry, form: JsObj): DraftSessionOptions {
        val provider = entry.provider
        val model = (form["model"] as? JsStr)?.value.orEmpty()
        val effort = (form["reasoningEffort"] as? JsStr)?.value.orEmpty()
        // draft-composer.tsx:153: the form's mode as it is (a value no row lists draws as itself).
        val mode = (form["mode"] as? JsStr)?.value.orEmpty()

        // lib/draft-form.ts draftEffortState + draft-composer.tsx:177-189 (#292, owner ruling D2): never hidden for a Claude model.
        val state = DraftForm.draftEffortState(provider, entry.toDraftEntry()["models"], model)
        // draft-composer.tsx:198 draftEffortOptions(effortState, form.reasoningEffort): Default first ("Default (<level>)" for a Codex
        // model naming its default), then the model's own levels; a gap keeps the remembered value below Default.
        val effortControl = when (state) {
            is DraftForm.EffortState.Levels, DraftForm.EffortState.Gap -> SelectControl(
                value = effort,
                options = DraftForm.draftEffortOptions(state, effort).map { o ->
                    // The Default row's label is the web's own text; a level keeps the phone's label rule.
                    ControlOption(o.value, if (o.value.isEmpty()) o.label else LabelText.label(o.label).ifEmpty { LabelText.visibleValue(o.value) })
                },
            )
            DraftForm.EffortState.None, DraftForm.EffortState.Absent -> null
        }
        val noneHint = if (state == DraftForm.EffortState.None) DraftForm.EFFORT_NONE_HINT else null

        val rows = DraftModes.options(provider, entry.acpModes)
        val shown = DraftModes.display(provider, mode)
        val modeControl = rows?.let { choices ->
            SelectControl(value = shown, options = choices.map { ControlOption(it.value, it.label, it.hint, danger = it.danger) })
        }
        val current = rows?.firstOrNull { it.value == shown }
        val auto = if (DraftModes.hasAutoChip(provider)) AutoToggle(on = mode == ModeVocabulary.AUTO, hint = AUTO_HINT) else null
        return DraftSessionOptions(
            provider = provider,
            effort = effortControl,
            effortNoneHint = noneHint,
            mode = modeControl,
            modeAriaLabel = if (provider == "codex") CODEX_ARIA else PERMISSION_ARIA,
            modeDanger = current?.danger == true,
            auto = auto,
            approvals = DraftApprovals.of(provider, (form["toolApproval"] as? JsStr)?.value),
        )
    }

    /**
     * draft-composer.tsx:119-125 effortVariants: the variants of the model whose value is [model],
     * else the CLI-default row ("" or "default"), else the first row; none when that row lists none.
     * Every variant as the catalog sends it. (The control itself follows [DraftForm.draftEffortState], #292.)
     */
    fun offeredEfforts(entry: ProviderCatalogEntry, model: String): List<com.tether.app.protocol.ModelVariantOption> {
        val models = entry.models
        val row = models.firstOrNull { it.value == model }
            ?: models.firstOrNull { it.value == "" || it.value == "default" }
            ?: models.firstOrNull()
        return row?.variants.orEmpty()
    }
}

/** issue #48's chip: "Auto" (draft-composer.tsx). */
val AUTO_LABEL: String get() = tr("Auto")

/** session-settings-sheet.tsx's default Auto row hint. */
val AUTO_HINT: String get() = tr("Runs tools without asking.")

/** draft-composer.tsx Mode select `ariaLabel`. */
val PERMISSION_ARIA: String get() = tr("Permission mode")
val CODEX_ARIA: String get() = tr("Codex mode")
