package com.app.hihlo.ui.profile.adapter

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfilePostsFragment
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfileReelsFragment
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfileRepostsFragment
import com.app.hihlo.ui.signUpToHome.LoginResponse

class AdapterProfileMediaViewPager(
    fragment: Fragment,
    val reels: Posts,
    val posts: Posts,
    val isMyProfile: String,
    val userId: String
) : FragmentStateAdapter(fragment) {

    /**
     * Pages: 0 Posts, 1 Clips, 2 Reposts (Ajay 2026-12-14), 3 Saved.
     * Saved is your own only (Ajay, 2026-12-09).
     */
    val showSaved: Boolean = isMyProfile == "1" || run {
        val me = fragment.context?.let {
            Preferences.getCustomModelPreference<LoginResponse>(it, LOGIN_DATA)?.payload?.userId?.toString()
        }
        me != null && me == userId
    }

    override fun getItemCount(): Int = if (showSaved) 4 else 3

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> ProfilePostsFragment.newInstance(posts, isMyProfile, userId)
            1 -> ProfileReelsFragment.newInstance(reels, isMyProfile, userId)
            // Your own profile: Reposts and Saved are the Settings Reposts / Saved page itself
            // (chips All / Posts / Clips / Thoughts, swipe, every action; Ajay 2026-12-17).
            // Others' profiles: Reposts stays the grid (no API for someone else's reposts).
            2 -> if (showSaved) com.app.hihlo.ui.profile.saved.SavedFragment.newProfileTab(reposts = true)
                 else ProfileRepostsFragment.newInstance(isMyProfile)
            3 -> com.app.hihlo.ui.profile.saved.SavedFragment.newProfileTab(reposts = false)
            else -> throw IllegalStateException("Invalid position $position")
        }
    }

}
