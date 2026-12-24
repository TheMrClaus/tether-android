package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsObj

/*
 * v194: the extension-prompt wiring of the chat screen, kept OUT of ChatScreen's body: that composable is at the limit of the
 * compiler's data-flow analysis, so add no local, effect or condition there (as in BackgroundWorkHost.kt).
 */

/** The open session's prompts, and the "Review request" left for the transcript. */
@Immutable
internal class SessionPromptWiring(val list: List<SessionPromptView>, val transcriptReview: String?)

@Composable
internal fun rememberSessionPrompts(session: AgentSession?, composerTree: JsObj?, cardStates: CardStateStore, reviewFocus: String?): SessionPromptWiring {
    val list = remember(composerTree, session?.id) { session?.let { sessionPrompts(composerTree, it.id) }.orEmpty() }
    // A closed prompt's typed text goes. Only a projection that is there says which prompts are open.
    LaunchedEffect(session?.id, list, composerTree == null) {
        val id = session?.id
        if (id != null && composerTree != null) cardStates.openDialogs(id, list.mapTo(HashSet()) { it.contentFp })
    }
    // A "Review request" for a prompt in the strip is landed by the strip, not by the transcript.
    return SessionPromptWiring(list, reviewFocus?.takeIf { id -> list.none { it.requestId == id } })
}

/** The prompt strip above [composer]; the strip shrinks before the composer is pushed out. */
@Composable
internal fun ExtensionPromptHost(
    prompts: SessionPromptWiring,
    consent: ConsentActions,
    reviewFocus: String?,
    onReviewShown: () -> Unit,
    composer: @Composable () -> Unit,
) {
    Column {
        ExtensionPromptStrip(prompts.list, consent, reviewFocus, onReviewShown, Modifier.weight(1f, fill = false))
        composer()
    }
}
