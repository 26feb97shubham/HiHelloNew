package com.app.hihlo.ui.chat

import com.app.hihlo.R
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.model.send_gift.SendGiftResponse
import com.app.hihlo.utils.GiftCatalog

/** The gift picked in the gift sheet; [id] is known once send-gift has gone through. */
data class SentGift(val name: String, val quantity: Int, val id: String = "") {

    /** Extra fields of the COIN message in Firestore. */
    fun fields(): Map<String, Any> = mapOf(
        "giftName" to name,
        "giftQuantity" to quantity.toString(),
        "giftId" to id
    )

    companion object {
        /**
         * Gift ID = "HH" + the sender's transaction number from the send-gift answer, so support
         * can find the real payment. Both people see the same one.
         */
        fun of(chosen: SentGift?, sent: SendGiftResponse.Payload?): SentGift {
            @Suppress("UNNECESSARY_SAFE_CALL") // Gson leaves missing parts null
            val number = sent?.transaction?.senderTransactionId ?: 0
            return (chosen ?: SentGift("", 1)).copy(id = if (number > 0) "HH$number" else "")
        }
    }
}

/** A COIN message as the gift card and the Gift details page show it. */
data class ChatGift(val title: String, val image: Int, val coins: String, val id: String) {
    companion object {
        fun from(message: Messages): ChatGift {
            val coins = message.message?.trim()?.toDoubleOrNull()?.toInt()
            // Older messages have no gift name: matched by price, else just "Gift".
            val gift = GiftCatalog.named(message.giftName) ?: GiftCatalog.byPrice(coins)
            val quantity = message.giftQuantity?.toIntOrNull() ?: 1
            val name = gift?.name ?: "Gift"
            return ChatGift(
                title = if (quantity > 1) "$name x$quantity" else name,
                image = gift?.image ?: R.drawable.ic_gift_filled_pink,
                coins = coins?.toString() ?: message.message.orEmpty(),
                id = message.giftId.orEmpty()
            )
        }
    }
}
