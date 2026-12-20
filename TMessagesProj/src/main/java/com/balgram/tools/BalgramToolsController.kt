package com.balgram.tools

import com.balgram.utils.BalgramStrings
import org.telegram.messenger.R

object BalgramToolsController {

    @JvmStatic
    fun getGiftSchedulerSubtitle(accountId: Int): String {
        val count = BalgramGiftScheduler.getPendingCount(accountId)
        return if (count <= 0) {
            BalgramStrings.get(R.string.BalgramToolsGiftNoneScheduled)
        } else {
            String.format(BalgramStrings.get(R.string.BalgramToolsGiftScheduledCount), count)
        }
    }

    @JvmStatic
    fun getStopWordsSubtitle(): String {
        val count = BalgramToolsConfig.getStopWords().size
        return if (count <= 0) {
            BalgramStrings.get(R.string.BalgramToolsStopWordsNone)
        } else {
            String.format(BalgramStrings.get(R.string.BalgramToolsStopWordsCount), count)
        }
    }

    @JvmStatic
    fun getPostFilterModeLabel(mode: Int): String {
        return if (mode == BalgramToolsConfig.POST_FILTER_MODE_HIDE) {
            BalgramStrings.get(R.string.BalgramToolsPostFilterModeHide)
        } else {
            BalgramStrings.get(R.string.BalgramToolsPostFilterModeCollapse)
        }
    }
}
