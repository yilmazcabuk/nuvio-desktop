package com.nuvio.app.features.addons

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

class AddonRefreshJobs {
    private val active = MutableStateFlow<Map<String, Job>>(emptyMap())

    fun start(manifestUrl: String, job: Job) {
        val previous = active.getAndUpdate { jobs ->
            if (manifestUrl in jobs) jobs else jobs + (manifestUrl to job)
        }
        if (manifestUrl in previous) {
            job.cancel()
            return
        }

        job.invokeOnCompletion {
            active.update { jobs -> if (jobs[manifestUrl] === job) jobs - manifestUrl else jobs }
        }
        job.start()
    }

    fun isActive(manifestUrl: String): Boolean = active.value[manifestUrl]?.isActive == true

    fun isCurrent(manifestUrl: String, job: Job): Boolean = active.value[manifestUrl] === job

    fun cancelAll() {
        val previous = active.getAndUpdate { emptyMap() }
        previous.values.forEach(Job::cancel)
    }
}
