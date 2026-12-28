package com.app.hihlo.ui.profile.feed

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentProfileFeedBinding
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel.Companion.TAB_CLIPS
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel.Companion.TAB_POSTS
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel.Companion.TAB_REPOSTS
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel.Companion.TAB_SAVED
import com.app.hihlo.ui.profile.saved.SavedFragment
import com.app.hihlo.ui.reels.fragment.ReelsFragment
import com.app.hihlo.utils.keepBelowStatusBar
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A Post, Clip, Repost or Saved item opened from a profile's grid (Ajay 2026-12-26): Back and the
 * tab pills Post / Clips / Repost / Saved stay on top, so the user moves between that person's
 * lists without going back. Saved is there on the own profile only. The tabs and the chips at the
 * bottom (All / Posts / Clips / Thoughts, on the Post tab All / Photos / Videos / Thoughts) change
 * by a tap only, never by a sideways swipe (Ajay 2026-12-28).
 *
 * The pills lie over the page. The lists ([SavedFragment]) start under them and scroll away
 * behind them; the Clips player ([ReelsFragment]) keeps that strip black. The page reaches the
 * bottom of the screen: the lists run on behind the phone's own buttons under a light shade
 * (Ajay 2026-12-27), a clip still ends above the buttons.
 */
class ProfileFeedFragment : Fragment() {

    companion object {
        const val ARG_USER_ID = "userId"
        const val ARG_IS_MY_PROFILE = "isMyProfile"
        const val ARG_TAB = "tab"
        const val ARG_START_ID = "startId"
        const val ARG_START_CLIP = "startClip"

        /** Height of the strip with the pills: 7sdp + 25.6sdp + about 4sdp under them. */
        fun headerHeight(res: android.content.res.Resources) =
            res.getDimensionPixelSize(com.intuit.sdp.R.dimen._37sdp)

        /** Only the page of [ARG_TAB], with its name on top instead of the tabs. */
        const val ARG_ALONE = "alone"

        /**
         * My Saved or Reposts list from its top, nothing else (Settings > Saved / Reposts,
         * Ajay 2026-12-28).
         */
        fun myArgs(myUserId: String, tab: Int) = args(myUserId, "1", tab, null, false).apply { putBoolean(ARG_ALONE, true) }

        /** [startId] = the tapped item; [startClip] = it is a clip (Reposts and Saved mix both kinds). */
        fun args(userId: String, isMyProfile: String, tab: Int, startId: Int?, startClip: Boolean) = Bundle().apply {
            putString(ARG_USER_ID, userId)
            putString(ARG_IS_MY_PROFILE, isMyProfile)
            putInt(ARG_TAB, tab)
            if (startId != null) putInt(ARG_START_ID, startId)
            putBoolean(ARG_START_CLIP, startClip)
        }
    }

    private val feed: ProfileFeedViewModel by viewModels()
    private val alone by lazy { requireArguments().getBoolean(ARG_ALONE) }
    private var _binding: FragmentProfileFeedBinding? = null
    private val binding get() = _binding!!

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
        if (alone) return showAlone()
        binding.feedTabs.setItems(
            listOfNotNull(
                PillBar.Item(R.drawable.ic_feed_photo, "Post", 15.4f, iconGap = 3f),
                PillBar.Item(R.drawable.ic_feed_clips, "Clips", 14.8f, iconGap = 3f),
                PillBar.Item(R.drawable.ic_profile_tab_repost, "Repost", 15f),
                PillBar.Item(R.drawable.ic_saved_outline, "Saved", 13.7f, iconWidth = 0.75f, iconGap = 4f).takeIf { feed.isMine }
            )
        )
        // Four tabs start a little closer to Back (Ajay's Saved screenshots, 2026-12-27).
        if (feed.isMine) binding.feedTabs.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart = (42.6f * resources.getDimension(com.intuit.sdp.R.dimen._1sdp)).roundToInt()
        }
        binding.feedTabs.onPillClick = ::goTo

        binding.feedPager.adapter = Pages()
        binding.feedPager.isUserInputEnabled = false
        // The chips of a list don't slide away with it: they stay in their place on the screen.
        binding.feedPager.setPageTransformer { page, position ->
            childFragmentManager.fragments.forEach {
                if (it is SavedFragment && it.view?.parent === page) it.holdFeedChips(-position * page.width)
            }
        }
        binding.feedPager.setCurrentItem(feed.currentTab, false)
        showAt(feed.currentTab.toFloat())
        binding.feedPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                showAt(position + positionOffset)
            }

            override fun onPageSelected(position: Int) {
                feed.currentTab = position
                feed.ensureLoaded(requireContext(), position)
            }
        })
    }

    private fun showAlone() {
        val reposts = feed.currentTab == TAB_REPOSTS
        binding.feedTabs.visibility = View.GONE
        binding.feedTitle.visibility = View.VISIBLE
        binding.feedTitleText.text = if (reposts) "Reposts" else "Saved"
        binding.feedTitleIcon.setImageResource(if (reposts) R.drawable.ic_profile_tab_repost else R.drawable.ic_saved_outline)
        binding.feedPager.adapter = Pages()
        binding.feedPager.isUserInputEnabled = false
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

    /**
     * [at] = the tab on screen, in between while sliding. Four labels don't fit in one row: on
     * Post and Clips the last tab is only its icon, on Repost and Saved the first one is.
     */
    private fun showAt(at: Float) {
        val tabs = _binding?.feedTabs ?: return
        tabs.setSelected(at)
        if (!feed.isMine) return
        val right = (at - TAB_CLIPS).coerceIn(0f, 1f)
        tabs.setOpen(TAB_POSTS, 1f - right)
        tabs.setOpen(TAB_SAVED, right)
    }

    private inner class Pages : FragmentStateAdapter(childFragmentManager, viewLifecycleOwner.lifecycle) {
        override fun getItemCount() = if (alone) 1 else if (feed.isMine) 4 else 3

        override fun createFragment(position: Int): Fragment {
            val tab = if (alone) feed.currentTab else position
            val page = if (tab == TAB_CLIPS) ReelsFragment().apply {
                arguments = Bundle().apply { putString("from", "profile") }
            } else SavedFragment().apply { arguments = listArgs(tab) }
            page.requireArguments().putBoolean(ProfileFeedViewModel.ARG_IN_FEED, true)
            return page
        }
    }

    private fun listArgs(tab: Int): Bundle {
        val a = requireArguments()
        // Only the tapped item is a start place; the other tabs start at their top.
        val startId = if (a.getInt(ARG_TAB) == tab && a.containsKey(ARG_START_ID)) a.getInt(ARG_START_ID) else null
        val mode = when {
            tab == TAB_POSTS -> SavedFragment.MODE_PROFILE_POSTS
            tab == TAB_REPOSTS && feed.isMine -> SavedFragment.MODE_REPOSTS
            tab == TAB_REPOSTS -> SavedFragment.MODE_OTHER_REPOSTS
            else -> null
        }
        return SavedFragment.args(mode, startId, a.getBoolean(ARG_START_CLIP))
    }
}
