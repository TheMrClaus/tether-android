package com.tether.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import com.tether.app.client.TetherClient
import com.tether.app.ui.chat.SignedOutNotices
import com.tether.app.ui.chat.SignedOutRow
import com.tether.app.ui.settings.RuntimeDeskRoute
import com.tether.app.ui.settings.rememberChatSignIn

/** W149: the chat's signed-out notice is Settings' sign-in; the chat module does not see Settings. */
@Composable
internal fun rememberSignedOutNotices(client: TetherClient, onOpenAccount: (RuntimeDeskRoute) -> Unit): SignedOutNotices {
    val signIn = rememberChatSignIn(client)
    val open by rememberUpdatedState(onOpenAccount)
    return remember(signIn) {
        object : SignedOutNotices {
            override fun shows(row: SignedOutRow) = signIn.shows(row.sessionId, row.auth, row.lastTurnId)

            @Composable
            override fun Notice(row: SignedOutRow) = signIn.Notice(row.sessionId, row.auth, row.lastTurnId) { open(it) }
        }
    }
}
