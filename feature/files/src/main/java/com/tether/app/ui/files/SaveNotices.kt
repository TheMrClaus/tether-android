package com.tether.app.ui.files

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tether.app.protocol.i18n.tr

internal const val SAVE_CHANNEL = "file-saves"

internal fun ensureSaveChannel(context: Context): NotificationManager? {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return null
    manager.createNotificationChannel(NotificationChannel(SAVE_CHANNEL, tr("Saving files"), NotificationManager.IMPORTANCE_LOW))
    return manager
}

private fun saveTitle(done: FinishedSave): String {
    val name = LocalNames.safe(done.name)
    return when {
        done.failure == null -> tr("Saved to “{name}”.", "name" to name)
        done.name.isEmpty() -> done.failure
        else -> tr("“{name}” was not saved.", "name" to name)
    }
}

/** How a save ended, in one line: saved to NAME, or not saved and why. */
internal fun saveOutcome(done: FinishedSave): String =
    if (done.failure != null && done.name.isNotEmpty()) saveTitle(done) + " " + done.failure else saveTitle(done)

/** The notification a finished save leaves; a tap opens Tether. Refused notifications post nothing. */
internal object SaveNotification {
    /** Apart from the running job's own notification. */
    private const val TAG = "file-saved"

    // Without the permission the system drops it; the app's own line still says it.
    @SuppressLint("MissingPermission", "NotificationPermission")
    fun post(context: Context, done: FinishedSave) {
        val manager = ensureSaveChannel(context) ?: return
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val builder = Notification.Builder(context, SAVE_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(saveTitle(done))
            .setAutoCancel(true)
            .setContentIntent(open)
        if (done.failure != null && done.name.isNotEmpty()) {
            builder.setContentText(done.failure).setStyle(Notification.BigTextStyle().bigText(done.failure))
        }
        manager.notify(TAG, done.id.toInt(), builder.build())
    }
}

/**
 * The saves that ended with no screen showing them, said once through [show] (the shell's notice line) as soon as
 * Tether is on screen.
 */
@Composable
fun FinishedSaveNotices(show: (String) -> Unit, saves: FileSaves = FileSaves.app) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val say by rememberUpdatedState(show)
    LaunchedEffect(saves, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            saves.unseen.collect { unseen ->
                if (unseen.isNotEmpty()) {
                    saves.seen(unseen.map { it.id })
                    say(unseen.joinToString("\n") { saveOutcome(it) })
                }
            }
        }
    }
}
