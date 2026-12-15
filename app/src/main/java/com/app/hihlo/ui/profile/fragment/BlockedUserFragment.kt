package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.keepBelowStatusBar
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentBlockedUserBinding
import com.app.hihlo.model.block_user.request.BlockUserRequest
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.model.get_profile.UserDetails
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.unblock_user.request.UnblockUserRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.ui.HomeNew.StatusModel.StatusViewModel
import com.app.hihlo.ui.HomeNew.adapter.StatusAdapter
import com.app.hihlo.ui.home.adapter.AdapterStoriesRecycler
import com.app.hihlo.ui.home.fragment.UserPostListFragmentDirections
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.ui.profile.adapter.BlockedUserAdapter
import com.app.hihlo.ui.profile.view_model.BlockedUserViewModel
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.getValue

class BlockedUserFragment : Fragment() {
    private lateinit var binding:FragmentBlockedUserBinding
    private lateinit var blockedUserAdapter: BlockedUserAdapter
    private val viewModel: BlockedUserViewModel by viewModels()
    private val viewModel2: HomeViewModel by viewModels()
    private var myStoryData: MyStory = MyStory()
    private var allStory: List<Story>? = null
    private val viewModel5: StatusViewModel by activityViewModels()
    private var statusListGlobal: List<StoryUser> = emptyList()

    var data = mutableListOf<UserDetails>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {

        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
       binding = FragmentBlockedUserBinding.inflate(layoutInflater)
       // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
       binding.root.keepBelowStatusBar()
        return binding.root
    }
    private fun getSelectedUser(click: Int, userId: String, view: View) {
        when (click) {
            1 -> {
                openUnblockUserConfirmationDialog(userId)
            }
            2 -> {
                openUserProfile(userId)
            }
            3 -> {
                openUserStatus(userId, view)
            }
        }
    }

    private fun openUserProfile(userId: String) {
        val bundle = Bundle().apply {
            putString("isMyProfile", "0")
            putString("userId", userId)
            putString("from", "blocked")
        }
        try {
            findNavController().navigate(R.id.profileFragment, bundle)
        } catch (e: Exception) {
            (activity as? HomeActivity)?.getNavController()?.navigate(R.id.profileFragment, bundle)
        }
    }

    private fun openUserStatus(userId: String, view: View) {
        val targetUserId = userId.trim()
        val statusList = RTVariable.statusListGlobal
        val userStatus = statusList.find { it.user_id?.toString() == targetUserId }
        if (userStatus != null) {
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            val centerX = location[0] + view.width / 2
            val centerY = location[1] + view.height / 2
            val intent = Intent(requireContext(), PlayStatusActivity::class.java).apply {
                putExtra("story_list", Gson().toJson(listOf(userStatus)))
                putExtra("is_play_single", true)
                putExtra("user_id", targetUserId)
                putExtra("start_x", centerX)
                putExtra("start_y", centerY)
                putExtra("start_width", view.width)
                putExtra("start_height", view.height)
            }
            startActivity(intent)
            requireActivity().overridePendingTransition(0, 0)
        } else {
            val stories = if (::blockedUserAdapter.isInitialized) blockedUserAdapter.getStoriesList() else emptyList()
            val storyPosition = stories.indexOfFirst { it.user_id?.toString() == targetUserId }
            if (storyPosition != -1) {
                val bundle = Bundle().apply {
                    putParcelableArrayList("storyList", ArrayList(stories))
                    putInt("position", storyPosition)
                }
                try {
                    findNavController().navigate(R.id.secondStoryFragment, bundle)
                } catch (e: Exception) {
                    openUserProfile(userId)
                }
            } else {
                openUserProfile(userId)
            }
        }
    }
    fun openUnblockUserConfirmationDialog(userId: String) {
        showCustomDialogWithBinding(requireContext(), "Are you sure you want to unblock this user?",
            onYes = {
                viewModel.hitUnblockUserApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                    UnblockUserRequest(unblockId = userId.toString()))
            },
            onNo = {
                //dismiss()
            }
        )
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
        onClick()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })
        viewModel.hitBlockedUsersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken)
        viewModel2.hitHomeDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "1", "10", "0")
        viewModel5.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
    }

    private fun setObserver() {
        viewModel.getBlockedUsersLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Blocked List success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            val blockedUsers = it.data.payload.blockedUsers
                            if (blockedUsers.isNullOrEmpty()) {
                                binding.rcvBlockedUsers.visibility = View.GONE
                                binding.noBlockId.visibility = View.VISIBLE
                            } else {
                                binding.rcvBlockedUsers.visibility = View.VISIBLE
                                binding.noBlockId.visibility = View.GONE
                                blockedUserAdapter = BlockedUserAdapter(::getSelectedUser, blockedUsers)
                                binding.rcvBlockedUsers.adapter = blockedUserAdapter
                            }
                            Log.i("TAG", "setObserver: "+it.data.payload.blockedUsers)
                            Log.i("TAG", "setObserver: "+it.data.payload)
                           /* blockedUserAdapter= BlockedUserAdapter(::getSelectedUser, it.data.payload.blockedUsers)
                            binding.rcvBlockedUsers.adapter = blockedUserAdapter
                       */     // binding.followersRecycler.adapter = AdapterFollowers(it.data.payload.followersList, screenCheck)
                        }else{
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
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
        viewModel2.getHomeLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200) {
                            myStoryData = it.data.payload.my_story ?: MyStory()
                            allStory = it.data.payload.stories
                            Log.e("TAG", "Home success: ${myStoryData}")
                            Log.e("TAG", "Home success: ${allStory}")
                            if (::blockedUserAdapter.isInitialized) {
                                blockedUserAdapter.addStory(
                                    listOf(it.data.payload.my_story ?: MyStory()),
                                    it.data.payload.stories
                                )
                            }
                        }else{
                        }
                    }else{
                    }
                }
                Status.LOADING -> {
                }
                Status.ERROR -> {
                }
            }
        }
        viewModel.getUnblockUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "unblock success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                            //findNavController().popBackStack()
                            viewModel.hitBlockedUsersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken)
                        }else{
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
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
        viewModel5.getStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        statusListGlobal = it.data.payload
                        RTVariable.statusListGlobal = statusListGlobal
                    }
                }
                Status.LOADING -> {}
                Status.ERROR -> {}
            }
        }
    }

    private fun handleBack() {
        val navController = try {
            findNavController()
        } catch (e: Exception) {
            (activity as? HomeActivity)?.getNavController()
        }
        val popped = navController?.popBackStack() ?: false
        if (!popped) {
            val homeAct = activity as? HomeActivity
            if (homeAct != null) {
                homeAct.popBackToHome()
            } else {
                activity?.finish()
            }
        }
    }

    private fun onClick() {
        binding.backButton.setOnClickListener {
            handleBack()
        }
        binding.llBack.setOnClickListener {
            handleBack()
        }
    }
}