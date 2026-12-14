package com.app.hihlo.ui.profile.fragment.profile_view_pager

import com.app.hihlo.R
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.databinding.AdapterShowMediaViewPagerBinding
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.adapter.AdapterProfileMedia
import com.app.hihlo.ui.profile.fragment.PaginatingFragment
import com.app.hihlo.ui.profile.fragment.ProfileFragmentDirections
import com.app.hihlo.ui.profile.view_model.ProfilePostViewModel
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import kotlin.getValue

class ProfilePostsFragment : Fragment(), PaginatingFragment {

    private var _binding: AdapterShowMediaViewPagerBinding? = null
    private val binding get() = _binding!!
    private lateinit var posts: Posts
    private lateinit var isMyProfile: String
    private lateinit var userId: String
    private val viewModel: ProfilePostViewModel by viewModels()
    private var isLoading = true
    private var currentPage = 1
    private lateinit var adapter: AdapterProfileMedia

    companion object {
        fun newInstance(posts: Posts, isMyProfile: String, userId: String) =
            ProfilePostsFragment().apply {
                arguments = Bundle().apply {
                    putParcelable("posts_data", posts)
                    putString("isMyProfile", isMyProfile)
                    putString("userId", userId)
                }
            }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = AdapterShowMediaViewPagerBinding.inflate(inflater, container, false)

        Log.d("PROFILE_REFRESH_DEBUG", "ProfilePostsFragment onCreateView")
        posts = requireArguments().getParcelable("posts_data")!!
        isMyProfile = requireArguments().getString("isMyProfile")!!
        userId = requireArguments().getString("userId")!!

        // The hidden cover post counts in total but isn't shown (Ajay, 2026-12-11).
        posts.data.removeAll { com.app.hihlo.utils.CoverPost.isCover(it.is_cover) }
        // Empty state (Ajay 2026-12-14): shown while the grid has no posts, hidden as soon as
        // posts arrive. Others' profiles show the title only.
        com.app.hihlo.ui.common.EmptyState.bind(
            binding.emptyState, R.drawable.ic_empty_posts, R.string.empty_posts_title,
            if (isMyProfile == "1") R.string.empty_posts_subtitle else null
        )
        // Ajay (2026-12-09): every post, photo or video, opens in the Home feed card
        // list (UserPostListFragment) with Back on top. Video posts no longer go to
        // the Clips viewer and are no longer dropped from the opened list.
        adapter = AdapterProfileMedia(posts) { position ->
            val post = posts.data.getOrNull(position) ?: return@AdapterProfileMedia
            com.app.hihlo.utils.ViewCountHelper.markPostSeen(requireContext(), post.id, post.user_id)
            getSelectedPost(position)
        }
        com.app.hihlo.ui.profile.fragment.lockProfileGrid(binding.showMediaRecycler)
        binding.showMediaRecycler.adapter = adapter
        adapter.registerAdapterDataObserver(com.app.hihlo.ui.profile.fragment.pagerHeightObserver(this))
        com.app.hihlo.ui.common.EmptyState.follow(binding.emptyState, adapter)
        return binding.root
    }

    private fun getSelectedPost(reelPosition: Int) {
        RTVariable.IS_PROFILE_POST_LIST = true

        if (reelPosition !in posts.data.indices) return
        // Copy, so paging more grid items in later doesn't change the opened list.
        val allPosts = posts.copy(data = posts.data.toMutableList())

        findNavController().navigate(
            ProfileFragmentDirections.actionProfileFragmentToUserPostListFragment(
                arrayOf(),
                allPosts,
                "profile",
                reelPosition.toString()
            )
        )
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.d("PROFILE_REFRESH_DEBUG", "ProfilePostsFragment onViewCreated")
        setObserver()
    }

    private fun hitMyProfileApi(page: Int) {
        viewModel.hitProfileDataApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken, page.toString(), "14"
        )
    }

    private fun hitOtherUserApi(page: Int) {
        viewModel.hitOtherUserProfileDataApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken, userId, page.toString(), "14"
        )
    }

    private fun setObserver() {
        viewModel.getProfileLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
//                            val imagePosts = it.data.payload.posts.copy(
//                                data = it.data.payload.posts.data.filter { p -> p.asset_type != "V" }.toMutableList()
//                            )

                            val imagePosts = it.data.payload.posts

                            if (imagePosts.data.isNotEmpty()) {
                                isLoading = true
                                if (currentPage == 1) {
                                    adapter.clearList()
                                    adapter.updateList(imagePosts)
                                } else {
                                    adapter.updateList(imagePosts)
                                }
                            } else if (currentPage == 1) {
                                adapter.clearList()
                            }
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                    showPageLoader(false)
                }

                Status.LOADING -> {
                    // Next page: Instagram-style spinner under the grid, not the full-screen dialog.
                    if (currentPage > 1) showPageLoader(true)
                    else ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                    showPageLoader(false)
                    // Failed page: allow the same page to be asked for again on the next scroll.
                    if (currentPage > 1) {
                        currentPage--
                        isLoading = true
                    }
                }
            }
        }

        viewModel.getOtherUserProfileLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Posts success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
//                            val imagePosts = it.data.payload.posts.copy(
//                                data = it.data.payload.posts.data.filter { p -> p.asset_type != "V" }.toMutableList()
//                            )

                            val imagePosts = it.data.payload.posts

                            if (imagePosts.data.isNotEmpty()) {
                                isLoading = true
                            }
                            if (currentPage == 1) {
                                if (imagePosts.data.isNotEmpty()) {
                                    adapter.clearList()
                                    adapter.updateList(imagePosts)
                                } else {
                                    adapter.clearList()
                                }
                            } else {
                                adapter.updateList(imagePosts)
                            }
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                    showPageLoader(false)
                }

                Status.LOADING -> {
                    // Next page: Instagram-style spinner under the grid, not the full-screen dialog.
                    if (currentPage > 1) showPageLoader(true)
                    else ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                    showPageLoader(false)
                    // Failed page: allow the same page to be asked for again on the next scroll.
                    if (currentPage > 1) {
                        currentPage--
                        isLoading = true
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Log.d("PROFILE_REFRESH_DEBUG", "ProfileFragment onResume")
        (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
    }

    override fun onDestroyView() {
        Log.d("PROFILE_REFRESH_DEBUG", "ProfilePostsFragment onDestroyView")
        super.onDestroyView()
        _binding = null
    }

    override fun onParentScrolledToBottom() {
        if (isLoading) {
            currentPage++
            if (isMyProfile == "1") {
                hitMyProfileApi(currentPage)
            } else {
                hitOtherUserApi(currentPage)
            }
        }
        isLoading = false
    }

    /** Bottom "loading more" spinner on the Profile page (Ajay 2026-12-14). */
    private fun showPageLoader(show: Boolean) {
        (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.setPageLoading(show)
    }
}
