package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the client's counted notices and per-noun refusal lines. */
class ClientNoticesTest {
    private val counts = listOf(0, 1, 2, 1500)

    @Test fun countedNotices() {
        for (n in counts) {
            val one = n == 1
            val messages = if (one) "message" else "messages"
            val were = if (one) "was" else "were"
            assertEquals(
                "$n unsent $messages $were not sent to this server. ${if (one) "It was" else "They were"} kept for h and will only go there if you sign in to it again.",
                setAsideNotice(n, "h"),
            )
            assertEquals(
                "$n unsent $messages $were discarded: the server ${if (one) "it was" else "they were"} written for is not known.",
                unknownServerDiscardedNotice(n),
            )
            assertEquals(
                "$n unsent $messages saved by an earlier version could not be matched to a server and $were not sent. The first was: \"p\"",
                unattributedNotice(n, "p"),
            )
            assertEquals(
                "$n unsent $messages for h expired before you signed in there again and $were dropped. The first was: \"p\"",
                expiredNotice(n, "h", "p"),
            )
            assertEquals("$n unsent $messages $were discarded when you signed out.", signOutDroppedNotice(n))
            assertEquals("$n unsent message(s) were dropped — too many are waiting to send.", queueFullNotice(n))
            assertEquals(
                "This message and its $n ${if (one) "attachment" else "attachments"} could not be delivered and were not sent: \"p\"",
                undeliveredWithFilesNotice(n, "p"),
            )
            assertEquals(
                if (one) "This message could not be delivered and was not sent: \"p\"" else "$n messages could not be delivered. The first was: \"p\"",
                undeliveredNotice(n, "p"),
            )
        }
    }

    @Test fun refusalLinesPerNoun() {
        for (noun in listOf("decision", "answer")) {
            assertEquals("That question was already answered. Your answer was not sent.", ConsentRefusal.Answered.line(noun))
            assertEquals("This device has no running turn. Your $noun was not sent.", ConsentRefusal.NoTurn.line(noun))
            assertEquals("That request is no longer open here. Your $noun was not sent.", ConsentRefusal.NotOpen.line(noun))
            assertEquals("The request on screen is out of date. Your $noun was not sent. Check it and try again.", ConsentRefusal.Drift.line(noun))
            assertEquals("Your earlier $noun was already sent. This one was not sent.", ConsentRefusal.Decided.line(noun))
        }
    }
}
