package uk.co.traynor.privategallery.core.guardian

import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.Context
import uk.co.traynor.privategallery.core.brain.CloudLesson
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration

internal data class GuardianCloudWork(
    val evidenceId: String,
    val requestId: String,
    val revision: String,
    val createdAt: Long,
    val configuration: NovaBrainConfiguration,
) {
    override fun toString() = "GuardianCloudWork(redacted)"
}

internal data class GuardianCloudAdvisory(val lesson: CloudLesson, val model: String, val at: Long)

/** Retires jobs persisted by earlier installs. Every cloud transfer now requires foreground approval. */
class GuardianCloudJob : JobService() {
    override fun onStartJob(params: JobParameters) = false

    override fun onStopJob(params: JobParameters) = false

    internal companion object {
        const val ID = 0x4e434790

        fun cancel(context: Context) {
            context.getSystemService(JobScheduler::class.java)?.cancel(ID)
        }
    }
}
