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

    /** [time] = age of the original post, "" = not known. [onClip]: lights without the black ring. */
    fun bind(
        b: ViewRepostHeaderBinding, by: Reposter, author: Author, time: String,
        openReposter: () -> Unit, openAuthor: () -> Unit, onClip: Boolean = false,
    ) {
        val sameAsAuthor = by.user_id != null && by.user_id == author.id
        b.reposterName.text = nameOf(by).orEmpty()
        b.authorName.text = author.name.orEmpty()
        b.authorTick.isVisible = author.verified
        b.timeIcon.isVisible = time.isNotEmpty()
        b.time.isVisible = time.isNotEmpty()
        b.time.text = time
        photo(b.reposterImage, by.profile_image)
        photo(b.authorImage, author.image)
        // The server does not send the reposter's tick and online state yet, and some lists not the
        // author's either: known from their posts in the feed, or asked from their profile.
        fun showPeople() {
            val authorStatus = known(author.status) ?: KnownPeople.statusOf(author.id)
            val reposterStatus = known(by.user_live_status) ?: authorStatus.takeIf { sameAsAuthor } ?: KnownPeople.statusOf(by.user_id)
            dot(b.reposterStatus, reposterStatus, onClip)
            dot(b.authorStatus, authorStatus, onClip)
            b.reposterTick.isVisible = by.is_creator?.let { it == 1 }
                ?: ((sameAsAuthor && author.verified) || KnownPeople.isVerified(b.root.context, by.user_id))
        }
        showPeople()
        // A reused card can show another post by the time the answer comes.
        b.root.setTag(R.id.reposterStatus, by)
        val missing = listOfNotNull(
            by.user_id.takeIf { !b.reposterStatus.isVisible },
            author.id.takeIf { !b.authorStatus.isVisible }
        ).distinct()
        for (id in missing) KnownPeople.ask(id) {
            if (b.root.getTag(R.id.reposterStatus) === by) showPeople()
        }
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

    private fun known(status: String?) = status?.takeIf { it == "1" || it == "2" || it == "3" }

    private fun dot(view: ImageView, status: String?, onClip: Boolean) {
        val icon = when (status) {
            "1" -> if (onClip) R.drawable.clip_status_online else R.drawable.online_status_green
            "2", "3" -> if (onClip) R.drawable.clip_status_offline else R.drawable.offline_status_red
            else -> null
        }
        view.isVisible = icon != null
        if (icon != null) view.setImageResource(icon)
    }
}
