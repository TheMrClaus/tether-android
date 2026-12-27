package com.tether.app

import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import com.tether.app.protocol.i18n.I18n
import com.tether.app.push.PushChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLanguageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val english = Configuration().apply { setLocales(LocaleList.forLanguageTags("en-US")) }

    @Test
    fun onlyAChangeOfLanguageRefreshesWhatTheSystemHolds() = I18n.use(I18n.PT_BR) {
        var refreshed = 0
        AppLanguage.follow(context, english) { refreshed++ }
        AppLanguage.follow(context, english) { refreshed++ }
        assertEquals(1, refreshed)
        assertEquals("en", I18n.current)
    }

    @Test
    fun aChangeCreatesTheChannelsAgain() = I18n.use(I18n.PT_BR) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel(PushChannels.APPROVAL)
        assertNull(manager.getNotificationChannel(PushChannels.APPROVAL))
        AppLanguage.follow(context, english)
        assertNotNull(manager.getNotificationChannel(PushChannels.APPROVAL))
    }

    /** A phone's languages -> the app's code tables and the XML values the system reads. */
    private fun startsIn(tags: String, language: String, channel: String) = I18n.use(I18n.ENGLISH) {
        val phone = Configuration(context.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tags)) }
        AppLanguage.follow(context, phone) {}
        assertEquals(tags, language, I18n.current)
        assertEquals(tags, channel, context.createConfigurationContext(phone).getString(R.string.push_channel_turn_done_name))
    }

    @Test
    fun aBrazilianPhoneStartsInPortuguese() = startsIn("pt-BR", "pt-BR", "Turno concluído")

    @Test
    fun aPortuguesePhoneFromPortugalStartsInPortuguese() = startsIn("pt-PT", "pt-BR", "Turno concluído")

    @Test
    fun anyOtherLanguageStartsInEnglish() {
        startsIn("en-US", "en", "Turn done")
        startsIn("de-DE", "en", "Turn done")
        startsIn("es-ES", "en", "Turn done")
    }
}
