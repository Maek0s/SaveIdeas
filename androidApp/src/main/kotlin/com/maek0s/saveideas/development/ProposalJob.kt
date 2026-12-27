package com.maek0s.saveideas.development

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.maek0s.saveideas.SaveIdeasApplication
import com.maek0s.saveideas.application.runUnattended
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val JOB_ID = 1

/** The shortest that Android allows. */
private const val PERIOD = 15 * 60_000L

/** Asks GitHub about the sent ideas while the app is closed. */
class ProposalJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(parameters: JobParameters): Boolean {
        val app = application as SaveIdeasApplication
        work = CoroutineScope(Dispatchers.Default).launch {
            runUnattended {
                // Only at the end: cancelling a job also stops the one that is running.
                if (!app.checkDevelopment()) getSystemService(JobScheduler::class.java).cancel(JOB_ID)
            }
            jobFinished(parameters, false)
        }
        return true
    }

    override fun onStopJob(parameters: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    companion object {
        /** Does nothing if it is already scheduled with this period, because starting again would delay it. */
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(JOB_ID)?.intervalMillis == PERIOD) return
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, ProposalJob::class.java))
                    .setPeriodic(PERIOD).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
            )
        }
    }
}
