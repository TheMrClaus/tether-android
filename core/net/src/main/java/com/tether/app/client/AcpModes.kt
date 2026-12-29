package com.tether.app.client

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession

/**
 * W131 (tth-3cso, web lib/acp-modes.ts): the Mode row of a custom ACP agent. Manual = every permission request is a card;
 * Auto = Tether answers them. Auto is held as the approval policy "never", NEVER read from the stored permissionMode (every
 * ACP chat from before this stores "bypassPermissions" and stays Manual). A server below [MIN_PROTOCOL] refuses the
 * policy, so there the row is hidden and the create frame is what it always was.
 */
object AcpModes {
    const val PROVIDER = "acp"
    const val MIN_PROTOCOL = 201
    const val AUTO = ModeVocabulary.AUTO
    const val MANUAL = "default"

    fun supported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= MIN_PROTOCOL

    fun value(session: AgentSession): String = if (session.approvalPolicy == "never") AUTO else MANUAL

    val OPTIONS: List<ModeChoice> get() = listOf(
        ModeChoice(MANUAL, tr("Manual"), tr("Asks you before each action the agent requests.")),
        ModeChoice(AUTO, tr("Auto"), tr("Allows every action the agent requests without asking. Questions still come to you."), danger = true),
    )
}
