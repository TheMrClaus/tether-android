package com.tether.app.ui.settings

import android.app.LocaleManager
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.icons.TetherIcons

/** The language rows. [tags] is what the app sets as its own languages; empty follows the device. */
enum class LanguageChoice(val tags: String) {
    Device(""),
    English(I18n.ENGLISH),
    Portuguese(I18n.PT_BR),
    ;

    companion object {
        /** The row of the app's own language list, as the system holds it (its settings page too). */
        fun of(tags: String): LanguageChoice = when (tags.substringBefore(',').substringBefore('-')) {
            "en" -> English
            "pt" -> Portuguese
            else -> Device
        }
    }
}

/** Each language's name in that language: never translated. */
private fun endonym(tag: String): String = if (tag == I18n.PT_BR) "Português (Brasil)" else "English"

/**
 * The app's language, stored by the system (Android's per-app language), so no preference of our
 * own. Drawn only when there is more than one language to pick.
 */
@Composable
internal fun LanguageSection(narrow: Boolean, listed: List<String> = I18n.LISTED) {
    if (listed.size < 2) return
    val manager = LocalContext.current.getSystemService(LocaleManager::class.java) ?: return
    // Read back from the system; a change recreates the activity, which reads it again.
    var tags by remember { mutableStateOf(manager.applicationLocales.toLanguageTags()) }
    val selected = LanguageChoice.of(tags)
    val device = endonym(I18n.pick(manager.systemLocales.toLanguageTags(), listed))
    val choose = { choice: LanguageChoice ->
        tags = choice.tags
        manager.applicationLocales = LocaleList.forLanguageTags(choice.tags)
    }
    SettingsSection(tr("Language"), AnnotatedString(tr("The language the app is shown in.")), narrow) {
        val choices = LanguageChoice.entries
        SignInChoiceRows(choices.size, contentDescription = tr("Language")) { i ->
            val choice = choices[i]
            SignInChoiceSpec(
                tag = SettingsPanelTags.language(choice),
                icon = if (choice == LanguageChoice.Device) TetherIcons.Monitor else TetherIcons.Globe,
                label = if (choice == LanguageChoice.Device) tr("Follow this device") else endonym(choice.tags),
                hint = if (choice == LanguageChoice.Device) tr("Now: {language}", "language" to device) else "",
                selected = selected == choice,
                onClick = { choose(choice) },
                onSelectAt = { to -> choose(choices[to]) },
            )
        }
    }
}
