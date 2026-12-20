package com.balgram.tools

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ChatObject
import org.telegram.messenger.DialogObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.tgnet.tl.TL_stars
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.CheckBoxCell
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Stars.StarsController
import java.text.DateFormat
import java.util.ArrayList
import java.util.Calendar
import java.util.Date

class GiftSchedulerActivity :
    BasePreferencesActivity(),
    BalgramGiftScheduler.Listener,
    NotificationCenter.NotificationCenterDelegate {

    companion object {
        private const val ID_ADD = 1
        private const val ID_TASK_BASE = 100
    }

    private var cachedTasks: List<BalgramGiftScheduler.GiftTask> = emptyList()
    private val dateTimeFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramToolsGiftScheduler)

    override fun onFragmentCreate(): Boolean {
        BalgramGiftScheduler.addListener(this)
        notificationCenter.addObserver(this, NotificationCenter.starGiftsLoaded)
        StarsController.getInstance(currentAccount).loadStarGifts()
        BalgramGiftScheduler.checkDueTasks(currentAccount)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        BalgramGiftScheduler.removeListener(this)
        notificationCenter.removeObserver(this, NotificationCenter.starGiftsLoaded)
        super.onFragmentDestroy()
    }

    override fun onGiftTasksChanged() {
        if (fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
        // Stars loaded dynamically for the creation dialog.
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(
            uButton(
                ID_ADD,
                BalgramStrings.get(R.string.BalgramToolsGiftAdd),
                icon = R.drawable.menu_gift_add,
                accent = true,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))

        cachedTasks = BalgramGiftScheduler.getTasks(currentAccount)
        if (cachedTasks.isEmpty()) {
            items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramToolsGiftEmpty)))
        } else {
            for ((index, task) in cachedTasks.withIndex()) {
                val statusLabel = statusText(task)
                val title = "${task.recipientName} · ${task.giftTitle}"
                val starsStr = String.format(BalgramStrings.get(R.string.BalgramToolsGiftStarsFormat), task.stars)
                val whenStr = dateTimeFormat.format(Date(task.scheduledAtMillis))
                val sub = buildString {
                    append(starsStr)
                    append(" · ")
                    append(whenStr)
                    append("\n")
                    append(statusLabel)
                    if (task.status == BalgramGiftScheduler.STATUS_ERROR && task.errorText.isNotEmpty()) {
                        append(": ")
                        append(task.errorText)
                    }
                }
                items.add(
                    uButton(
                        ID_TASK_BASE + index,
                        title,
                        icon = R.drawable.settings_gift,
                        subtext = sub,
                        searchable = false,
                    )
                )
            }
            items.add(UItem.asShadow(null))
        }

        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramToolsGiftInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id == ID_ADD) {
            showCreateDialog()
            return
        }
        val idx = item.id - ID_TASK_BASE
        if (idx in cachedTasks.indices) {
            showTaskActionsDialog(cachedTasks[idx])
        }
    }

    private fun statusText(task: BalgramGiftScheduler.GiftTask): String = when (task.status) {
        BalgramGiftScheduler.STATUS_SENT -> BalgramStrings.get(R.string.BalgramToolsGiftStatusSent)
        BalgramGiftScheduler.STATUS_SENDING -> BalgramStrings.get(R.string.BalgramToolsGiftStatusSending)
        BalgramGiftScheduler.STATUS_ERROR -> BalgramStrings.get(R.string.BalgramToolsGiftStatusError)
        else -> BalgramStrings.get(R.string.BalgramToolsGiftStatusPending)
    }

    private fun showTaskActionsDialog(task: BalgramGiftScheduler.GiftTask) {
        val ctx = parentActivity ?: return
        val actions = ArrayList<String>()
        val ids = ArrayList<Int>()
        if (task.status == BalgramGiftScheduler.STATUS_ERROR) {
            actions.add(BalgramStrings.get(R.string.BalgramToolsGiftRetry))
            ids.add(1)
        }
        if (task.status != BalgramGiftScheduler.STATUS_SENDING) {
            actions.add(BalgramStrings.get(R.string.BalgramToolsGiftDelete))
            ids.add(2)
        }
        if (actions.isEmpty()) return

        val builder = AlertDialog.Builder(ctx, resourceProvider)
        builder.setTitle("${task.recipientName} · ${task.giftTitle}")
        builder.setItems(actions.toTypedArray()) { _, which ->
            when (ids[which]) {
                1 -> BalgramGiftScheduler.retryTaskNow(task.id)
                2 -> BalgramGiftScheduler.deleteTask(task.id)
            }
        }
        showDialog(builder.create())
    }

    private fun showCreateDialog() {
        val ctx = parentActivity ?: return
        val sc = StarsController.getInstance(currentAccount)
        sc.loadStarGifts()

        var selectedDialogId = 0L
        var selectedRecipientName = ""
        var selectedGift: TL_stars.StarGift? = null
        val calendar = Calendar.getInstance().apply {
            add(Calendar.MINUTE, 10)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var hideName = false

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(8f))
        }

        fun makePickerRow(label: String, initialValue: String, onClick: () -> Unit): TextView {
            val header = TextView(ctx).apply {
                text = label
                setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourceProvider))
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                typeface = AndroidUtilities.bold()
            }
            val valueView = TextView(ctx).apply {
                text = initialValue
                setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider))
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                background = Theme.createSelectorDrawable(
                    Theme.getColor(Theme.key_listSelector, resourceProvider),
                    Theme.RIPPLE_MASK_ROUNDRECT_6DP,
                )
                setOnClickListener { onClick() }
            }
            container.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 8f, 0f, 2f))
            container.addView(valueView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            return valueView
        }

        lateinit var recipientView: TextView
        lateinit var giftView: TextView
        lateinit var dateTimeView: TextView

        recipientView = makePickerRow(
            BalgramStrings.get(R.string.BalgramToolsGiftPickRecipient),
            BalgramStrings.get(R.string.BalgramToolsGiftPickRecipientHint),
        ) {
            showRecipientPicker(ctx) { did, name ->
                selectedDialogId = did
                selectedRecipientName = name
                recipientView.text = name
            }
        }

        giftView = makePickerRow(
            BalgramStrings.get(R.string.BalgramToolsGiftPickGift),
            BalgramStrings.get(R.string.BalgramToolsGiftPickGiftHint),
        ) {
            showGiftPicker(ctx) { gift ->
                selectedGift = gift
                val title = formatGiftLabel(gift)
                giftView.text = title
            }
        }

        val messageInput = EditTextBoldCursor(ctx).apply {
            hint = BalgramStrings.get(R.string.BalgramToolsGiftMessageHint)
            setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourceProvider))
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider))
            setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider))
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 3
            background = Theme.createEditTextDrawable(ctx, true)
        }
        container.addView(messageInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 12f, 0f, 4f))

        val hideNameCheck = CheckBoxCell(ctx, 1, resourceProvider).apply {
            setText(BalgramStrings.get(R.string.BalgramToolsGiftHideName), "", false, false)
            setOnClickListener {
                hideName = !hideName
                setChecked(hideName, true)
            }
        }
        container.addView(hideNameCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46, -10f, 4f, -10f, 0f))

        dateTimeView = makePickerRow(
            BalgramStrings.get(R.string.BalgramToolsGiftDateTime),
            dateTimeFormat.format(calendar.time),
        ) {
            pickDateTime(ctx, calendar) {
                dateTimeView.text = dateTimeFormat.format(calendar.time)
            }
        }

        val scroll = ScrollView(ctx).apply {
            addView(container)
        }

        val dialog = AlertDialog.Builder(ctx, resourceProvider)
            .setTitle(BalgramStrings.get(R.string.BalgramToolsGiftAdd))
            .setView(scroll)
            .setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
            .setPositiveButton(BalgramStrings.get(R.string.TgWsProxySave), null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                if (selectedDialogId == 0L) {
                    BulletinFactory.of(this).createErrorBulletin(BalgramStrings.get(R.string.BalgramToolsGiftMissingRecipient)).show()
                    return@setOnClickListener
                }
                val gift = selectedGift
                if (gift == null) {
                    BulletinFactory.of(this).createErrorBulletin(BalgramStrings.get(R.string.BalgramToolsGiftMissingGift)).show()
                    return@setOnClickListener
                }
                val targetMs = calendar.timeInMillis
                if (targetMs <= System.currentTimeMillis() + 5_000L) {
                    BulletinFactory.of(this).createErrorBulletin(BalgramStrings.get(R.string.BalgramToolsGiftTimePast)).show()
                    return@setOnClickListener
                }
                BalgramGiftScheduler.scheduleTask(
                    accountId = currentAccount,
                    dialogId = selectedDialogId,
                    recipientName = selectedRecipientName,
                    giftId = gift.id,
                    giftTitle = giftDisplayTitle(gift),
                    stars = gift.stars,
                    message = messageInput.text?.toString() ?: "",
                    hideName = hideName,
                    scheduledAtMillis = targetMs,
                )
                dialog.dismiss()
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.settings_gift,
                    BalgramStrings.get(R.string.BalgramToolsGiftScheduledToast),
                ).show()
                listView.adapter?.update(true)
            }
        }
        showDialog(dialog)
    }

    private fun showRecipientPicker(ctx: Context, onSelected: (Long, String) -> Unit) {
        val mc = MessagesController.getInstance(currentAccount)
        val candidates = ArrayList<Pair<Long, String>>()
        val seen = HashSet<Long>()
        val dialogs = mc.getDialogs(0)
        for (d in dialogs) {
            val did = d.id
            if (DialogObject.isEncryptedDialog(did) || !seen.add(did)) continue
            if (DialogObject.isUserDialog(did)) {
                val u = mc.getUser(did) ?: continue
                if (u.deleted || u.bot) continue
                candidates.add(did to DialogObject.getName(currentAccount, did))
            } else if (DialogObject.isChatDialog(did)) {
                val c = mc.getChat(-did) ?: continue
                if (ChatObject.isChannel(c) && !c.megagroup) {
                    candidates.add(did to (c.title ?: DialogObject.getName(currentAccount, did)))
                }
            }
        }
        if (candidates.isEmpty()) {
            BulletinFactory.of(this).createErrorBulletin(BalgramStrings.get(R.string.BalgramToolsGiftNoRecipients)).show()
            return
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        }
        val searchInput = EditTextBoldCursor(ctx).apply {
            hint = BalgramStrings.get(R.string.BalgramToolsGiftSearchRecipient)
            setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourceProvider))
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider))
            setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider))
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            isSingleLine = true
            background = Theme.createEditTextDrawable(ctx, true)
        }
        val listLayout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(ctx).apply {
            addView(listLayout)
        }
        root.addView(searchInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 300, 0f, 8f, 0f, 0f))

        val pickerDialog = AlertDialog.Builder(ctx, resourceProvider)
            .setTitle(BalgramStrings.get(R.string.BalgramToolsGiftPickRecipient))
            .setView(root)
            .setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
            .create()

        fun populate(query: String) {
            listLayout.removeAllViews()
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) candidates else candidates.filter { it.second.lowercase().contains(q) }
            for ((did, name) in filtered.take(80)) {
                val tv = TextView(ctx).apply {
                    text = name
                    setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider))
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
                    background = Theme.createSelectorDrawable(
                        Theme.getColor(Theme.key_listSelector, resourceProvider),
                        Theme.RIPPLE_MASK_ALL,
                    )
                    setOnClickListener {
                        onSelected(did, name)
                        pickerDialog.dismiss()
                    }
                }
                listLayout.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            }
        }

        populate("")
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                populate(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        showDialog(pickerDialog)
    }

    private fun showGiftPicker(ctx: Context, onSelected: (TL_stars.StarGift) -> Unit) {
        val sc = StarsController.getInstance(currentAccount)
        val source = if (sc.sortedGifts.isNotEmpty()) sc.sortedGifts else sc.gifts
        val available = source.filter { !it.sold_out && it.stars > 0 }
        if (available.isEmpty()) {
            sc.loadStarGifts()
            val msg = if (sc.giftsLoading) {
                BalgramStrings.get(R.string.BalgramToolsGiftLoadingGifts)
            } else {
                BalgramStrings.get(R.string.BalgramToolsGiftNoGifts)
            }
            BulletinFactory.of(this).createSimpleBulletin(R.drawable.settings_gift, msg).show()
            return
        }
        val labels = available.map { formatGiftLabel(it) }.toTypedArray()
        val builder = AlertDialog.Builder(ctx, resourceProvider)
        builder.setTitle(BalgramStrings.get(R.string.BalgramToolsGiftPickGift))
        builder.setItems(labels) { _, which ->
            if (which in available.indices) {
                onSelected(available[which])
            }
        }
        showDialog(builder.create())
    }

    private fun giftDisplayTitle(gift: TL_stars.StarGift): String {
        val title = gift.title?.trim()
        if (!title.isNullOrEmpty()) return title
        return "#${gift.id}"
    }

    private fun formatGiftLabel(gift: TL_stars.StarGift): String {
        val stars = String.format(BalgramStrings.get(R.string.BalgramToolsGiftStarsFormat), gift.stars)
        return "${giftDisplayTitle(gift)} — $stars"
    }

    private fun pickDateTime(ctx: Context, calendar: Calendar, onPicked: () -> Unit) {
        val dpd = DatePickerDialog(
            ctx,
            { _, year, month, dayOfMonth ->
                calendar.set(Calendar.YEAR, year)
                calendar.set(Calendar.MONTH, month)
                calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                val tpd = TimePickerDialog(
                    ctx,
                    { _, hourOfDay, minute ->
                        calendar.set(Calendar.HOUR_OF_DAY, hourOfDay)
                        calendar.set(Calendar.MINUTE, minute)
                        calendar.set(Calendar.SECOND, 0)
                        calendar.set(Calendar.MILLISECOND, 0)
                        onPicked()
                    },
                    calendar.get(Calendar.HOUR_OF_DAY),
                    calendar.get(Calendar.MINUTE),
                    true,
                )
                tpd.show()
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH),
        )
        dpd.datePicker.minDate = System.currentTimeMillis() - 60_000L
        dpd.show()
    }
}
