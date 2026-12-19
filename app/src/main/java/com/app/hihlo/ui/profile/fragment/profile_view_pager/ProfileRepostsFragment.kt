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
 * Reposts tab (Ajay 2026-12-14; filled 2026-12-17). The backend has no "my reposts" list yet,
 * so on YOUR profile the grid shows what you reposted from this app ([RepostedStore], the same
 * list as Settings > Reposts), newest first, posts + Clips + Thoughts. Tap opens the Reposts
 * page (same as Settings > Reposts) at that item. Other people's profiles stay empty until
 * the API exists; then fill [reposts] from it.
 */
class ProfileRepostsFragment : Fragment(), PaginatingFragment {

    private var _binding: AdapterShowMediaViewPagerBinding? = null
    private val binding get() = _binding!!
    private val reposts = Posts()
    private lateinit var adapter: AdapterProfileMedia
    private val isMine get() = arguments?.getString("isMyProfile") == "1"
    private val saved get() = arguments?.getBoolean("saved") == true

    companion object {
        fun newInstance(isMyProfile: String, saved: Boolean = false, userId: String? = null) = ProfileRepostsFragment().apply {
            arguments = Bundle().apply {
                putString("isMyProfile", isMyProfile)
                putBoolean("saved", saved)
                putString("userId", userId)
            }
        }

        /** Server list -> grid items; targetType REEL (or a "type" of reel / clip) = Clip. */
        fun parseReposts(payload: com.google.gson.JsonElement?): List<com.app.hihlo.model.get_profile.Data> {
            val arr = when {
                payload == null || payload.isJsonNull -> return emptyList()
                payload.isJsonArray -> payload.asJsonArray
                payload.isJsonObject -> payload.asJsonObject.let { o ->
                    listOf("data", "reposts", "items", "posts").firstNotNullOfOrNull { k ->
                        o.get(k)?.takeIf { it.isJsonArray }?.asJsonArray
                    }
                } ?: return emptyList()
                else -> return emptyList()
            }
            val gson = com.google.gson.Gson()
            return arr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val o = el.asJsonObject
                // Some APIs wrap the item: { targetType, post: {...} } / { reel: {...} }.
                val inner = listOf("post", "reel", "target").firstNotNullOfOrNull { k ->
                    o.get(k)?.takeIf { it.isJsonObject }?.asJsonObject
                } ?: o
                val type = listOf("targetType", "target_type", "type").firstNotNullOfOrNull { k ->
                    o.get(k)?.takeIf { it.isJsonPrimitive }?.asString
                }?.uppercase()
                try {
                    gson.fromJson(inner, com.app.hihlo.model.get_profile.Data::class.java)?.also {
                        if (type == "REEL" || type == "CLIP" || o.has("reel")) it.savedKind = SavedStore.KIND_CLIP
                    }
                } catch (e: Exception) { null }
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
        if (!isMine) { loadOthers(); return }
        val items = if (saved) SavedStore.list(requireContext()) else RepostedStore.list(requireContext())
        reposts.data.clear()
        reposts.data.addAll(items)
        adapter.notifyDataSetChanged()
    }

    /**
     * Someone else's profile (Ajay 2026-12-18): their reposts from the server, same grid + icons.
     * BACKEND ASK: user-reposts/{userId} is not live yet; until then the tab stays empty.
     */
    @android.annotation.SuppressLint("NotifyDataSetChanged")
    private fun loadOthers() {
        val uid = arguments?.getString("userId")?.takeIf { it.isNotBlank() } ?: return
        val token = com.app.hihlo.utils.AccountDeletion.current(requireContext())?.authToken
            ?.takeIf { it.isNotBlank() } ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val items = try {
                val r = com.app.hihlo.network_call.RetrofitBuilder.apiService.getUserReposts("Bearer $token", uid)
                if (r.status == 1) parseReposts(r.payload) else emptyList()
            } catch (e: Exception) {
                android.util.Log.d("ProfileReposts", "user-reposts not available: ${e.message}")
                emptyList()
            }
            if (_binding == null) return@launch
            reposts.data.clear()
            reposts.data.addAll(items)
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

    /** Profile reached the bottom: next Saved page (Reposts has no pages yet). */
    override fun onParentScrolledToBottom() {
        if (saved && isMine) loadSavedPage()
    }

    override fun onDestroyView() {
        RepostedStore.removeListener(onRepostsChanged)
        super.onDestroyView()
        _binding = null
    }
}
