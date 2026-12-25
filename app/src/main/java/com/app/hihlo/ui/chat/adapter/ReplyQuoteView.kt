package com.app.hihlo.ui.chat.adapter

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.app.hihlo.R
import com.app.hihlo.enum.MediaType
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.ui.chat.ReplyTo

/** Fills layout_reply_quote: who replied to whom, and the answered message dimmed. */
class ReplyQuoteView(private val view: View) {
    private val label: TextView = view.findViewById(R.id.quoteLabel)
    private val text: TextView = view.findViewById(R.id.quoteText)
    private val gift: View = view.findViewById(R.id.quoteGift)
    private val giftCard = GiftCard(view.findViewById(R.id.quoteGiftCard))

    /** [original] is the answered message, null hides the quote. [mine] says who wrote the reply. */
    fun bind(original: Messages?, mine: Boolean, myId: String, friendName: String) {
        view.isVisible = original != null
        if (original == null) return
        // Unknown writer (old replies): people mostly answer each other.
        val quoteIsMine = if (original.sender.isNullOrEmpty()) !mine else original.sender == myId
        label.text = when {
            mine && quoteIsMine -> "You replied to yourself"
            mine -> "You replied"
            quoteIsMine -> "$friendName replied to you"
            else -> "$friendName replied to their message"
        }
        val isGift = original.messageType == MediaType.COIN.name
        gift.isVisible = isGift
        text.isVisible = !isGift
        if (isGift) {
            giftCard.bindSmall(original, quoteIsMine)
        } else {
            text.text = ReplyTo.preview(original)
            text.setBackgroundResource(if (quoteIsMine) R.drawable.bg_cm_quote_mine else R.drawable.bg_cm_quote)
        }
        listOf(label, text, gift).forEach {
            it.updateLayoutParams<LinearLayout.LayoutParams> { gravity = if (mine) Gravity.END else Gravity.START }
        }
    }
}
