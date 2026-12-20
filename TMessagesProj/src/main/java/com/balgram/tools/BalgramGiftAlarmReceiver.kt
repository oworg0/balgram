package com.balgram.tools

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BalgramGiftAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(BalgramGiftScheduler.EXTRA_TASK_ID)
        val accountId = intent.getIntExtra(BalgramGiftScheduler.EXTRA_ACCOUNT_ID, -1)
        if (!taskId.isNullOrEmpty()) {
            BalgramGiftScheduler.executeTaskIfAllowed(taskId, allowRetryFromPending = true)
        } else {
            BalgramGiftScheduler.checkDueTasks(accountId)
        }
    }
}
