package com.app.hihlo.ui.profile.fragment.profile_view_pager

import com.app.hihlo.R
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.app.hihlo.databinding.AdapterShowMediaViewPagerBinding
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.ui.profile.adapter.AdapterProfileMedia
import com.app.hihlo.ui.profile.fragment.PaginatingFragment
import com.app.hihlo.utils.SavedStore

/**
 * Saved tab on your own profile (Ajay, 2026-12-09): the posts you saved from a post's
 * three-line menu, newest first, in the same grid as Posts. Tap opens the Saved page (same as
 * Settings > Saved) at that item. Kept on the phone ([SavedStore]) until the backend has a save API.
 */
class ProfileSavedFragment : Fragment(), PaginatingFragment {

    private var _binding: AdapterShowMediaViewPagerBinding? = null
    private val binding get() = _binding!!
    private val saved = Posts()
    private lateinit var adapter: AdapterProfileMedia

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = AdapterShowMediaViewPagerBinding.inflate(inflater, container, false)
        adapter = AdapterProfileMedia(saved) { position -> open(position) }
        com.app.hihlo.ui.profile.fragment.lockProfileGrid(binding.showMediaRecycler)
        binding.showMediaRecycler.adapter = adapter
        adapter.registerAdapterDataObserver(com.app.hihlo.ui.profile.fragment.pagerHeightObserver(this))
        // Empty state (Ajay 2026-12-14); reload() shows it only when nothing is saved.
        com.app.hihlo.ui.common.EmptyState.bind(
            binding.emptyState, R.drawable.ic_profile_tab_saved, R.string.empty_saved_title,
            R.string.empty_saved_subtitle
        )
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        reload()
        (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
    }

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    private fun reload() {
        val b = _binding ?: return
        // Saved Clips show only on the Settings > Saved page; this tab stays posts only (Ajay 2026-12-17).
        val items = SavedStore.list(requireContext()).filter { it.savedKind != SavedStore.KIND_CLIP }
        saved.data.clear()
        saved.data.addAll(items)
        adapter.notifyDataSetChanged()
        b.emptyState.root.isVisible = items.isEmpty()
    }

    /**
     * Tap opens the Saved page (same as Settings > Saved, Ajay 2026-12-17 videos): All / Posts /
     * Clips / Thoughts with swipe, every saved item, Clip / Post / Thought labels, full-width
     * cards, every button working. It starts at the tapped item.
     */
    private fun open(position: Int) {
        val item = saved.data.getOrNull(position) ?: return
        try {
            findNavController().navigate(
                R.id.savedFragment,
                com.app.hihlo.ui.profile.saved.SavedFragment.args(
                    reposts = false, startId = item.id, startClip = item.savedKind == SavedStore.KIND_CLIP
                )
            )
        } catch (e: Exception) {
            android.util.Log.e("ProfileSaved", "open Saved page failed", e)
        }
    }

    /** Everything is loaded at once; nothing to page. */
    override fun onParentScrolledToBottom() = Unit

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
