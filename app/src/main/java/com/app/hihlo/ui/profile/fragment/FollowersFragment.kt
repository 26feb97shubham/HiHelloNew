package com.app.hihlo.ui.profile.fragment

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentFollowersBinding
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.HomeNew.StatusModel.StatusViewModel
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.HomeNew.model.StatusItem
import com.app.hihlo.ui.home.fragment.HomeFragmentDirections
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.ui.profile.adapter.AdapterFollowers
import com.app.hihlo.ui.profile.view_model.FollowersViewModel
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.model.following_list.response.Following
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.getValue

class FollowersFragment : BaseFragment<FragmentFollowersBinding>() {
    private var screenCheck: String = ""
    private var isMyProfile: String = ""
    private var userId: String = ""
    private val args: FollowersFragmentArgs by navArgs()
    private val viewModel: FollowersViewModel by viewModels()
    private val viewModel5: HomeViewModel by viewModels()
    private lateinit var adapterFollowers: AdapterFollowers
    private var myStoryData: MyStory = MyStory()
    private var allStory: List<Story>? = null

    private val viewModel6: StatusViewModel by activityViewModels()
    private lateinit var statusListGlobal: List<StoryUser>


    override fun getLayoutId(): Int {
        return R.layout.fragment_followers
    }

    override fun initView(savedInstanceState: Bundle?) {
        screenCheck = args.screenCheck
        isMyProfile = args.isMyProfile
        userId = args.userId
        followersCount = args.followersCount.toIntOrNull()
        followingCount = args.followingCount.toIntOrNull()
        // Header = profile name + blue tick; Followers/Following are tabs (Ajay screenshot 2026-12-14).
        binding.title.text = args.profileName.ifBlank {
            if (screenCheck == "following") "Following" else "Followers"
        }
        binding.titleVerifiedTick.isVisible = args.profileName.isNotBlank() && args.isVerified == "1"
        updateTabs()
        setUI()

        // ── Pull-to-refresh ───────────────────────────────────────────────
        binding.swipeRefresh.setOnRefreshListener { setUI() }
        applyEdgeToEdge()
        // ─────────────────────────────────────────────────────────────────
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
        onClick()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(500)
                    if(RTVariable.IS_STATUS_VIEWER_ACTIVATED){
                        RTVariable.IS_STATUS_VIEWER_ACTIVATED = false
                        //viewModel5.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
                        getRefreshStory(1, 0)
                        getRefreshMainStory(0)
                    }
                }
            }
        }
    }

    private fun getRefreshStory(page: Int, gender_id: Int){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getHomeData(
                    token = "Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                    page.toString(),
                    10.toString(),
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    viewModel5.stories = response.payload.stories
                    adapterFollowers.updateStories(viewModel5.stories)
                } else {
                    Toast.makeText(requireContext(), response.message ?: "Failed", Toast.LENGTH_SHORT).show()
                }
            }catch (e: Exception) {
            }
        }
    }

    private fun getRefreshMainStory(gender_id: Int){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getStatusData(
                    token = "Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    statusListGlobal = response.payload
                    RTVariable.statusListGlobal = statusListGlobal
                } else {
                    Toast.makeText(requireContext(), response.message ?: "Failed", Toast.LENGTH_SHORT).show()
                }
            }catch (e: Exception) {
            }
        }
    }

    private fun onClick() {
        binding.backButton.setOnClickListener {
            findNavController().popBackStack()
        }
        binding.tabFollowers.setOnClickListener { switchTab("followers") }
        binding.tabFollowing.setOnClickListener { switchTab("following") }
        loadRcv()
    }

    /**
     * Ajay 2026-12-14: the list runs the full height down to the phone's nav buttons (it used to
     * stop with a gap above them). Root no longer fits system windows: the status bar is top
     * padding, the list gets bottom padding = nav bar height (+4sdp) so the last row can scroll
     * fully above the buttons, and a solid black strip sits behind the buttons.
     */
    private fun applyEdgeToEdge() {
        val root = binding.root
        val apply = { insets: androidx.core.view.WindowInsetsCompat ->
            val b = _binding
            if (b != null) {
                val statusH = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top
                val navH = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
                // Only the part of the bars this page actually sits under (0 if the host already
                // keeps the page clear of them).
                val decorH = activity?.window?.decorView?.height ?: 0
                val loc = IntArray(2)
                b.root.getLocationInWindow(loc)
                val status = if (b.root.height > 0) (statusH - loc[1]).coerceIn(0, statusH) else statusH
                val nav = if (b.root.height > 0 && decorH > 0)
                    (loc[1] + b.root.height - (decorH - navH)).coerceIn(0, navH) else navH
                if (b.root.paddingTop != status) b.root.setPadding(b.root.paddingLeft, status, b.root.paddingRight, 0)
                if (b.navBarStrip.layoutParams.height != nav) {
                    b.navBarStrip.layoutParams = b.navBarStrip.layoutParams.also { it.height = nav }
                }
                val listPad = nav + resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._4sdp)
                val rv = b.followersRecycler
                if (rv.paddingBottom != listPad) rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, listPad)
            }
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets -> apply(insets); insets }
        // Also read them from the window, in case the page never gets the callback.
        root.post {
            val decor = activity?.window?.decorView ?: return@post
            androidx.core.view.ViewCompat.getRootWindowInsets(decor)?.let(apply)
        }
    }

    private var followersCount: Int? = null
    private var followingCount: Int? = null

    private fun switchTab(tab: String) {
        if (tab == screenCheck) return
        screenCheck = tab
        adapterFollowers.from = screenCheck
        adapterFollowers.setData(listOf())
        binding.noDataFoundPlaceholder.isVisible = false
        updateTabs()
        setUI()
    }

    /** "9 Followers" / "14 Following"; selected tab white with magenta underline, other grey. */
    private fun updateTabs() {
        val b = _binding ?: return
        b.tabFollowersText.text = followersCount?.let { "$it Followers" } ?: "Followers"
        b.tabFollowingText.text = followingCount?.let { "$it Following" } ?: "Following"
        val onFollowers = screenCheck != "following"
        b.tabFollowersText.setTextColor(if (onFollowers) Color.WHITE else TAB_GREY)
        b.tabFollowingText.setTextColor(if (onFollowers) TAB_GREY else Color.WHITE)
        b.tabFollowersLine.visibility = if (onFollowers) View.VISIBLE else View.INVISIBLE
        b.tabFollowingLine.visibility = if (onFollowers) View.INVISIBLE else View.VISIBLE
    }
    private fun loadRcv(){
        binding.followersRecycler.layoutManager = LinearLayoutManager(requireActivity(),LinearLayoutManager.VERTICAL,false)
        adapterFollowers = AdapterFollowers(isMyProfile, ::getSelectedUser)
        adapterFollowers.from = screenCheck
        binding.followersRecycler.adapter = adapterFollowers
    }
    private fun getSelectedUser(userId: Int, isFollowing: Int, click: Int, view: View, followingUser: Following? = null) {
        val targetUsername = followingUser?.userDetails?.username ?: followingUser?.userDetails?.name
        val targetProfilePic = followingUser?.userDetails?.profile_image
        when(click) {
            0 -> {
                when(screenCheck) {
                    "followers" -> {
                        if (isFollowing == 1) {
                            UnfollowUserDialog.show(requireContext(), targetUsername, targetProfilePic) {
                                viewModel.hitUnfollowUserDataApi(
                                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                                    FollowRequest(unfollowId = userId.toString())
                                )
                            }
                        } else {
                            viewModel.hitFollowUserDataApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                                FollowRequest(following_id = userId.toString())
                            )
                        }
                    }
                    "following" -> {
                        UnfollowUserDialog.show(requireContext(), targetUsername, targetProfilePic) {
                            viewModel.hitUnfollowUserDataApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                                FollowRequest(unfollowId = userId.toString())
                            )
                        }
                    }
                }
            }
            1 -> {
                findNavController().navigate(FollowersFragmentDirections.actionFollowersFragmentToProfileFragment("0", userId.toString()))
            }
            2 -> {
                // Swap to "Following" at once (Instagram style), then call the API.
                if (!pendingFollow.add(userId)) return
                adapterFollowers.setFollowState(userId, true)
                getSendFollow(userId.toString())
            }
            3 -> {
                if (userId in pendingFollow) return
                UnfollowUserDialog.show(requireContext(), targetUsername, targetProfilePic) {
                    if (!pendingFollow.add(userId)) return@show
                    adapterFollowers.setFollowState(userId, false)
                    getSendUnFollow(userId.toString())
                }
            }
            4->{
                if (statusListGlobal.isEmpty()) {
                    return
                }
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                val centerX = location[0] + view.width / 2
                val centerY = location[1] + view.height / 2
                val targetUserId = RTVariable.USER_ID.toInt().toString()
                val newList = RTVariable.statusListGlobal.drop(1)
                val intent = Intent(requireContext(), PlayStatusActivity::class.java)
                //intent.putExtra("play_position", storyPosition)
                val json = Gson().toJson(newList)
                intent.putExtra("story_list", json)
                intent.putExtra("is_play_single", true)
                intent.putExtra("user_id", targetUserId)
                intent.putExtra("start_x", centerX)
                intent.putExtra("start_y", centerY)
                intent.putExtra("start_width", view.width)
                intent.putExtra("start_height", view.height)
                startActivity(intent)
                //requireActivity().overridePendingTransition(R.anim.slide_up, 0)
                requireActivity().overridePendingTransition(0, 0)


                /*RTVariable.IS_FROM_PROFILE = true
                val stories = adapterFollowers.getStoriesList()
                val storyPosition = stories.indexOfFirst { it.user_id == RTVariable.USER_ID.toInt() }
                val story = stories.find { it.user_id == RTVariable.USER_ID.toInt() }

// Use the same list for navigation, not a separate `allStory`
                val storyListToPass = stories   // or ensure allStory is properly populated

                if (storyPosition != -1 && storyListToPass.isNotEmpty()) {
                    val bundle = Bundle().apply {
                        putParcelableArrayList("storyList", ArrayList(storyListToPass))
                        putInt("position", storyPosition)
                        // ...
                    }
                    findNavController().navigate(R.id.secondStoryFragment, bundle)
                } else {
                    // Handle error: story not found or list empty
                    Toast.makeText(context, "Cannot open story", Toast.LENGTH_SHORT).show()
                } */

//                //Toast.makeText(requireActivity(), "B ${data.id}", Toast.LENGTH_LONG).show()
//                val stories = adapterFollowers!!.getStoriesList()
//                //val storyPosition = stories.indexOfFirst { it.user_id == post.user_id }
//                val story = adapterFollowers!!.getStoriesList().find { it.user_id == RTVariable.USER_ID.toInt() }
////                                val my_story = postAdapter.getMyStoriesList().getOrNull(0)
////                                    ?: MyStory()
//                val currentUserId = Preferences.getCustomModelPreference<LoginResponse>(
//                    requireContext(), LOGIN_DATA
//                )?.payload?.userId?.toString() ?: ""
//                //val isMyStoryValue = if (post.user_id.toString() == currentUserId) "1" else "0"
//                Log.e("TTTTT", "SSSSS>>> Story clicked: $story")
//                val bundle = Bundle().apply {
//                    putParcelableArrayList("storyList", ArrayList(allStory ?: emptyList()))
//                    putParcelable("myStoryData", myStoryData)
//                    putInt("position", RTVariable.STORY_POSITION)
//                }
//                try {
//                    findNavController().navigate(R.id.secondStoryFragment, bundle)
//                } catch (e: Exception) {
//                    Log.e("HomeFragment", "Navigation failed: ${e.message}", e)
//                    Toast.makeText(requireContext(), "Failed to open story", Toast.LENGTH_SHORT).show()
//                }
            }
        }

    }

    /** Rows with a follow/unfollow call in flight (stops double taps). */
    private val pendingFollow = mutableSetOf<Int>()

    private fun getSendFollow(user_id: String) = sendFollowChange(user_id, follow = true)

    private fun getSendUnFollow(user_id: String) = sendFollowChange(user_id, follow = false)

    /**
     * Follow or unfollow from the list. The pill has already swapped; the list is not reloaded
     * (no spinner, the row stays in place like Instagram). On failure the pill swaps back.
     */
    private fun sendFollowChange(user_id: String, follow: Boolean) {
        val id = user_id.toIntOrNull() ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            var ok = false
            var message: String? = null
            try {
                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
                val response = if (follow) {
                    RetrofitBuilder.apiService.followUser(token = token, FollowRequest(following_id = user_id))
                } else {
                    RetrofitBuilder.apiService.unfollowUser(token = token, FollowRequest(unfollowId = user_id))
                }
                ok = response.status == 1 && response.code == 200
                message = response.message
            } catch (e: Exception) {
                Log.e("FOLLOW", "Follow change failed: ${e.message}")
            }
            pendingFollow.remove(id)
            if (_binding == null) return@launch
            if (!ok) {
                adapterFollowers.setFollowState(id, !follow)
                Toast.makeText(requireContext(), message ?: "Failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setUI() {
        binding.apply {
            if (isMyProfile=="1"){
                when(screenCheck){
                    "followers"->{
//                    binding.followersRecycler.adapter = AdapterFollowers(listOf(), screenCheck)
                        viewModel.hitFollowersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "true", other = "", otherUserId = "")
                    }
                    "following"->{
//                    binding.followersRecycler.adapter = AdapterFollowers(listOf(), screenCheck)
                        viewModel.hitFollowingListDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "true", other = "", otherUserId = "")
                    }
                }
            }else{
                when(screenCheck){
                    "followers"->{
                        Log.e("IDID", "IDID>>>> "+userId)
//                    binding.followersRecycler.adapter = AdapterFollowers(listOf(), screenCheck)
                        viewModel.hitFollowersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "", other = "true", otherUserId = userId)
                    }
                    "following"->{
                        Log.e("IDID", "IDID>>>> "+userId)
//                    binding.followersRecycler.adapter = AdapterFollowers(listOf(), screenCheck)
                        viewModel.hitFollowingListDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "", other = "true", otherUserId = userId)
                    }
                }
            }
            viewModel5.hitHomeDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "1", "10", "0")
            viewModel6.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
        }
    }
    private fun setObserver() {
        viewModel.getFollowersLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Following List success 1: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            if (screenCheck == "followers") {
                                followersCount = it.data.payload.followersList.size
                                updateTabs()
                            }
                            if (it.data.payload.followersList.isEmpty()){
                                binding.noDataFoundPlaceholder.text = "No Followers"
                                binding.noDataFoundPlaceholder.isVisible=true
                                adapterFollowers.setData(listOf())
                            }else{
                                binding.noDataFoundPlaceholder.isVisible=false
                                adapterFollowers.setData(it.data.payload.followersList)
                            }
                           // binding.followersRecycler.adapter = AdapterFollowers(it.data.payload.followersList, screenCheck)
                        }else{
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
            }
        }
        viewModel.getFollowingListLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Following List success 2: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            if (screenCheck == "following") {
                                followingCount = it.data.payload.followingList.size
                                updateTabs()
                            }
                            if (it.data.payload.followingList.isEmpty()){
                                binding.noDataFoundPlaceholder.text = "No Following"
                                binding.noDataFoundPlaceholder.isVisible=true
                                adapterFollowers.setData(listOf())
                            }else{
                                binding.noDataFoundPlaceholder.isVisible=false
                                adapterFollowers.setData(it.data.payload.followingList)
                            }
                           // binding.followersRecycler.adapter = AdapterFollowers(it.data.payload.followingList, screenCheck)
                        }else{
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
            }
        }
        viewModel.getFollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Follow User success 3: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            if (isMyProfile=="1"){
                                when(screenCheck){
                                    "followers"->{
                                        viewModel.hitFollowersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "true", other = "", otherUserId = "")
                                    }
                                    "following"->{
                                        viewModel.hitFollowingListDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "true", other = "", otherUserId = "")
                                    }
                                }
                            }else{
                                when(screenCheck){
                                    "followers"->{
                                        viewModel.hitFollowersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "", other = "true", otherUserId = userId)
                                    }
                                    "following"->{
                                        viewModel.hitFollowingListDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "", other = "true", otherUserId = userId)
                                    }
                                }
                            }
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
        viewModel.getUnfollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "UnFollow user success 4: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            if (isMyProfile=="1"){
                                when(screenCheck){
                                    "followers"->{
                                        viewModel.hitFollowersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "true", other = "", otherUserId = "")
                                    }
                                    "following"->{
                                        viewModel.hitFollowingListDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "true", other = "", otherUserId = "")
                                    }
                                }
                            }else{
                                when(screenCheck){
                                    "followers"->{
                                        viewModel.hitFollowersDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "", other = "true", otherUserId = userId)
                                    }
                                    "following"->{
                                        viewModel.hitFollowingListDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, self = "", other = "true", otherUserId = userId)
                                    }
                                }
                            }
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
        viewModel5.getHomeLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            myStoryData = it.data.payload.my_story ?: MyStory()
                            allStory = it.data.payload.stories
                            Log.e("TAG", "Home success: ${myStoryData}")
                            Log.e("TAG", "Home success: ${allStory}")
                            adapterFollowers?.addStory(listOf(it.data.payload.my_story ?: MyStory()), it.data.payload.stories)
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
        viewModel6.getStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Status success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200) {
                            statusListGlobal = it.data.payload
                            RTVariable.statusListGlobal = statusListGlobal
                            Log.e("TAG", "Status success: ${statusListGlobal}")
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
    }

    companion object {
        private val TAB_GREY = Color.parseColor("#A5A4A9")
    }
}
