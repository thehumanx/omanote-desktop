package com.iambishistha.omanote.system.reminders

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Books every open reminder again about once an hour. Some phones (Vivo, seen 2026-11-21) throw away
 * the alarms of an app they've frozen in the background, and nothing told omanote. The system keeps
 * this job itself, through a restart too. A reminder missed meanwhile shows then, saying when it was for.
 */
class RebookService : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val scheduler = applicationContext.reminderHost.alarmScheduler
        work = CoroutineScope(Dispatchers.IO).launch {
            runCatching { scheduler.rescheduleAll() }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return false }

    companion object {
        const val JOB_ID = 4001
        private const val EVERY_MS = 60 * 60_000L

        /** Once: asking again would start its hour again at every launch. */
        fun plan(context: Context) {
            val jobs = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (jobs.getPendingJob(JOB_ID) != null) return
            jobs.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, RebookService::class.java)).setPeriodic(EVERY_MS).setPersisted(true).build())
        }
    }
}
