package com.app.hihlo.utils

/**
 * A username as shown on screen, with one "@" in front. Some accounts have the "@" in their saved
 * username and some don't, so never write "@$username" by hand. Empty when there is no username.
 */
fun atUsername(username: String?): String {
    val name = username?.trim()?.trimStart('@').orEmpty()
    return if (name.isEmpty()) "" else "@$name"
}
