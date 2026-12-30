package com.tether.app.ui.files

import android.app.Notification
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while [FileSaves.app] is saving, so a save goes on after he leaves the app. A user-initiated
 * data transfer job: the system's own way for a download the user asked for, with its progress notification, and no
 * foreground service (the app declares none). The transfer itself runs in [FileSaves]; this only holds the door.
 */
class FileSaveJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartJob(params: JobParameters): Boolean {
        val saves = FileSaves.app
        val first = saves.running.value.firstOrNull() ?: return false
        ensureSaveChannel(this)
        setNotification(params, NOTIFICATION_ID, notification(saveLine(first), first.percent), JOB_END_NOTIFICATION_POLICY_REMOVE)
        scope.launch {
            saves.running.collect { running ->
                val save = running.firstOrNull()
                if (save == null) {
                    jobFinished(params, false)
                    scope.coroutineContext.cancelChildren()
                } else {
                    setNotification(params, NOTIFICATION_ID, notification(saveLine(save), save.percent), JOB_END_NOTIFICATION_POLICY_REMOVE)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // Stopped by him from the system's task list: that is a Cancel. Any other stop leaves the save running,
        // and asks for the job again so it stays protected.
        val retry = wantsRetry(params.stopReason, FileSaves.app.running.value.isNotEmpty())
        if (params.stopReason == JobParameters.STOP_REASON_USER) FileSaves.app.cancelAll()
        scope.coroutineContext.cancelChildren()
        return retry
    }

    override fun onDestroy() {
        scope.coroutineContext.cancelChildren()
        super.onDestroy()
    }

    private fun notification(words: String, percent: Int?): Notification {
        val builder = Notification.Builder(this, SAVE_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(words)
            .setOnlyAlertOnce(true)
        if (percent != null) builder.setProgress(100, percent, false)
        return builder.build()
    }

    companion object {
        /** Far from the ids WorkManager hands out. */
        internal const val JOB_ID = 0x57133000
        private const val NOTIFICATION_ID = 0x57133

        internal fun wantsRetry(stopReason: Int, saving: Boolean): Boolean = saving && stopReason != JobParameters.STOP_REASON_USER

        /** Asked while the app is on screen (the save dialog just answered). A second ask would restart the job. */
        internal fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, FileSaveJobService::class.java))
                .setUserInitiated(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build()
            // A refusal (no window on screen) leaves the save running in the process, as far as Android lets it.
            runCatching { scheduler.schedule(job) }
        }
    }
}
