package com.app.hihlo.ui.profile.feed

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentProfileFeedBinding
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.ui.home.fragment.UserPostListFragment
import com.app.hihlo.ui.home.fragment.UserPostListFragmentArgs
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel.Companion.TAB_CLIPS
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel.Companion.TAB_POSTS
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel.Companion.TAB_REPOSTS
import com.app.hihlo.ui.profile.saved.SavedFragment
import com.app.hihlo.ui.reels.fragment.ReelsFragment
import com.app.hihlo.utils.keepBelowStatusBar
import kotlin.math.abs

/**
 * A Post, Clip or Repost opened from any profile's grid (Ajay 2026-12-26): Back and the tabs
 * Post / Clips / Repost stay on top, so the user moves between that person's three lists by a
 * tap or a sideways swipe without going back. Each tab is the page that opened before:
 * [UserPostListFragment], the Clips player [ReelsFragment] and the Reposts list [SavedFragment].
 */
class ProfileFeedFragment : Fragment() {

    companion object {
        const val ARG_USER_ID = "userId"
        const val ARG_IS_MY_PROFILE = "isMyProfile"
        const val ARG_TAB = "tab"
        const val ARG_START_ID = "startId"
        const val ARG_START_CLIP = "startClip"

        /** [startId] = the tapped item; [startClip] = it is a clip (Reposts mix both kinds). */
        fun args(userId: String, isMyProfile: String, tab: Int, startId: Int, startClip: Boolean) = Bundle().apply {
            putString(ARG_USER_ID, userId)
            putString(ARG_IS_MY_PROFILE, isMyProfile)
            putInt(ARG_TAB, tab)
            putInt(ARG_START_ID, startId)
            putBoolean(ARG_START_CLIP, startClip)
        }
    }

    private val feed: ProfileFeedViewModel by viewModels()
    private var _binding: FragmentProfileFeedBinding? = null
    private val binding get() = _binding!!
    /** Where the underline is: 0 Post .. 2 Repost, in between while swiping. */
    private var indicatorAt = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        feed.start(requireContext(), requireArguments())
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentProfileFeedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.keepBelowStatusBar()
        binding.feedBack.setOnClickListener { findNavController().popBackStack() }
        listOf(binding.tabPost, binding.tabClips, binding.tabRepost).forEachIndexed { i, tab ->
            tab.setOnClickListener { goTo(i) }
        }
        binding.feedTabs.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeIndicator() }

        binding.feedPager.adapter = Pages()
        binding.feedPager.setCurrentItem(feed.currentTab, false)
        indicatorAt = feed.currentTab.toFloat()
        showSelected(feed.currentTab)
        binding.feedPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                indicatorAt = position + positionOffset
                placeIndicator()
            }

            override fun onPageSelected(position: Int) {
                feed.currentTab = position
                showSelected(position)
                feed.ensureLoaded(requireContext(), position)
            }
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    /** Slide to the next tab; two tabs away opens straight, so the middle one doesn't flash. */
    private fun goTo(tab: Int) {
        val pager = binding.feedPager
        if (pager.currentItem != tab) pager.setCurrentItem(tab, abs(tab - pager.currentItem) == 1)
    }

    /** Colours only: the underline follows the pages (onPageScrolled), also on a tap. */
    private fun showSelected(tab: Int) {
        val b = binding
        listOf(
            Triple(b.tabPost, b.tabPostIcon, b.tabPostText),
            Triple(b.tabClips, b.tabClipsIcon, b.tabClipsText),
            Triple(b.tabRepost, b.tabRepostIcon, b.tabRepostText)
        ).forEachIndexed { i, (box, icon, text) ->
            val color = if (i == tab) ContextCompat.getColor(requireContext(), R.color.theme) else Color.WHITE
            box.isSelected = i == tab
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color))
            text.setTextColor(color)
        }
    }

    private fun placeIndicator() {
        val b = _binding ?: return
        val column = b.feedTabs.width / 3f
        b.feedIndicator.translationX = column * indicatorAt + (column - b.feedIndicator.layoutParams.width) / 2f
    }

    private inner class Pages : FragmentStateAdapter(childFragmentManager, viewLifecycleOwner.lifecycle) {
        override fun getItemCount() = 3

        override fun createFragment(position: Int): Fragment {
            val page = when (position) {
                TAB_POSTS -> UserPostListFragment().apply {
                    // The list itself comes from ProfileFeedViewModel.
                    arguments = UserPostListFragmentArgs(arrayOf(), Posts(), "profile", "0").toBundle()
                }
                TAB_CLIPS -> ReelsFragment().apply {
                    arguments = Bundle().apply { putString("from", "profile") }
                }
                else -> SavedFragment().apply { arguments = repostArgs() }
            }
            page.requireArguments().putBoolean(ProfileFeedViewModel.ARG_IN_FEED, true)
            return page
        }
    }

    private fun repostArgs(): Bundle {
        val a = requireArguments()
        // Only a tapped repost is a start place; from the other tabs the list starts at its top.
        val startId = if (a.getInt(ARG_TAB) == TAB_REPOSTS) a.getInt(ARG_START_ID) else null
        val startClip = a.getBoolean(ARG_START_CLIP)
        return if (feed.isMine) SavedFragment.args(reposts = true, startId = startId, startClip = startClip)
        else SavedFragment.otherArgs(startId, startClip)
    }
}
