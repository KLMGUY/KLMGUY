package io.github.klmguy.resolutiontracker

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/** Syncs in the background: hourly, and soon after a tap on the widget. */
class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Store.get(this).sync { jobFinished(params, false) }
        return true
    }

    // Unsent changes stay pending and go out with the next sync.
    override fun onStopJob(params: JobParameters) = false

    companion object {
        private const val PERIODIC = 1
        private const val SOON = 2

        private fun job(context: Context, id: Int) =
            JobInfo.Builder(id, ComponentName(context, SyncJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)

        fun schedulePeriodic(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(PERIODIC) == null) {
                scheduler.schedule(
                    job(context, PERIODIC).setPeriodic(60 * 60 * 1000L).setPersisted(true).build()
                )
            }
        }

        fun soon(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(job(context, SOON).build())
        }
    }
}
