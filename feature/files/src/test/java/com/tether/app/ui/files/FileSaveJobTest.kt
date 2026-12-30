package com.tether.app.ui.files

import android.app.job.JobScheduler
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** W133: a running save asks the system to keep the app alive (a user-initiated data transfer job). */
@RunWith(RobolectricTestRunner::class)
class FileSaveJobTest {
    @Test fun schedulingAsksForOneUserInitiatedTransferJob() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FileSaveJobService.schedule(context)
        FileSaveJobService.schedule(context)
        val scheduler = context.getSystemService(JobScheduler::class.java)
        assertEquals(1, scheduler.allPendingJobs.size)
        val job = scheduler.getPendingJob(FileSaveJobService.JOB_ID)
        assertNotNull(job)
        assertEquals(true, job!!.isUserInitiated)
    }
}
