package com.tether.app.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tether.app.protocol.model.AccountAuthState

/** W149: what the signed-out notice of one chat is drawn from. */
data class SignedOutRow(val sessionId: String, val auth: AccountAuthState?, val lastTurnId: String?)

/** W149: the notice of a chat whose program account is signed out. The shell gives it: the sign-in is Settings' own. */
interface SignedOutNotices {
    /** Whether the chat has the row. Reads snapshot state, so a change brings the row or takes it away. */
    fun shows(row: SignedOutRow): Boolean

    @Composable
    fun Notice(row: SignedOutRow)
}

val LocalSignedOutNotices = staticCompositionLocalOf<SignedOutNotices?> { null }
