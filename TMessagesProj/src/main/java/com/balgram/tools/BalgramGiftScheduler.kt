package com.balgram.tools

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.balgram.utils.BalgramStrings
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.Utilities
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.tgnet.tl.TL_stars
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.LaunchActivity
import org.telegram.ui.Stars.StarsController
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit

object BalgramGiftScheduler {

    const val STATUS_PENDING = "PENDING"
    const val STATUS_SENDING = "SENDING"
    const val STATUS_SENT = "SENT"
    const val STATUS_ERROR = "ERROR"

    private const val PREFS_NAME = "balgram_gift_scheduler"
    private const val KEY_TASKS = "tasks_json"
    private const val CHANNEL_ID = "balgram_gift_scheduler"
    const val EXTRA_TASK_ID = "task_id"
    const val EXTRA_ACCOUNT_ID = "account_id"

    interface Listener {
        fun onGiftTasksChanged()
    }

    data class GiftTask(
        val id: String,
        val accountId: Int,
        val dialogId: Long,
        val recipientName: String,
        val giftId: Long,
        val giftTitle: String,
        val stars: Long,
        val message: String,
        val hideName: Boolean,
        val scheduledAtMillis: Long,
        val status: String = STATUS_PENDING,
        val errorText: String = "",
        val sentAtMillis: Long = 0L,
    )

    private val lock = Any()
    private val inFlightTaskIds = HashSet<String>()
    private val listeners = CopyOnWriteArraySet<Listener>()
    private var cachedTasks: MutableList<GiftTask>? = null

    private fun prefs(): SharedPreferences? {
        return try {
            ApplicationLoader.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadTasksLocked(): MutableList<GiftTask> {
        cachedTasks?.let { return it }
        val result = ArrayList<GiftTask>()
        val raw = prefs()?.getString(KEY_TASKS, "[]")
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotEmpty() } ?: continue
                    result.add(
                        GiftTask(
                            id = id,
                            accountId = o.optInt("accountId", 0),
                            dialogId = o.optLong("dialogId", 0L),
                            recipientName = o.optString("recipientName", ""),
                            giftId = o.optLong("giftId", 0L),
                            giftTitle = o.optString("giftTitle", ""),
                            stars = o.optLong("stars", 0L),
                            message = o.optString("message", ""),
                            hideName = o.optBoolean("hideName", false),
                            scheduledAtMillis = o.optLong("scheduledAtMillis", 0L),
                            status = o.optString("status", STATUS_PENDING),
                            errorText = o.optString("errorText", ""),
                            sentAtMillis = o.optLong("sentAtMillis", 0L),
                        )
                    )
                }
            } catch (_: Throwable) {
            }
        }
        cachedTasks = result
        return result
    }

    private fun saveTasksLocked(tasks: MutableList<GiftTask>, sync: Boolean) {
        val arr = JSONArray()
        for (t in tasks) {
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("accountId", t.accountId)
                    put("dialogId", t.dialogId)
                    put("recipientName", t.recipientName)
                    put("giftId", t.giftId)
                    put("giftTitle", t.giftTitle)
                    put("stars", t.stars)
                    put("message", t.message)
                    put("hideName", t.hideName)
                    put("scheduledAtMillis", t.scheduledAtMillis)
                    put("status", t.status)
                    put("errorText", t.errorText)
                    put("sentAtMillis", t.sentAtMillis)
                }
            )
        }
        val editor = prefs()?.edit()?.putString(KEY_TASKS, arr.toString())
        if (sync) {
            editor?.commit()
        } else {
            editor?.apply()
        }
    }

    private fun notifyListeners() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) {
                try {
                    l.onGiftTasksChanged()
                } catch (_: Throwable) {
                }
            }
        }
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    @JvmStatic
    fun getTasks(accountId: Int): List<GiftTask> {
        synchronized(lock) {
            return loadTasksLocked()
                .filter { it.accountId == accountId }
                .sortedWith(compareBy<GiftTask> {
                    when (it.status) {
                        STATUS_PENDING -> 0
                        STATUS_SENDING -> 1
                        STATUS_ERROR -> 2
                        else -> 3
                    }
                }.thenBy { it.scheduledAtMillis })
        }
    }

    @JvmStatic
    fun getPendingCount(accountId: Int): Int {
        synchronized(lock) {
            return loadTasksLocked().count { it.accountId == accountId && it.status == STATUS_PENDING }
        }
    }

    @JvmStatic
    fun scheduleTask(
        accountId: Int,
        dialogId: Long,
        recipientName: String,
        giftId: Long,
        giftTitle: String,
        stars: Long,
        message: String,
        hideName: Boolean,
        scheduledAtMillis: Long,
    ): GiftTask {
        val task = GiftTask(
            id = UUID.randomUUID().toString(),
            accountId = accountId,
            dialogId = dialogId,
            recipientName = recipientName,
            giftId = giftId,
            giftTitle = giftTitle,
            stars = stars,
            message = message.trim(),
            hideName = hideName,
            scheduledAtMillis = scheduledAtMillis,
            status = STATUS_PENDING,
        )
        synchronized(lock) {
            val tasks = loadTasksLocked()
            tasks.add(task)
            saveTasksLocked(tasks, sync = true)
        }
        scheduleWakeups(task)
        notifyListeners()
        return task
    }

    @JvmStatic
    fun deleteTask(taskId: String) {
        synchronized(lock) {
            val tasks = loadTasksLocked()
            val removed = tasks.removeAll { it.id == taskId }
            if (!removed) return
            inFlightTaskIds.remove(taskId)
            saveTasksLocked(tasks, sync = true)
        }
        cancelWakeups(taskId)
        notifyListeners()
    }

    @JvmStatic
    fun retryTaskNow(taskId: String) {
        val task = synchronized(lock) {
            val tasks = loadTasksLocked()
            val idx = tasks.indexOfFirst { it.id == taskId }
            if (idx < 0) return
            val existing = tasks[idx]
            if (existing.status == STATUS_SENDING || existing.status == STATUS_SENT) return
            val reset = existing.copy(status = STATUS_PENDING, errorText = "")
            tasks[idx] = reset
            saveTasksLocked(tasks, sync = true)
            reset
        }
        notifyListeners()
        executeTaskIfAllowed(task.id, allowRetryFromPending = true)
    }

    private fun scheduleWakeups(task: GiftTask) {
        val ctx = ApplicationLoader.applicationContext ?: return
        val delayMs = (task.scheduledAtMillis - System.currentTimeMillis()).coerceAtLeast(1_000L)

        // 1. AlarmManager wakeup (no exact-alarm permission required)
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            if (am != null) {
                val intent = Intent(ctx, BalgramGiftAlarmReceiver::class.java).apply {
                    putExtra(EXTRA_TASK_ID, task.id)
                    putExtra(EXTRA_ACCOUNT_ID, task.accountId)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                val pi = PendingIntent.getBroadcast(ctx, task.id.hashCode(), intent, flags)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, task.scheduledAtMillis, pi)
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, task.scheduledAtMillis, pi)
                }
            }
        } catch (_: Throwable) {
        }

        // 2. WorkManager companion job (survives reboot & waits for network)
        try {
            val data = Data.Builder()
                .putString(EXTRA_TASK_ID, task.id)
                .putInt(EXTRA_ACCOUNT_ID, task.accountId)
                .build()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<BalgramGiftWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .setInputData(data)
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "balgram_gift_${task.id}",
                ExistingWorkPolicy.REPLACE,
                req,
            )
        } catch (_: Throwable) {
        }
    }

    private fun cancelWakeups(taskId: String) {
        val ctx = ApplicationLoader.applicationContext ?: return
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            if (am != null) {
                val intent = Intent(ctx, BalgramGiftAlarmReceiver::class.java)
                val flags = PendingIntent.FLAG_NO_CREATE or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                val pi = PendingIntent.getBroadcast(ctx, taskId.hashCode(), intent, flags)
                if (pi != null) {
                    am.cancel(pi)
                    pi.cancel()
                }
            }
        } catch (_: Throwable) {
        }
        try {
            WorkManager.getInstance(ctx).cancelUniqueWork("balgram_gift_$taskId")
        } catch (_: Throwable) {
        }
    }

    @JvmStatic
    fun checkDueTasks(accountId: Int = -1) {
        val now = System.currentTimeMillis()
        val dueIds = ArrayList<String>()
        synchronized(lock) {
            for (t in loadTasksLocked()) {
                if (accountId >= 0 && t.accountId != accountId) continue
                if (t.status == STATUS_PENDING && t.scheduledAtMillis <= now && !inFlightTaskIds.contains(t.id)) {
                    dueIds.add(t.id)
                }
            }
        }
        for (id in dueIds) {
            executeTaskIfAllowed(id, allowRetryFromPending = true)
        }
    }

    /**
     * Atomically transitions task status from PENDING -> SENDING and commits synchronously
     * to SharedPreferences BEFORE issuing any network request, preventing double charges
     * even when AlarmManager, WorkManager, and LaunchActivity.onResume fire simultaneously.
     */
    @JvmStatic
    fun executeTaskIfAllowed(taskId: String, allowRetryFromPending: Boolean = true) {
        val claimedTask: GiftTask = synchronized(lock) {
            if (inFlightTaskIds.contains(taskId)) return
            val tasks = loadTasksLocked()
            val idx = tasks.indexOfFirst { it.id == taskId }
            if (idx < 0) return
            val existing = tasks[idx]
            if (!allowRetryFromPending || existing.status != STATUS_PENDING) return
            if (!UserConfig.getInstance(existing.accountId).isClientActivated) return

            val sending = existing.copy(status = STATUS_SENDING, errorText = "")
            tasks[idx] = sending
            inFlightTaskIds.add(taskId)
            // Synchronous commit BEFORE any network call!
            saveTasksLocked(tasks, sync = true)
            sending
        }

        notifyListeners()
        sendGiftRequest(claimedTask)
    }

    private fun sendGiftRequest(task: GiftTask) {
        val accountId = task.accountId
        val mc = MessagesController.getInstance(accountId)
        val inputPeer = mc.getInputPeer(task.dialogId)
        if (inputPeer == null || inputPeer is TLRPC.TL_inputPeerEmpty) {
            finishTaskWithError(task, BalgramStrings.get(R.string.BalgramToolsGiftErrNoForm))
            return
        }

        val inputInvoice = TLRPC.TL_inputInvoiceStarGift().apply {
            hide_name = task.hideName
            peer = inputPeer
            gift_id = task.giftId
            include_upgrade = false
            if (task.message.isNotEmpty()) {
                flags = flags or 2
                message = TLRPC.TL_textWithEntities().apply {
                    text = task.message
                }
            }
        }

        val formReq = TLRPC.TL_payments_getPaymentForm().apply {
            invoice = inputInvoice
        }

        ConnectionsManager.getInstance(accountId).sendRequest(formReq) { res, err ->
            if (res !is TLRPC.TL_payments_paymentFormStarGift) {
                finishTaskWithError(task, mapErrorText(err?.text, fallback = BalgramStrings.get(R.string.BalgramToolsGiftErrNoForm)))
                return@sendRequest
            }
            val sendReq = TL_stars.TL_payments_sendStarsForm().apply {
                form_id = res.form_id
                invoice = inputInvoice
            }
            ConnectionsManager.getInstance(accountId).sendRequest(sendReq) { res2, err2 ->
                if (res2 !is TLRPC.TL_payments_paymentResult) {
                    finishTaskWithError(task, mapErrorText(err2?.text, fallback = BalgramStrings.get(R.string.BalgramToolsGiftErrNetwork)))
                    return@sendRequest
                }
                Utilities.stageQueue.postRunnable {
                    try {
                        mc.processUpdates(res2.updates, false)
                    } catch (_: Throwable) {
                    }
                }
                AndroidUtilities.runOnUIThread {
                    try {
                        val sc = StarsController.getInstance(accountId)
                        sc.invalidateStarGifts()
                        sc.invalidateProfileGifts(task.dialogId)
                        sc.invalidateTransactions(true)
                    } catch (_: Throwable) {
                    }
                }
                finishTaskSuccess(task)
            }
        }
    }

    private fun finishTaskSuccess(task: GiftTask) {
        synchronized(lock) {
            inFlightTaskIds.remove(task.id)
            val tasks = loadTasksLocked()
            val idx = tasks.indexOfFirst { it.id == task.id }
            if (idx >= 0) {
                tasks[idx] = tasks[idx].copy(
                    status = STATUS_SENT,
                    errorText = "",
                    sentAtMillis = System.currentTimeMillis(),
                )
                saveTasksLocked(tasks, sync = true)
            }
        }
        cancelWakeups(task.id)
        notifyListeners()

        val msg = String.format(BalgramStrings.get(R.string.BalgramToolsGiftSentToast), task.recipientName)
        showBulletinOrNotification(msg, isError = false, notificationId = task.id.hashCode())
    }

    private fun finishTaskWithError(task: GiftTask, errorText: String) {
        synchronized(lock) {
            inFlightTaskIds.remove(task.id)
            val tasks = loadTasksLocked()
            val idx = tasks.indexOfFirst { it.id == task.id }
            if (idx >= 0) {
                tasks[idx] = tasks[idx].copy(
                    status = STATUS_ERROR,
                    errorText = errorText,
                )
                saveTasksLocked(tasks, sync = true)
            }
        }
        cancelWakeups(task.id)
        notifyListeners()

        val msg = String.format(BalgramStrings.get(R.string.BalgramToolsGiftFailedToast), task.recipientName, errorText)
        showBulletinOrNotification(msg, isError = true, notificationId = task.id.hashCode())
    }

    private fun mapErrorText(code: String?, fallback: String): String {
        if (code.isNullOrEmpty()) return fallback
        return when {
            code == "BALANCE_TOO_LOW" -> BalgramStrings.get(R.string.BalgramToolsGiftErrBalance)
            code == "STARGIFT_USAGE_LIMITED" ||
                code == "STARGIFT_USER_USAGE_LIMITED" ||
                code == "STARGIFT_SOLD_OUT" -> BalgramStrings.get(R.string.BalgramToolsGiftErrSoldOut)
            code.contains("NETWORK") || code.contains("TIMEOUT") -> BalgramStrings.get(R.string.BalgramToolsGiftErrNetwork)
            else -> code
        }
    }

    private fun showBulletinOrNotification(message: String, isError: Boolean, notificationId: Int) {
        AndroidUtilities.runOnUIThread {
            try {
                if (!ApplicationLoader.mainInterfacePaused) {
                    val fragment = LaunchActivity.getLastFragment()
                    if (fragment != null && fragment.fragmentView != null) {
                        val bf = BulletinFactory.of(fragment)
                        if (isError) {
                            bf.createErrorBulletin(message).show()
                        } else {
                            bf.createSimpleBulletin(R.drawable.settings_gift, message).show()
                        }
                        return@runOnUIThread
                    }
                }
            } catch (_: Throwable) {
            }
            showSystemNotification(message, notificationId)
        }
    }

    private fun showSystemNotification(message: String, notificationId: Int) {
        val ctx = ApplicationLoader.applicationContext ?: return
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    BalgramStrings.get(R.string.BalgramToolsGiftScheduler),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
                nm.createNotificationChannel(channel)
            }
            val launchIntent = Intent(ctx, LaunchActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val contentIntent = PendingIntent.getActivity(ctx, notificationId, launchIntent, flags)

            val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.settings_gift)
                .setContentTitle(BalgramStrings.get(R.string.BalgramToolsGiftScheduler))
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .build()
            nm.notify(notificationId, notification)
        } catch (_: Throwable) {
        }
    }
}
