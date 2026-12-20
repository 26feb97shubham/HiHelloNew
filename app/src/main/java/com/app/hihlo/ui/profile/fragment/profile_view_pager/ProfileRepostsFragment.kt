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
import androidx.navigation.fragment.findNavController
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.app.hihlo.utils.RepostedStore
import com.app.hihlo.utils.SavedStore

/**
 * Profile Reposts AND Saved tabs (Ajay 2026-12-18, replaces the PR 220 inline cards): the same
 * 3-column grid as the Posts tab, each tile with its type icon (Clip / Post / Thought). Tap
 * opens the Settings Reposts / Saved page at that item. [saved] = Saved tab: the copy on this
 * phone ([SavedStore]) shows at once, then the server list (fetch-saved-content, Ajay
 * 2026-12-19) replaces it, page 1 first and the next page when the profile reaches the bottom.
 *
 * Reposts tab. YOUR profile: what you reposted, newest first, posts + Clips + Thoughts, from
 * GET my-reposts (Ajay 2026-12-20) through [RepostedStore] (the same list as Settings >
 * Reposts; the phone copy shows at once). Tap opens the Reposts page at that item.
 * Someone else's profile: the "reposts" block of GET profile-detail/{id} (Ajay 2026-12-20),
 * page 1 first, the next page when the profile reaches the bottom.
 */
class ProfileRepostsFragment : Fragment(), PaginatingFragment {

    private var _binding: AdapterShowMediaViewPagerBinding? = null
    private val binding get() = _binding!!
    private val reposts = Posts()
    private lateinit var adapter: AdapterProfileMedia
    private val isMine get() = arguments?.getString("isMyProfile") == "1"
    private val saved get() = arguments?.getBoolean("saved") == true

    companion object {
        /** Reposts per profile-detail page on someone else's profile. */
        private const val OTHERS_LIMIT = 10

        fun newInstance(isMyProfile: String, saved: Boolean = false, userId: String? = null) = ProfileRepostsFragment().apply {
            arguments = Bundle().apply {
                putString("isMyProfile", isMyProfile)
                putBoolean("saved", saved)
                putString("userId", userId)
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = AdapterShowMediaViewPagerBinding.inflate(inflater, container, false)
        adapter = AdapterProfileMedia(reposts, typeBadges = true) { position -> open(position) }
        com.app.hihlo.ui.profile.fragment.lockProfileGrid(binding.showMediaRecycler)
        binding.showMediaRecycler.adapter = adapter
        adapter.registerAdapterDataObserver(com.app.hihlo.ui.profile.fragment.pagerHeightObserver(this))
        if (saved) EmptyState.bind(
            binding.emptyState, R.drawable.ic_profile_tab_saved, R.string.empty_saved_all_title,
            R.string.empty_saved_all_subtitle
        ) else EmptyState.bind(
            binding.emptyState, R.drawable.ic_profile_tab_repost, R.string.empty_reposts_title,
            if (isMine) R.string.empty_reposts_all_subtitle else null
        )
        EmptyState.follow(binding.emptyState, adapter)
        // Own Reposts tab: the profile's server reposts list arrived (RepostedStore).
        if (!saved && isMine) RepostedStore.addListener(onRepostsChanged)
        return binding.root
    }

    private val onRepostsChanged: () -> Unit = {
        if (_binding != null) {
            reload()
            (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
        // Own Reposts tab: my-reposts again (reposts made / undone elsewhere); the grid redraws
        // through the store listener only when the list changed. At most every 20 s.
        if (!saved && isMine) {
            val ctx = requireContext().applicationContext
            viewLifecycleOwner.lifecycleScope.launch { RepostedStore.syncFromServer(ctx, minGapMs = 20_000L) }
        }
        (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
        // Saved tab: read the server list again from page 1 on every return (saves made elsewhere).
        if (saved && isMine) {
            serverPage = 0
            serverHasNext = true
            serverItems.clear()
            serverKeys.clear()
            loadSavedPage(first = true)
        }
    }

    // ── Saved tab: server list (fetch-saved-content) ─────────────────────────────────────

    private var serverPage = 0
    private var serverHasNext = true
    private var serverLoading = false
    private var loadJob: kotlinx.coroutines.Job? = null
    private val serverItems = mutableListOf<com.app.hihlo.model.get_profile.Data>()
    private val serverKeys = HashSet<String>()

    private fun keyOf(d: com.app.hihlo.model.get_profile.Data) = "${d.id}:${d.savedKind == SavedStore.KIND_CLIP}"

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    private fun loadSavedPage(first: Boolean = false) {
        if (_binding == null) return
        if (first) loadJob?.cancel() else if (serverLoading || !serverHasNext) return
        serverLoading = true
        val ctx = requireContext().applicationContext
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val me = coroutineContext[kotlinx.coroutines.Job]
            try {
                if (first) com.app.hihlo.utils.SaveApi.migrateOnce(ctx)
                val page = com.app.hihlo.utils.SaveApi.fetchPage(ctx, serverPage + 1) ?: return@launch
                serverPage++
                serverHasNext = page.hasNext && page.items.isNotEmpty()
                page.items.forEach { if (serverKeys.add(keyOf(it))) serverItems.add(it) }
                val merged = SavedStore.mergeFromServer(ctx, serverItems.toList(), complete = !serverHasNext)
                if (_binding == null) return@launch
                // Redraw only when the grid really changes (no jump when it is the same).
                if (merged.map(::keyOf) != reposts.data.map(::keyOf)) {
                    reposts.data.clear()
                    reposts.data.addAll(merged)
                    adapter.notifyDataSetChanged()
                    (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
                }
            } finally {
                // A load cancelled by a newer one must not clear the newer one's flag.
                if (loadJob === me) serverLoading = false
            }
        }
    }

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    private fun reload() {
        if (_binding == null) return
        if (!isMine) {
            // Read once per view; Back to this profile keeps what was loaded.
            if (othersPage == 0 && !othersLoading) loadOthers()
            return
        }
        val items = if (saved) SavedStore.list(requireContext()) else RepostedStore.list(requireContext())
        reposts.data.clear()
        reposts.data.addAll(items)
        adapter.notifyDataSetChanged()
    }

    // ── Someone else's profile: profile-detail/{id} "reposts" (Ajay 2026-12-20) ──────────

    private var othersPage = 0
    private var othersTotalPages: Int? = null
    private var othersLoading = false

    /**
     * Next page of their reposts from GET profile-detail/{userId}?page=&limit= (the reposts
     * block pages with the same page number as posts / reels). Same grid + type icons.
     */
    @android.annotation.SuppressLint("NotifyDataSetChanged")
    private fun loadOthers() {
        if (othersLoading) return
        if (othersPage > 0 && (othersTotalPages ?: 1) <= othersPage) return
        val uid = arguments?.getString("userId")?.takeIf { it.isNotBlank() } ?: return
        val token = com.app.hihlo.utils.AccountDeletion.current(requireContext())?.authToken
            ?.takeIf { it.isNotBlank() } ?: return
        othersLoading = true
        val next = othersPage + 1
        viewLifecycleOwner.lifecycleScope.launch {
            val page = try {
                val r = com.app.hihlo.network_call.RetrofitBuilder.apiService
                    .getOtherUserProfile("Bearer $token", uid, next.toString(), OTHERS_LIMIT.toString())
                if (r.status == 1) RepostedStore.parse(r.payload?.reposts, mine = false) else null
            } catch (e: Exception) {
                android.util.Log.e("ProfileReposts", "profile-detail reposts page $next failed", e)
                null
            } finally {
                othersLoading = false
            }
            if (_binding == null || page == null) return@launch
            othersPage = next
            othersTotalPages = page.totalPages
                ?: if (page.items.size >= OTHERS_LIMIT) next + 1 else next
            val known = reposts.data.map { "${it.id}:${it.savedKind}" }.toHashSet()
            val fresh = page.items.filter { known.add("${it.id}:${it.savedKind}") }
            if (fresh.isEmpty() && next > 1) return@launch
            reposts.data.addAll(fresh)
            adapter.notifyDataSetChanged()
            (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
        }
    }

    private fun open(position: Int) {
        val item = reposts.data.getOrNull(position) ?: return
        if (!isMine) {
            // Same view as Settings > Reposts, read-only, at that item.
            com.app.hihlo.ui.profile.saved.SavedFragment.otherItems = reposts.data.toList()
            try {
                findNavController().navigate(
                    R.id.savedFragment,
                    com.app.hihlo.ui.profile.saved.SavedFragment.otherArgs(item.id, item.savedKind == SavedStore.KIND_CLIP)
                )
            } catch (e: Exception) {
                android.util.Log.e("ProfileReposts", "open other Reposts page failed", e)
            }
            return
        }
        try {
            findNavController().navigate(
                R.id.savedFragment,
                com.app.hihlo.ui.profile.saved.SavedFragment.args(
                    reposts = !saved, startId = item.id, startClip = item.savedKind == SavedStore.KIND_CLIP
                )
            )
        } catch (e: Exception) {
            android.util.Log.e("ProfileReposts", "open Reposts/Saved page failed", e)
        }
    }

    /** Profile reached the bottom: next Saved page, or next page of their reposts. */
    override fun onParentScrolledToBottom() {
        if (saved && isMine) loadSavedPage()
        else if (!isMine) loadOthers()
    }

    override fun onDestroyView() {
        RepostedStore.removeListener(onRepostsChanged)
        super.onDestroyView()
        _binding = null
    }
}
