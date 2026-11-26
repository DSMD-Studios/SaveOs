package dev.escudo.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlin.concurrent.thread

/** Actualización diaria de las listas, solo con red sin límite de datos (normalmente Wi-Fi). */
class ListUpdateJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "escudo-listas") {
            val ok = ListRepository.update(applicationContext)
            ShieldVpnService.reloadLists(applicationContext)
            jobFinished(params, !ok)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val JOB_ID = 1
        private const val DAY_MS = 24L * 60 * 60 * 1000

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(JOB_ID) != null) return     // reprogramar reiniciaría el periodo
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, ListUpdateJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setPeriodic(DAY_MS)
                    .build()
            )
        }
    }
}
