package com.app.hihlo.ui.profile.fragment.profile_view_pager

import com.app.hihlo.R
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.app.hihlo.databinding.AdapterShowMediaViewPagerBinding
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.ui.common.EmptyState
import com.app.hihlo.ui.profile.adapter.AdapterProfileMedia
import com.app.hihlo.ui.profile.fragment.PaginatingFragment

/**
 * Reposts tab (Ajay 2026-12-14). The backend has no "my reposts" list yet (RepostStore keeps
 * only ids + captions on the phone, not the posts), so the grid is empty and the tab shows
 * the "No reposts yet" empty state. When the API exists, fill [reposts] from it; the empty
 * state then hides by itself as soon as the grid has items.
 */
class ProfileRepostsFragment : Fragment(), PaginatingFragment {

    private var _binding: AdapterShowMediaViewPagerBinding? = null
    private val binding get() = _binding!!
    private val reposts = Posts()

    companion object {
        fun newInstance(isMyProfile: String) = ProfileRepostsFragment().apply {
            arguments = Bundle().apply { putString("isMyProfile", isMyProfile) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = AdapterShowMediaViewPagerBinding.inflate(inflater, container, false)
        val isMine = arguments?.getString("isMyProfile") == "1"
        val adapter = AdapterProfileMedia(reposts) { }
        com.app.hihlo.ui.profile.fragment.lockProfileGrid(binding.showMediaRecycler)
        binding.showMediaRecycler.adapter = adapter
        adapter.registerAdapterDataObserver(com.app.hihlo.ui.profile.fragment.pagerHeightObserver(this))
        EmptyState.bind(
            binding.emptyState, R.drawable.ic_profile_tab_repost, R.string.empty_reposts_title,
            if (isMine) R.string.empty_reposts_subtitle else null
        )
        EmptyState.follow(binding.emptyState, adapter)
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
    }

    override fun onParentScrolledToBottom() = Unit

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
