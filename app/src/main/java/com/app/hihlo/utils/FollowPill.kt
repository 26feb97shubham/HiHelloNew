package com.app.hihlo.utils

import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.app.hihlo.R

/**
 * Sets the outlined Follow pill (Reels + Home feed, style FollowPillText) to
 * "Follow" or "Following". Same outline for both states, like the reference design.
 */
fun TextView.showFollowState(following: Boolean) {
    setText(if (following) R.string.follow_pill_following else R.string.follow_pill_follow)
}

/**
 * The pill of the Followers / Following rows and of the Search results (adapter_followers.xml):
 * outlined white "Follow", or dark grey filled "Following" / "Requested".
 */
fun TextView.showFollowListPill(isFollowing: Boolean, isRequested: Boolean) {
    val grey = isFollowing || isRequested
    text = if (isRequested) "Requested" else if (grey) "Following" else "Follow"
    setBackgroundResource(if (grey) R.drawable.bg_follow_list_following else R.drawable.bg_follow_list_follow)
    textSize = if (grey) 11f else 14f
    typeface = ResourcesCompat.getFont(context, if (grey) R.font.app_font_semibold else R.font.app_font_bold)
    layoutParams = layoutParams.apply {
        width = resources.getDimensionPixelSize(
            if (grey) com.intuit.sdp.R.dimen._60sdp else com.intuit.sdp.R.dimen._59sdp
        )
        height = resources.getDimensionPixelSize(
            if (grey) com.intuit.sdp.R.dimen._23sdp else com.intuit.sdp.R.dimen._21sdp
        )
    }
}
