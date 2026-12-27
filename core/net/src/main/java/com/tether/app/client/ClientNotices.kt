package com.tether.app.client

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

// The notices of [RealTetherClient] that count something: one whole sentence per case, pure so the English is pinned.

/** A server switch kept [count] unsent messages aside for [host]. */
internal fun setAsideNotice(count: Int, host: String): String = trn(
    count,
    "{n} unsent message was not sent to this server. It was kept for {host} and will only go there if you sign in to it again.",
    "{n} unsent messages were not sent to this server. They were kept for {host} and will only go there if you sign in to it again.",
    "host" to host,
)

internal fun unknownServerDiscardedNotice(count: Int): String = trn(
    count,
    "{n} unsent message was discarded: the server it was written for is not known.",
    "{n} unsent messages were discarded: the server they were written for is not known.",
)

internal fun unattributedNotice(count: Int, preview: String): String = trn(
    count,
    "{n} unsent message saved by an earlier version could not be matched to a server and was not sent. The first was: \"{preview}\"",
    "{n} unsent messages saved by an earlier version could not be matched to a server and were not sent. The first was: \"{preview}\"",
    "preview" to preview,
)

internal fun expiredNotice(count: Int, host: String, preview: String): String = trn(
    count,
    "{n} unsent message for {host} expired before you signed in there again and was dropped. The first was: \"{preview}\"",
    "{n} unsent messages for {host} expired before you signed in there again and were dropped. The first was: \"{preview}\"",
    "host" to host,
    "preview" to preview,
)

internal fun signOutDroppedNotice(count: Int): String = trn(
    count,
    "{n} unsent message was discarded when you signed out.",
    "{n} unsent messages were discarded when you signed out.",
)

/** The English says "message(s)" for every count. */
internal fun queueFullNotice(count: Int): String = trn(
    count,
    "{n} unsent message(s) were dropped — too many are waiting to send.",
    "{n} unsent message(s) were dropped — too many are waiting to send.",
)

/** A given-up message that carried [files] attachments (at least one). */
internal fun undeliveredWithFilesNotice(files: Int, preview: String): String = trn(
    files,
    "This message and its {n} attachment could not be delivered and were not sent: \"{preview}\"",
    "This message and its {n} attachments could not be delivered and were not sent: \"{preview}\"",
    "preview" to preview,
)

/** [count] given-up messages; a single one reads without a number. */
internal fun undeliveredNotice(count: Int, preview: String): String =
    if (count == 1) {
        tr("This message could not be delivered and was not sent: \"{preview}\"", "preview" to preview)
    } else {
        trn(
            count,
            "{n} message could not be delivered. The first was: \"{preview}\"",
            "{n} messages could not be delivered. The first was: \"{preview}\"",
            "preview" to preview,
        )
    }
