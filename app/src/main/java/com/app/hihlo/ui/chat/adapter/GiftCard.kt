package com.app.hihlo.ui.chat.adapter

import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.ui.chat.ChatGift
import com.app.hihlo.utils.ChatUtils

/**
 * Fills layout_gift_card (Ajay screenshot 2026-12-24). The card is drawn by the app from a gift
 * message, so a photo of a gift in the chat stays a plain photo without "View details".
 */
class GiftCard(private val view: View) {
    private val image: ImageView = view.findViewById(R.id.giftImage)
    private val name: TextView = view.findViewById(R.id.giftName)
    private val coins: TextView = view.findViewById(R.id.giftCoins)
    private val time: TextView = view.findViewById(R.id.giftTime)
    private val tick: ImageView = view.findViewById(R.id.giftTick)
    private val details: View = view.findViewById(R.id.giftDetails)

    fun bind(message: Messages, mine: Boolean, onDetails: (Messages) -> Unit) {
        val gift = ChatGift.from(message)
        view.setBackgroundResource(if (mine) R.drawable.bg_cx_bubble_mine else R.drawable.bg_cx_bubble)
        image.setImageResource(gift.image)
        name.text = gift.title
        coins.text = gift.coins
        time.text = ChatUtils.convertToTime(message.time ?: "", "yyyy-MM-dd HH:mm:ss", "h:mm a")
        time.setTextColor(if (mine) 0xFFC9BFC6.toInt() else 0xFFA6A6AA.toInt())
        tick.isVisible = mine
        if (mine) tick.setImageResource(ChatUtils.checkMessageStatus(message))
        details.setOnClickListener { onDetails(message) }
    }

    /** As the quote of a reply: only to look at. */
    fun bindSmall(message: Messages, mine: Boolean) {
        bind(message, mine) {}
        details.isClickable = false
    }
}
