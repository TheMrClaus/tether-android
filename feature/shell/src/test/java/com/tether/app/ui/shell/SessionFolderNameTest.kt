package com.tether.app.ui.shell

import com.tether.app.protocol.ServerMessage
import com.tether.app.ui.prefs.TetherPreferences
import com.tether.app.ui.sessionWorkspaceName
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** tth-v1jc: the folder name at the top of an open chat. */
class SessionFolderNameTest {
    private fun name(cwd: String, vararg pinned: String, isolated: Boolean = false, picked: String? = null): String {
        val settings = ServerMessage.ServerSettings(JsonObject(mapOf("pinnedWorkspaces" to JsonArray(pinned.map(::JsonPrimitive)))), emptyMap(), false, emptyList(), JsonObject(emptyMap()))
        return sessionWorkspaceName(cwd, isolated, picked, settings, TetherPreferences.Default, "/x")
    }

    @Test fun aFolderInsideAListedOneIsNamedByItself() {
        assertEquals("project-a", name("/x/ws/project-a", "/x/ws"))
        assertEquals("project-a", name("/x/ws/project-a", picked = "/x/ws"))
    }

    @Test fun aListedFolderKeepsItsName() = assertEquals("ws", name("/x/ws", "/x/ws"))

    @Test fun nestedListedFoldersDoNotChangeTheName() {
        assertEquals("lib", name("/x/ws/project-a/lib", "/x/ws", "/x/ws/project-a"))
        assertEquals("project-a", name("/x/ws/project-a", "/x/ws", "/x/ws/project-a"))
    }

    @Test fun aFolderOutsideEveryListedOneIsNamedByItself() = assertEquals("scratch", name("/tmp/scratch", "/x/ws"))

    @Test fun anIsolatedWorktreeSessionKeepsTheListedFoldersName() {
        assertEquals("ws", name("/x/ws/project-a", "/x/ws", isolated = true))
        assertEquals("project-a", name("/x/ws/project-a", "/x/ws", "/x/ws/project-a", isolated = true))
        assertEquals("scratch", name("/tmp/scratch", "/x/ws", isolated = true))
    }

    @Test fun aTrailingSlashIsNotPartOfTheName() {
        assertEquals("project-a", name("/x/ws/project-a/", "/x/ws"))
        assertEquals("ws", name("/x/ws/", "/x/ws"))
    }
}
