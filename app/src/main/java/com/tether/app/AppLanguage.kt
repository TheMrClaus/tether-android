package com.tether.app

import android.content.Context
import android.content.res.Configuration
import com.tether.app.protocol.i18n.I18n
import com.tether.app.push.PushChannels
import com.tether.app.push.PushController

/** Keeps [I18n] on the configuration's language, and what the system holds in that language with it. */
object AppLanguage {
    /**
     * Follows [configuration]'s languages. On a change (only then) the notification channels are
     * named again and the push registration is sent with the new `locale`.
     */
    fun follow(
        context: Context,
        configuration: Configuration,
        onChanged: (Context) -> Unit = ::refreshSystemText,
    ) {
        if (I18n.follow(configuration.locales.toLanguageTags())) onChanged(context)
    }

    private fun refreshSystemText(context: Context) {
        PushChannels.ensure(context)
        PushController.handleLanguageChanged()
    }
}
