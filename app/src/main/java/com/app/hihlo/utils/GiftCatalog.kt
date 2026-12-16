package com.app.hihlo.utils

/**
 * The gifts of the gift sheet (SendCoinsBottomSheetFragment), for places that show a gift by its
 * coins, like gift notifications. send-gift only sends coins, so a notification is matched to
 * its gift by name in the text, else by the coin price.
 */
object GiftCatalog {
    data class Gift(val emoji: String, val name: String, val price: Int)

    val gifts = listOf(
        Gift("🌹", "Rose", 1), Gift("❤️", "Heart", 5),
        Gift("🍫", "Chocolate", 10), Gift("☕", "Coffee", 20),
        Gift("🧸", "Teddy", 50), Gift("💐", "Bouquet", 100),
        Gift("🎂", "Cake", 200), Gift("💎", "Diamond", 500),
        Gift("👑", "Crown", 1000), Gift("🚀", "Rocket", 2000),
        Gift("🏰", "Castle", 5000), Gift("🌟", "Superstar", 10000)
    )

    /** Gift named in [text] ("... sent you a Rose"), if any. */
    fun namedIn(text: String?): Gift? {
        if (text.isNullOrBlank()) return null
        return gifts.firstOrNull { Regex("\\b${it.name}\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) }
    }

    /** Gift whose price is exactly [coins]. */
    fun byPrice(coins: Int?): Gift? = coins?.let { c -> gifts.firstOrNull { it.price == c } }
}
