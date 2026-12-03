package com.app.hihlo.ui.profile.fragment.profile_view_pager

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
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.reel.response.Creator
import com.app.hihlo.model.reel.response.Pagination
import com.app.hihlo.model.reel.response.Payload
import com.app.hihlo.model.reel.response.Reel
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

        if (posts.pagination.total == 0) {
            binding.noPostsFoundPlaceholder.isVisible = true
            binding.placeholderImage.isVisible = false
            binding.noPostsFoundPlaceholderText.text =
                if (isMyProfile == "1") "Create your First Post" else "No Post"
        } else {
            binding.noPostsFoundPlaceholder.isVisible = false
        }
        adapter = AdapterProfileMedia(posts) { position ->
            val post = posts.data[position]


            if (post.asset_type == "V") {

                val reel = Reel(
                    assetType = post.asset_type ?: "",
                    playback_url = post.playback_url,//added later
                    assetUrl = post.asset_url ?: "",
                    caption = post.caption ?: "",
                    commentsCount = post.commentsCount ?: 0,
                    isLiked = post.isLiked ?: post.isPostLiked ?: 0,
                    isFollowing = 0,
                    createdAt = post.created_at ?: "",
                    creator = Creator(
                        name = post.creator_name ?: "",
                        profileImage = post.creator_profile_image ?: "",
                        username = post.creator_username ?: "",
                        city = post.userCity ?: "",
                        country = post.userCountry ?: "",
                        user_live_status = post.status ?: "",
                        isStoryUploaded = post.is_story_uploaded ?: 0
                    ),
                    creatorId = post.creator_id ?: post.user_id ?: 0,
                    id = post.id ?: 0,
                    likesCount = post.likesCount ?: 0,
                    status = post.status ?: "",
                    updatedAt = post.updated_at ?: "",
                    lastPlaybackPosition = 0L
                )

                findNavController().navigate(
                    ProfileFragmentDirections.actionProfileFragmentToProfileReelsViewerFragment(
                        Payload(
                            pagination = Pagination(),
                            reels = mutableListOf(reel)
                        ),
                        "homeVideo",
                        "0"
                    )
                )

            } else {
                com.app.hihlo.utils.ViewCountHelper.markPostSeen(requireContext(), post.id, post.user_id)
                getSelectedPost(position)
            }
        }
        binding.showMediaRecycler.adapter = adapter
        return binding.root
    }

    private fun Post.toReel(): Reel {
        val creatorDetail = creatorDetail

        return Reel(
            assetType = asset_type ?: "",
            assetUrl = asset_url
                ?.split(",")
                ?.firstOrNull()
                ?.trim()
                ?: "",
            thumbnail = thumbnail,
            caption = caption ?: "",
            commentsCount = commentsCount ?: 0,
            isLiked = isLiked ?: 0,
            isFollowing = is_follow ?: 0,
            createdAt = created_at ?: "",
            creator = Creator(
                name = creatorDetail?.name ?: "",
                profileImage = creatorDetail?.profile_image ?: "",
                user_live_status = creatorDetail?.user_live_status ?: "",
                isStoryUploaded = creatorDetail?.isStoryUploaded ?: 0,
                username = creatorDetail?.username ?: "",
                city = creatorDetail?.city,
                country = creatorDetail?.country
            ),
            creatorId = user_id ?: 0,
            id = id ?: 0,
            likesCount = likesCount ?: 0,
            status = "",
            updatedAt = ""
        )
    }


    private fun getSelectedPost(reelPosition: Int) {
        RTVariable.IS_PROFILE_POST_LIST = true

        val imageOnlyPosts = posts.copy(
            data = posts.data.filter { it.asset_type != "V" }.toMutableList()
        )

        val selectedPostId = posts.data.getOrNull(reelPosition)?.id
        val filteredPosition = imageOnlyPosts.data.indexOfFirst {
            it.id == selectedPostId
        }

        if (filteredPosition == -1) {
            Toast.makeText(requireContext(), "Photo post not found", Toast.LENGTH_SHORT).show()
            return
        }

        findNavController().navigate(
            ProfileFragmentDirections.actionProfileFragmentToUserPostListFragment(
                arrayOf(),
                imageOnlyPosts,
                "profile",
                filteredPosition.toString()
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
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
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
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Log.d("PROFILE_REFRESH_DEBUG", "ProfileFragment onResume")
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
}