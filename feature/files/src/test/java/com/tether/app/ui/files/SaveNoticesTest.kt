package com.tether.app.ui.files

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** W133: the end of a save is told when Tether is not on screen. */
@RunWith(RobolectricTestRunner::class)
class SaveNoticesTest {
    @Test fun aSaveLeavesANotificationSavedOrNotWithTheReason() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SaveNotification.post(context, FinishedSave(1, "clip.mp4", null))
        SaveNotification.post(context, FinishedSave(2, "take.mp4", "The server could not be reached."))
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
        fun words(key: String) = shown.map { it.extras.getCharSequence(key)?.toString() }.toSet()
        assertEquals(setOf("Saved to \u201Cclip.mp4\u201D.", "\u201Ctake.mp4\u201D was not saved."), words(Notification.EXTRA_TITLE))
        assertEquals(setOf(null, "The server could not be reached."), words(Notification.EXTRA_TEXT))
    }

    @Test fun theLineInTheAppSaysTheSame() {
        assertEquals("\u201Ctake.mp4\u201D was not saved. Gone.", saveOutcome(FinishedSave(1, "take.mp4", "Gone.")))
        assertEquals(FileSaves.NOTHING_SAVED, saveOutcome(FinishedSave(2, "", FileSaves.NOTHING_SAVED)))
    }
}
