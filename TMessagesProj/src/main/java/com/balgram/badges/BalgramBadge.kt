package com.balgram.badges

import com.exteragram.messenger.api.dto.BadgeDTO

/**
 * Immutable entry describing a balGram custom badge.
 *
 * [emojiId] is a Telegram custom emoji `document_id` (0L means fallback to the built-in balGram vector icon).
 * [text] is an optional tooltip/caption shown in a Bulletin when the user taps the badge.
 */
data class BalgramBadge(
    val emojiId: Long,
    val text: String?,
) {
    fun toBadgeDTO(): BadgeDTO = BadgeDTO(emojiId, text)
}
