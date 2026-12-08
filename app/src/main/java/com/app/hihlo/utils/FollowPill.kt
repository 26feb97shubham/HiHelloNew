package com.app.hihlo.utils

import android.widget.TextView
import com.app.hihlo.R

/**
 * Sets the outlined Follow pill (Reels + Home feed, style FollowPillText) to
 * "Follow" or "Following". Same outline for both states, like the reference design.
 */
fun TextView.showFollowState(following: Boolean) {
    setText(if (following) R.string.follow_pill_following else R.string.follow_pill_follow)
}
