package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** D3-27: the line a mention names reaches the viewer (web lib/file-mentions.ts 75-82). */
class FileLinkTargetTest {
    private fun suffix(token: String) = FileLinks.lineSuffix(token)

    @Test fun everySuffixFormGivesLineColumnAndEnd() {
        assertEquals(Triple(12, null, null), suffix("/a/b.kt:12"))
        assertEquals(Triple(12, 3, null), suffix("/a/b.kt:12:3"))
        assertEquals(Triple(12, null, 14), suffix("/a/b.kt:12-14"))
        assertEquals(Triple(10, null, null), suffix("/a/b.kt#L10"))
        assertEquals(Triple(10, 2, null), suffix("/a/b.kt#L10C2"))
        assertEquals(Triple(10, null, 20), suffix("/a/b.kt#L10-L20"))
        assertEquals(Triple(null, null, null), suffix("/a/b.kt"))
    }

    @Test fun aDetectedMentionCarriesItsLine() {
        val found = FileLinks.detect("see /w/p/src/a.ts:12-14 now", FileLinkSource.Text, "/w/p").single()
        assertEquals("/w/p/src/a.ts", found.path)
        assertEquals(12, found.line)
        assertEquals(14, found.lineEnd)
        assertEquals(null, found.col)
    }

    @Test fun aTapOnAPlainHostStillOpensThePath() {
        val opened = mutableListOf<String>()
        val host = WorkspaceFileLinks("/w/p") { opened += it }
        host.openTarget(FileTarget("/w/p/a.ts", 3))
        assertEquals(listOf("/w/p/a.ts"), opened)
    }
}
