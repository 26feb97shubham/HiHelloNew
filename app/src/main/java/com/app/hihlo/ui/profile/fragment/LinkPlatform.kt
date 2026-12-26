package com.app.hihlo.ui.profile.fragment

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.util.Patterns
import android.widget.ImageView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.net.toUri
import com.app.hihlo.R
import com.app.hihlo.utils.ProfileLinkItem
import com.bumptech.glide.Glide

/** What can be linked, in the order of the sheet. [base] turns a bare username into a link. */
enum class LinkPlatform(
    val key: String,
    val label: String,
    val icon: Int,
    val hint: String,
    val note: String = "Paste your profile link.",
    val hosts: List<String> = emptyList(),
    private val base: String = "",
    /** [icon] filling a whole circle, for the button on a profile. */
    val roundIcon: Int = icon
) {
    INSTAGRAM("instagram", "Instagram", R.drawable.ic_link_instagram, "instagram.com/username",
        hosts = listOf("instagram.com", "instagr.am"), base = "instagram.com/"),
    YOUTUBE("youtube", "YouTube", R.drawable.ic_link_youtube, "youtube.com/@username",
        hosts = listOf("youtube.com", "youtu.be"), base = "youtube.com/@", roundIcon = R.drawable.ic_link_youtube_round),
    FACEBOOK("facebook", "Facebook", R.drawable.ic_link_facebook, "facebook.com/username",
        hosts = listOf("facebook.com", "fb.com", "fb.me", "fb.watch"), base = "facebook.com/"),
    WHATSAPP("whatsapp", "WhatsApp", R.drawable.ic_link_whatsapp, "wa.me/919876543210",
        note = "Paste your WhatsApp link.", hosts = listOf("wa.me", "whatsapp.com"), base = "wa.me/", roundIcon = R.drawable.ic_link_whatsapp_round),
    X("x", "X", R.drawable.ic_link_x, "x.com/username",
        hosts = listOf("x.com", "twitter.com"), base = "x.com/", roundIcon = R.drawable.ic_link_x_round),
    TELEGRAM("telegram", "Telegram", R.drawable.ic_link_telegram, "t.me/username",
        hosts = listOf("t.me", "telegram.me", "telegram.dog"), base = "t.me/"),
    LINKEDIN("linkedin", "LinkedIn", R.drawable.ic_link_linkedin, "linkedin.com/in/username",
        hosts = listOf("linkedin.com", "lnkd.in"), base = "linkedin.com/in/", roundIcon = R.drawable.ic_link_linkedin_round),
    WEBSITE("web", "Website", R.drawable.ic_link_website, "www.example.com", note = "Paste your website link."),
    OTHER("other", "Other", R.drawable.ic_link_other, "www.example.com", note = "Paste any link.");

    /** The link to keep, or null when [typed] is not a link of this platform. */
    fun toUrl(typed: String): String? {
        val hasScheme = typed.startsWith("http://", true) || typed.startsWith("https://", true)
        if (!hasScheme && base.isNotEmpty()) {
            if (this == WHATSAPP) {
                // wa.me takes the full number, digits only.
                val number = typed.filterNot { it in "+ -()" }
                if (number.length in 8..15 && number.all { it.isDigit() }) return "https://$base$number"
            }
            val username = typed.removePrefix("@")
            if (this != WHATSAPP && hosts.none { username.startsWith(it, true) || username.startsWith("www.", true) } &&
                username.matches(Regex("[A-Za-z0-9._-]+"))
            ) return "https://$base$username"
        }
        val url = if (hasScheme) typed else "https://$typed"
        if (!Patterns.WEB_URL.matcher(url).matches()) return null
        val host = url.toUri().host?.lowercase() ?: return null
        if (hosts.isEmpty()) return url
        val ours = hosts.any { host == it || host.endsWith(".$it") }
        // Only the site itself is nobody's profile.
        val hasPath = url.toUri().let { !it.path.isNullOrBlank() && it.path != "/" || it.query != null }
        return url.takeIf { ours && hasPath }
    }

    companion object {
        /** Links saved before this sheet can be of a kind it has no row for: those count as "Other". */
        fun of(link: ProfileLinkItem): LinkPlatform =
            if (link.customImageUri != null) OTHER else entries.firstOrNull { it.key == link.iconType } ?: OTHER
    }
}

/** instagram.com/name; a website keeps its www. */
fun ProfileLinkItem.shownUrl(): String {
    val shown = url.removePrefix("https://").removePrefix("http://").removeSuffix("/")
    return if (LinkPlatform.of(this).hosts.isEmpty()) shown else shown.removePrefix("www.")
}

fun ProfileLinkItem.photo(context: Context): Bitmap? {
    val uri = customImageUri?.toUri() ?: return null
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
}

fun ImageView.showRound(photo: Bitmap) {
    val side = minOf(photo.width, photo.height)
    val square = if (photo.width == photo.height) photo else ThumbnailUtils.extractThumbnail(photo, side, side)
    setImageDrawable(RoundedBitmapDrawableFactory.create(resources, square).apply { isCircular = true })
}

/** The logo of the link, or the photo of an "Other" one (on this phone or on the server). */
fun ImageView.showLinkIcon(kind: LinkPlatform, link: ProfileLinkItem?, round: Boolean = false) {
    val logo = if (round) kind.roundIcon else kind.icon
    if (link?.customImageUri?.startsWith("http") == true) {
        Glide.with(this).load(link.customImageUri).placeholder(logo).error(logo).circleCrop().into(this)
        return
    }
    Glide.with(this).clear(this)
    val photo = link?.photo(context)
    if (photo != null) showRound(photo) else setImageResource(logo)
}
