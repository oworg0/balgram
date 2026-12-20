package com.balgram.tools

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class BalgramGiftWorker(
    context: Context,
    params: WorkerParameters,
) : Worker(context, params) {
    override fun doWork(): Result {
        val taskId = inputData.getString(BalgramGiftScheduler.EXTRA_TASK_ID)
        val accountId = inputData.getInt(BalgramGiftScheduler.EXTRA_ACCOUNT_ID, -1)
        if (!taskId.isNullOrEmpty()) {
            BalgramGiftScheduler.executeTaskIfAllowed(taskId, allowRetryFromPending = true)
        } else {
            BalgramGiftScheduler.checkDueTasks(accountId)
        }
        return Result.success()
    }
}
