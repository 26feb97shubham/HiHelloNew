package com.app.hihlo.ui.repost

import android.widget.ImageView
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.ViewRepostHeaderBinding
import com.app.hihlo.model.home.response.Reposter
import com.bumptech.glide.Glide

/**
 * Header of a reposted post (Home) or clip (Clips), Ajay 2026-12-26: photos and names of who
 * reposted and of the original author, with the date of the original. No city / country.
 */
object RepostHeader {

    /** The original author. */
    class Author(
        val id: Int?,
        val name: String?,
        val image: String?,
        val verified: Boolean,
        /** "1" = online, "2" / "3" = offline. */
        val status: String?,
    )

    fun nameOf(by: Reposter?): String? =
        by?.name?.takeIf { it.isNotBlank() } ?: by?.username?.takeIf { it.isNotBlank() }

    /** [time] = age of the original post, "" = not known. */
    fun bind(
        b: ViewRepostHeaderBinding, by: Reposter, author: Author, time: String,
        openReposter: () -> Unit, openAuthor: () -> Unit,
    ) {
        val sameAsAuthor = by.user_id != null && by.user_id == author.id
        b.reposterName.text = nameOf(by).orEmpty()
        b.authorName.text = author.name.orEmpty()
        b.reposterTick.isVisible = by.is_creator?.let { it == 1 }
            ?: ((sameAsAuthor && author.verified) || KnownPeople.isVerified(b.root.context, by.user_id))
        b.authorTick.isVisible = author.verified
        b.timeIcon.isVisible = time.isNotEmpty()
        b.time.isVisible = time.isNotEmpty()
        b.time.text = time
        photo(b.reposterImage, by.profile_image)
        photo(b.authorImage, author.image)
        // The server does not send the reposter's tick and online state yet: known from their own
        // posts in the feed (KnownPeople), or when they are the author.
        dot(b.reposterStatus, by.user_live_status ?: author.status.takeIf { sameAsAuthor } ?: KnownPeople.statusOf(by.user_id))
        dot(b.authorStatus, author.status)
        listOf(b.reposterImage, b.reposterRow).forEach { it.setOnClickListener { openReposter() } }
        listOf(b.authorImage, b.authorRow).forEach { it.setOnClickListener { openAuthor() } }
    }

    private fun photo(view: ImageView, url: String?) {
        Glide.with(view)
            .load(url)
            .override(120, 120)
            .placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder)
            .into(view)
    }

    private fun dot(view: ImageView, status: String?) {
        val icon = when (status) {
            "1" -> R.drawable.online_status_green
            "2", "3" -> R.drawable.offline_status_red
            else -> null
        }
        view.isVisible = icon != null
        if (icon != null) view.setImageResource(icon)
    }
}
