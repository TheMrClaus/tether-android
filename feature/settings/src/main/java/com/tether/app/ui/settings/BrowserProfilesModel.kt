package com.tether.app.ui.settings

import com.tether.app.client.BrowserProfilesReply
import com.tether.app.protocol.BrowserProfileInfo
import com.tether.app.protocol.i18n.tr

/** Settings > Browser > Profiles: the words and the pure checks (components/browser-profiles-settings.tsx, lib/browser-profiles-ui.ts). */
object BrowserProfilesCopy {
    val TITLE: String get() = tr("Profiles")
    val CAPTION: String get() = tr("Named browser profiles keep logins and cookies between sessions. Each session picks one in its browser pane.")
    val EMPTY: String get() = tr("Profiles keep a browser login between sessions. Until you create one, every session uses a throwaway profile that is erased when its browser closes.")
    val TRY_AGAIN: String get() = tr("Try again")
    val RENAME: String get() = tr("Rename")
    val DELETE: String get() = tr("Delete")
    val SAVE: String get() = tr("Save")
    val CANCEL: String get() = tr("Cancel")
    val DELETE_PROFILE: String get() = tr("Delete profile")
    val KEEP_IT: String get() = tr("Keep it")
    val NEW_PROFILE: String get() = tr("New profile")
    val NAME_PLACEHOLDER: String get() = tr("Profile name")
    val NEW_NAME_LABEL: String get() = tr("New profile name")
    val CREATE: String get() = tr("Create profile")
    const val NAME_LIMIT = 60

    fun renameLabel(name: String) = tr("New name for {name}", "name" to name)
    fun deleteLabel(name: String) = tr("Delete {name}", "name" to name)
    fun use(profile: BrowserProfileInfo) = if (profile.heldBy != null) tr("In use by {heldBy}", "heldBy" to profile.heldBy) else tr("Not in use")
    fun deleteConfirm(name: String) = tr("Delete \"{name}\"? The logins and cookies stored in this profile are removed and cannot be recovered.", "name" to name)

    /** The client-side name check shared by create and rename; the server stays the judge. */
    fun nameProblem(raw: String): String? {
        val name = raw.trim()
        if (name.isEmpty()) return tr("Give the profile a name.")
        if (name.length > NAME_LIMIT) return tr("Use {NAME_LIMIT} characters or fewer.", "NAME_LIMIT" to NAME_LIMIT)
        return null
    }

    /** The sentence under a refused action: the server's own, else a plain fallback by code. */
    fun errorText(reply: BrowserProfilesReply): String {
        reply.error?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return when (reply.code) {
            "bad_name" -> tr("That name cannot be used.")
            "name_taken" -> tr("A profile with that name already exists.")
            "limit" -> tr("There are too many profiles. Delete one first.")
            "no_such_profile" -> tr("That profile no longer exists.")
            "PROFILE_IN_USE" -> tr("A session is using that profile. Close its browser or pick another profile there first.")
            "grade_refused" -> tr("Only the owner can change profiles.")
            else -> tr("The profile change did not go through.")
        }
    }
}
