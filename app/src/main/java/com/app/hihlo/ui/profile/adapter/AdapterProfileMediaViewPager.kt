package com.app.hihlo.ui.profile.adapter

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfilePostsFragment
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfileReelsFragment
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfileSavedFragment
import com.app.hihlo.ui.signUpToHome.LoginResponse

class AdapterProfileMediaViewPager(
    fragment: Fragment,
    val reels: Posts,
    val posts: Posts,
    val isMyProfile: String,
    val userId: String
) : FragmentStateAdapter(fragment) {

    /** Saved is your own only (Ajay, 2026-12-09): page 2 on your profile. */
    val showSaved: Boolean = isMyProfile == "1" || run {
        val me = fragment.context?.let {
            Preferences.getCustomModelPreference<LoginResponse>(it, LOGIN_DATA)?.payload?.userId?.toString()
        }
        me != null && me == userId
    }

    override fun getItemCount(): Int = if (showSaved) 3 else 2

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> ProfilePostsFragment.newInstance(posts, isMyProfile, userId)
            1 -> ProfileReelsFragment.newInstance(reels, isMyProfile, userId)
            2 -> ProfileSavedFragment()
            else -> throw IllegalStateException("Invalid position $position")
        }
    }

}
