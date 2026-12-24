package com.app.hihlo.utils

import com.app.hihlo.R

/**
 * The gifts of the gift sheet (SendCoinsBottomSheetFragment), for places that show a gift by its
 * coins, like gift notifications. send-gift only sends coins, so a notification is matched to
 * its gift by name in the text, else by the coin price.
 */
object GiftCatalog {
    data class Gift(val emoji: String, val name: String, val price: Int, val image: Int)

    val gifts = listOf(
        Gift("🌹", "Rose", 1, R.drawable.img_gift_rose),
        Gift("❤️", "Heart", 5, R.drawable.img_gift_heart),
        Gift("🍫", "Chocolate", 10, R.drawable.img_gift_chocolate),
        Gift("☕", "Coffee", 20, R.drawable.img_gift_coffee),
        Gift("🧸", "Teddy", 50, R.drawable.img_gift_teddy),
        Gift("💐", "Bouquet", 100, R.drawable.img_gift_bouquet),
        Gift("🎂", "Cake", 200, R.drawable.img_gift_cake),
        Gift("💎", "Diamond", 500, R.drawable.img_gift_diamond),
        Gift("👑", "Crown", 1000, R.drawable.img_gift_crown),
        Gift("🚀", "Rocket", 2000, R.drawable.img_gift_rocket),
        Gift("🏰", "Castle", 5000, R.drawable.img_gift_castle),
        Gift("🌟", "Superstar", 10000, R.drawable.img_gift_superstar)
    )

    /** Gift named in [text] ("... sent you a Rose"), if any. */
    fun namedIn(text: String?): Gift? {
        if (text.isNullOrBlank()) return null
        return gifts.firstOrNull { Regex("\\b${it.name}\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) }
    }

    /** Gift with exactly this [name], as stored with a chat gift. */
    fun named(name: String?): Gift? = gifts.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Gift whose price is exactly [coins]. */
    fun byPrice(coins: Int?): Gift? = coins?.let { c -> gifts.firstOrNull { it.price == c } }
}
