package com.app.hihlo.ui.SearchNew

import androidx.core.view.doOnPreDraw
import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import androidx.activity.OnBackPressedCallback
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Activity.RESULT_OK
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.utils.createPinkProgressDrawable
import com.app.hihlo.databinding.FragmentSearchNewBinding
import com.app.hihlo.model.add_story.request.AddStoryRequest
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.gender_list.Gender
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.model.home.response.UserDetails
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.search_user_list.response.SearchUserListResponse
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.preferences.UserPreference.selectedGender
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.ui.profile.fragment.ProfileFragment.Companion.REQUEST_CODE_CROP_VIDEO
import com.app.hihlo.ui.search.adapter.SearchAdapter
import com.app.hihlo.ui.search.view_model.SearchViewModel
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.common.ScrollDirectionListener
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import com.yalantis.ucrop.UCrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.getValue
import com.app.hihlo.network_call.repository.ApiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import com.app.hihlo.model.home.response.Creator
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.ui.HomeNew.StatusModel.StatusViewModel
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.home.adapter.CreatorAdapter
import com.app.hihlo.utils.MultipartUtils
import com.app.hihlo.utils.getLength
import com.app.hihlo.utils.getString
import com.app.hihlo.utils.logD

class SearchNewFragment : BaseFragment<FragmentSearchNewBinding>() {
    private var lastRefreshTime = 0L


    private lateinit var creatorAdapter: CreatorAdapter

    lateinit var searchAdapter: SearchAdapter
    private var isSearchStarted = false

    private var genderList: List<Gender>? = null

    private var myStoryData: MyStory = MyStory()
    private var isMediaUploaded: Int = -1

    private val viewModel: SearchSharedViewModel by activityViewModels()
    private var isRefreshedFromMenu = false
    private var isHomeDataLoaded = false
    private val viewModel2: SearchViewModel by viewModels()
    private var scrollListener: ScrollDirectionListener? = null
    private var scrollListener2: ScrollDirectionListener? = null
    var makeRefresh: Boolean = false
    private var searchJob: Job? = null
    private val viewModel6: StatusViewModel by activityViewModels()
    private lateinit var statusListGlobal: List<StoryUser>
    private val myFollowingIds = mutableSetOf<Int>()

    override fun getLayoutId(): Int = R.layout.fragment_search_new

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        context?.let { ctx ->
            binding.bottomProgressBar.indeterminateDrawable = ctx.createPinkProgressDrawable()
            binding.searchBottomProgressBar.indeterminateDrawable = ctx.createPinkProgressDrawable()
        }
        setObserver()
        onClick()

        if (!viewModel.isDataLoaded) {
            viewModel.currentPage = 1
            viewModel.hasMorePages = true
            viewModel.isFetchingNextPage = false
            hitServiceListApi(viewModel.currentPage, selectedGender)
        } else {
            // Re-populate adapters with existing data from shared view model
            if (viewModel.creatorList.isNotEmpty()) {
                val state = SearchFilterState
                val hasFilters = state.city.isNotEmpty() || state.category.isNotEmpty() || state.onlyVerified || state.onlyOnline
                if (hasFilters) {
                    applyCreatorFilters(state.city, state.category, state.onlyVerified, state.onlyOnline)
                } else {
                    creatorAdapter.addList(ArrayList(viewModel.creatorList))
                }
            }
            if (!viewModel.allStory.isNullOrEmpty() || myStoryData != null) {
                searchAdapter.addStory(
                    listOf(myStoryData ?: MyStory()),
                    viewModel.allStory ?: emptyList()
                )
            }
        }
        // ── Filter result listener ─────────────────────────────────────────────
        parentFragmentManager.setFragmentResultListener(
            SearchFilterBottomSheetFragment.FILTER_REQUEST_KEY,
            viewLifecycleOwner
        ) { _, bundle ->
            val gender       = bundle.getString(SearchFilterBottomSheetFragment.KEY_GENDER, "All")
            val city         = bundle.getString(SearchFilterBottomSheetFragment.KEY_CITY, "")
            val category     = bundle.getString(SearchFilterBottomSheetFragment.KEY_CATEGORY, "")
            val onlyVerified = bundle.getBoolean(SearchFilterBottomSheetFragment.KEY_ONLY_VERIFIED, false)
            val onlyOnline   = bundle.getBoolean(SearchFilterBottomSheetFragment.KEY_ONLY_ONLINE, false)

            // Gender re-fetches from API; others are applied client-side
            val genderId: Int? = when (gender) {
                "Male"   -> 1
                "Female" -> 2
                "Other"  -> 3
                else     -> null
            }

            // Re-fetch if gender changed; otherwise just re-apply local filters
            if (genderId != selectedGender) {
                selectedGender = genderId
                viewModel.currentPage = 1
                viewModel.hasMorePages = true
                viewModel.isFetchingNextPage = false
                viewModel.creatorList.clear()
                viewModel.fullCreatorList.clear()
                creatorAdapter.clearList()
                hitServiceListApi(viewModel.currentPage, selectedGender)
            } else {
                applyCreatorFilters(city, category, onlyVerified, onlyOnline)
            }
        }

        // Hardware back button: when search is active, mirror the in-app back button
        // (clear search + return to creators listing).  Only consume the event when
        // the user is actively searching so normal navigation still works otherwise.
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (isSearchStarted ||
                        binding.nestedScrollView2.visibility == View.VISIBLE ||
                        binding.backBtn.isVisible
                    ) {
                        // Replicate the in-app back-button behaviour
                        binding.searchEdittext.setText("")
                        searchAdapter.clearList()
                        isSearchStarted = false
                        binding.nestedScrollView2.visibility = View.GONE
                        binding.nestedScrollView.visibility = View.VISIBLE
                        binding.searchRecycler.visibility = View.GONE
                        binding.creatorsRecycler.visibility = View.VISIBLE
                        binding.filterIconBtn.isVisible = true
                        binding.crossButton.isVisible = false
                        binding.backBtn.isVisible = false
                        RTVariable.SEARCH_TEXT = ""
                        RTVariable.IS_USER_SEARCH_STARTED = false
                        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE)
                                as InputMethodManager
                        imm.hideSoftInputFromWindow(binding.searchEdittext.windowToken, 0)
                    } else {
                        // Nothing search-related is active – let the system handle it
                        isEnabled = false
                        requireActivity().onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        )
        binding.swipeRefresh.applyCustomSpinner()
        binding.swipeRefresh.setOnRefreshListener {
            if (System.currentTimeMillis() - lastRefreshTime < 2000) {
                binding.swipeRefresh.finishRefresh()
                return@setOnRefreshListener
            }
            lastRefreshTime = System.currentTimeMillis()
            binding.searchRecycler.visibility = View.GONE
            binding.creatorsRecycler.visibility = View.VISIBLE
            isSearchStarted = false
            refreshData()
        }

        keyboardListener()
        setObserver()
        setPagination()
        setPagination2()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(500)
                    val isKeyboardOpen = binding.root.isKeyboardVisible()
                    if (isKeyboardOpen) {
                        //Log.e("KEYBOARD", "Keyboard is OPEN")
                    } else {
                        val query = binding.searchEdittext.text?.toString()?.trim() ?: ""
                        if (query.isEmpty()) {
                            isSearchStarted = false
                        }
                    }

                    if (RTVariable.IS_STATUS_VIEWER_ACTIVATED) {
                        RTVariable.IS_STATUS_VIEWER_ACTIVATED = false
                        getRefreshStory(1, 0)
                        getRefreshMainStory(0)
                    }
                }
            }
        }

        binding.swipeRefresh.isEnabled = true
        showSearchBar()
        lastScrollY = 0

        requireActivity().supportFragmentManager.setFragmentResultListener(
            "self",
            viewLifecycleOwner
        ) { _, _ ->
            Log.i("TAG", "onViewCreated: searchIconTap")
            makeRefresh = true

            binding.nestedScrollView.post {
                binding.nestedScrollView.smoothScrollTo(0, 0)
                binding.searchEdittext.setText("")
                searchAdapter.clearList()
                isSearchStarted = false
                binding.nestedScrollView2.visibility = View.GONE
                binding.nestedScrollView.visibility = View.VISIBLE
                binding.searchRecycler.visibility = View.GONE
                binding.creatorsRecycler.visibility = View.VISIBLE
                binding.filterIconBtn.isVisible = true
                binding.crossButton.isVisible = false
                binding.backBtn.isVisible = false
                RTVariable.SEARCH_TEXT = ""
                RTVariable.IS_USER_SEARCH_STARTED = false
                val text = binding.searchEdittext.text.toString().trim()
                if (text.isEmpty()) {
                    val imm =
                        requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(binding.searchEdittext.windowToken, 0)
                }
                binding.swipeRefresh.autoRefresh()
            }
        }
        requireActivity().supportFragmentManager.setFragmentResultListener(
            "other",
            viewLifecycleOwner
        ) { _, _ ->
            Log.i("TAG", "onViewCreated: chatIconTap")
            RTVariable.SEARCH_SELF_CLICKED = 0
        }
    }

    private fun getRefreshStory(page: Int, gender_id: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getHomeData(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    page.toString(),
                    10.toString(),
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    viewModel.stories = response.payload.stories
                    searchAdapter.updateStories(viewModel.stories)
                } else {
                    Toast.makeText(
                        requireContext(),
                        response.message ?: "Failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun getRefreshMainStory(gender_id: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getStatusData(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    statusListGlobal = response.payload
                    RTVariable.statusListGlobal = statusListGlobal
                } else {
                    Toast.makeText(
                        requireContext(),
                        response.message ?: "Failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
            }
        }
    }

    fun View.isKeyboardVisible(): Boolean {
        val rect = android.graphics.Rect()
        this.getWindowVisibleDisplayFrame(rect)
        val screenHeight = this.rootView.height
        val keypadHeight = screenHeight - rect.bottom
        return keypadHeight > screenHeight * 0.15
    }

    override fun initView(savedInstanceState: Bundle?) {
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._35sdp)))
        isSearchStarted = false

        val layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        binding.creatorsRecycler.layoutManager = layoutManager
        binding.creatorsRecycler.itemAnimator = null
        binding.searchRecycler.itemAnimator = null

        creatorAdapter = CreatorAdapter { userId ->
            (requireActivity() as HomeActivity).hideNavigationView()
            findNavController().navigate(
                SearchNewFragmentDirections.actionSearchNewFragmentToProfileFragment(
                    "0",
                    userId.toString()
                )
            )
        }
        binding.creatorsRecycler.adapter = creatorAdapter

        searchAdapter = SearchAdapter(mutableListOf()) { position, click, clickedView ->
            when (click) {
                0 -> {
                    val bundle = Bundle().apply {
                        putParcelableArrayList(
                            "storyList",
                            ArrayList(
                                listOf<Story>(mapUserToStory(RTVariable.users_List[position]))
                                    ?: emptyList()
                            )
                        )
                        putInt("position", 0)
                    }
                    try {
                        findNavController().navigate(R.id.secondStoryFragment, bundle)
                    } catch (e: Exception) {
                        Log.e("HomeFragment", "Navigation failed: ${e.message}", e)
                        Toast.makeText(requireContext(), "Failed to open story", Toast.LENGTH_SHORT)
                            .show()
                    }
//                    findNavController().navigate(SearchFragmentDirections.actionSearchFragmentToStoryFragment(isMyStory = "0", myStoryData = MyStory(), otherStoryData =  mapUserToStory(userList[position])))
                }

                1 -> {
//                    val bundle = Bundle()
//                    bundle.putParcelable("userDetail",mapUserToUserDetailsX(userList[position]))
//                    findNavController().navigate(R.id.action_searchFragment_to_profileFragment, bundle)

                    findNavController().navigate(
                        SearchNewFragmentDirections.actionSearchNewFragmentToProfileFragment(
                            "0",
                            RTVariable.users_List[position].id.toString()
                        )
                    )

                }

                2 -> {
                    // Swap to "Following" at once, then call the API (same as the Followers page).
                    RTVariable.users_List.getOrNull(position)?.let { user ->
                        if (pendingFollow.add(user.id)) {
                            searchAdapter.setFollowState(user.id, true)
                            sendFollowChange(user.id, follow = true)
                        }
                    }
                }

                3, 5 -> {
                    val wasRequested = click == 5
                    RTVariable.users_List.getOrNull(position)?.takeIf { it.id !in pendingFollow }?.let { user ->
                        UnfollowUserDialog.show(
                            requireContext(), user.username ?: user.name, user.profile_image, cancelRequest = wasRequested
                        ) {
                            if (pendingFollow.add(user.id)) {
                                searchAdapter.setFollowState(user.id, false)
                                sendFollowChange(user.id, follow = false, wasRequested = wasRequested)
                            }
                        }
                    }
                }

                4 -> {

                    val targetUserId = RTVariable.USER_ID.toInt().toString()

                    // Safe check: if statusListGlobal is null or empty, show retry message and re-fetch
                    if (statusListGlobal == null || statusListGlobal!!.isEmpty()) {
                        Toast.makeText(
                            requireContext(),
                            "Loading stories, please wait...",
                            Toast.LENGTH_SHORT
                        ).show()
                        viewModel6.hitStatusDataApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(), LOGIN_DATA
                            )?.payload?.authToken, "0"
                        )
                        // No return – just don't navigate. The lambda will finish normally.
                    } else {
                        if (statusListGlobal!!.isEmpty()) {
                            return@SearchAdapter
                        }
                        val location = IntArray(2)
                        clickedView.getLocationOnScreen(location)
                        val centerX = location[0] + clickedView.width / 2
                        val centerY = location[1] + clickedView.height / 2
                        val intent = Intent(requireContext(), PlayStatusActivity::class.java)
                        val json = Gson().toJson(RTVariable.statusListGlobal)
                        intent.putExtra("story_list", json)
                        intent.putExtra("is_play_single", true)
                        intent.putExtra("user_id", targetUserId)
                        intent.putExtra("start_x", centerX)
                        intent.putExtra("start_y", centerY)
                        intent.putExtra("start_width", clickedView.width)
                        intent.putExtra("start_height", clickedView.height)
                        startActivity(intent)
                        //requireActivity().overridePendingTransition(R.anim.slide_up, 0)
                        requireActivity().overridePendingTransition(0, 0)
                    }
                }
            }

        }
        binding.searchRecycler.adapter = searchAdapter


        binding.swipeRefresh.isEnabled = true
        binding.filterIconBtn.isVisible = true
        binding.crossButton.isVisible = false
        binding.backBtn.isVisible = false

        binding.nestedScrollView2.visibility = View.GONE
        binding.nestedScrollView.visibility = View.VISIBLE
        binding.searchRecycler.visibility = View.GONE
        binding.creatorsRecycler.visibility = View.VISIBLE

        if (RTVariable.IS_USER_SEARCH_STARTED && RTVariable.SEARCH_TEXT.isNotEmpty()) {
            binding.searchEdittext.setText(RTVariable.SEARCH_TEXT)
            binding.filterIconBtn.isVisible = false
            binding.crossButton.isVisible = true
            binding.backBtn.isVisible = true
            searchAdapter.clearList()
            searchAdapter.updateList(RTVariable.users_List)
            binding.nestedScrollView2.visibility = View.VISIBLE
            binding.nestedScrollView.visibility = View.GONE
            binding.searchRecycler.visibility = View.VISIBLE
            binding.creatorsRecycler.visibility = View.GONE
        }

        binding.searchEdittext.doAfterTextChanged {
            val query = it?.toString()?.trim() ?: ""
            searchJob?.cancel()
            searchJob = lifecycleScope.launch {
                delay(400)
                if (query.isEmpty()) {
                    isSearchStarted = false
                    RTVariable.SEARCH_TEXT = ""
                    RTVariable.IS_USER_SEARCH_STARTED = false
                    binding.creatorsRecycler.visibility = View.VISIBLE
                    searchAdapter.clearList()
                    searchAdapter.updateList(mutableListOf())
                } else {
                    isSearchStarted = true
                    RTVariable.SEARCH_TEXT = query
                    RTVariable.IS_USER_SEARCH_STARTED = true
                    binding.nestedScrollView2.visibility = View.VISIBLE
                    binding.nestedScrollView.visibility = View.GONE
                    binding.crossButton.visibility = View.VISIBLE
                    binding.searchRecycler.visibility = View.VISIBLE
                    binding.creatorsRecycler.visibility = View.GONE
                    binding.filterIconBtn.isVisible = false
                    RTVariable.users_List.clear()
                    searchAdapter.clearList()
                    searchAdapter.updateList(mutableListOf())
                    hitSearchUserApi()
                }
            }
        }
    }

    /** Read on every return to the page, so a follow or unfollow made on a profile shows here too. */
    private fun fetchFollowingList() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.authToken
                val response = ApiRepository().getFollowingListApi(token, self = "true", other = "", otherUserId = "")
                if (response.status == 1 && response.code == 200) {
                    val before = myFollowingIds.toSet()
                    val now = response.payload.followingList
                        .filterNot { PrivateAccount.isRequested(it.follow_status) }
                        .map { it.following_id }.toSet()
                    myFollowingIds.clear()
                    myFollowingIds.addAll(now)
                    RTVariable.users_List.toList().forEach { user ->
                        if (user.id in pendingFollow) return@forEach
                        if (user.id in now && user.is_follow != 1) {
                            searchAdapter.setFollowState(user.id, true)
                        } else if (user.id in before && user.id !in now && user.is_follow == 1) {
                            searchAdapter.setFollowState(user.id, false)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SearchNewFragment", "Failed to fetch following list", e)
            }
        }
    }

    /** Rows whose follow / unfollow is on its way to the server. */
    private val pendingFollow = mutableSetOf<Int>()

    /**
     * Follow or unfollow from the results. The pill has already swapped, the list is not reloaded;
     * on failure the pill swaps back (same as the Followers page).
     */
    private fun sendFollowChange(userId: Int, follow: Boolean, wasRequested: Boolean = false) {
        val token = PrivateAccount.token(requireContext())
        lifecycleScope.launch {
            var ok = false
            var requested = false
            var message: String? = null
            try {
                val response = if (follow) {
                    RetrofitBuilder.apiService.followUser(token, FollowRequest(following_id = userId.toString()))
                } else {
                    RetrofitBuilder.apiService.unfollowUser(token, FollowRequest(unfollowId = userId.toString()))
                }
                message = response.message
                requested = follow && PrivateAccount.isRequested(response)
                ok = (response.status == 1 && response.code == 200) ||
                    (follow && message?.contains("already following", ignoreCase = true) == true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SearchNewFragment", "Follow change failed", e)
            }
            pendingFollow.remove(userId)
            when {
                // Private account: the follow is only a request until they accept.
                requested -> searchAdapter.setFollowState(userId, following = false, requested = true)
                ok -> if (follow) myFollowingIds.add(userId) else myFollowingIds.remove(userId)
                else -> {
                    searchAdapter.setFollowState(userId, !follow && !wasRequested, wasRequested)
                    context?.let { Toast.makeText(it, message ?: "Failed", Toast.LENGTH_SHORT).show() }
                }
            }
        }
    }

    private fun refreshData() {
        makeRefresh = true
        viewModel.currentPage = 1
        viewModel.hasMorePages = true
        viewModel.isFetchingNextPage = false
        selectedGender = 0
        hitServiceListApi(viewModel.currentPage, selectedGender)
        isSearchStarted = false
        binding.nestedScrollView2.visibility = View.GONE
        binding.nestedScrollView.visibility = View.VISIBLE
        binding.searchRecycler.visibility = View.GONE
        binding.creatorsRecycler.visibility = View.VISIBLE
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun onClick() {
        binding.mainLayout.setOnClickListener {
            //binding.homeFilterGenderRecycler.isVisible=false
        }
        binding.main.setOnClickListener {
            //binding.homeFilterGenderRecycler.isVisible=false
        }

        binding.filterIconBtn.setOnClickListener {
            // Open the new Bottom Sheet Filter here
            val filterBottomSheet = SearchFilterBottomSheetFragment()
            filterBottomSheet.show(parentFragmentManager, "SearchFilterBottomSheet")
        }
        binding.searchEdittext.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                binding.filterIconBtn.isVisible = false
                //binding.homeFilterGenderRecycler.isVisible=false
                binding.crossButton.isVisible = true
                binding.backBtn.isVisible = true
                binding.searchEdittext.apply {
                    isFocusable = true
                    isFocusableInTouchMode = true
                    requestFocus()
                    setSelection(getLength())
                }
            }
            false
        }
        binding.searchEdittext.setOnClickListener {
            binding.filterIconBtn.isVisible = false
            //binding.homeFilterGenderRecycler.isVisible=false
            binding.crossButton.isVisible = true
            binding.backBtn.isVisible = true
            binding.searchEdittext.apply {
                isFocusable = true
                isFocusableInTouchMode = true
                requestFocus()
                setSelection(getLength())
            }
        }
        binding.crossButton.setOnClickListener {
            binding.searchEdittext.setText("")
            isSearchStarted = false
        }

        binding.backBtn.setOnClickListener {
            binding.searchEdittext.setText("")
            searchAdapter.clearList()
            isSearchStarted = false
            binding.nestedScrollView2.visibility = View.GONE
            binding.nestedScrollView.visibility = View.VISIBLE
            binding.searchRecycler.visibility = View.GONE
            binding.creatorsRecycler.visibility = View.VISIBLE
            binding.filterIconBtn.isVisible = true
            //binding.homeFilterGenderRecycler.isVisible=false
            binding.crossButton.isVisible = false
            binding.backBtn.isVisible = false
            val text = binding.searchEdittext.text.toString().trim()
            if (text.isEmpty()) {
                val imm =
                    requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(binding.searchEdittext.windowToken, 0)
            }
        }
    }

    fun onGenderSelected(gender: Gender) {
        selectedGender = gender.id
        viewModel.currentPage = 1
        viewModel.hasMorePages = true
        viewModel.isFetchingNextPage = false
        viewModel.creatorList.clear()
        viewModel.fullCreatorList.clear()
        creatorAdapter.clearList()
        viewModel.filterById = gender.id
        viewModel.filterByName = gender.gender_name
        hitServiceListApi(viewModel.currentPage, selectedGender)
    }

    private var isBottomBarVisible = true
    private var lastScrollY = 0

    private fun setPagination() {
        binding.nestedScrollView.setOnScrollChangeListener(androidx.core.widget.NestedScrollView.OnScrollChangeListener { v, _, scrollY, _, _ ->
            val contentView = v.getChildAt(v.childCount - 1)
            if (contentView != null) {
                viewModel.searchScrollPosition = scrollY
                val scrollViewHeight = v.height
                val contentBottom = contentView.bottom
                val diff = contentBottom - (scrollY + scrollViewHeight)

                UserDataManager.postSearchCreatorScrollY(binding.root.context, scrollY)

                if (diff <= 400) {
                    if (!viewModel.isFetchingNextPage && viewModel.hasMorePages && !isSearchStarted) {
                        viewModel.isFetchingNextPage = true
                        viewModel.currentPage++
                        binding.bottomProgressBar.indeterminateDrawable = requireContext().createPinkProgressDrawable()
                        binding.bottomProgressBar.visibility = View.VISIBLE
                        hitLoadMoreCreators(viewModel.currentPage, selectedGender)
                        logD("SearchPagination:: Loading Page = ${viewModel.currentPage}")
                    }
                }
            }

            when {
                scrollY > lastScrollY + 10 -> {
                    if (isBottomBarVisible) {
                        isBottomBarVisible = false
                    }
                }

                scrollY < lastScrollY - 10 -> {
                    if (!isBottomBarVisible) {
                        isBottomBarVisible = true
                    }
                }
            }
            lastScrollY = scrollY
        })
    }

    private fun setPagination2() {
        binding.nestedScrollView2.setOnScrollChangeListener(androidx.core.widget.NestedScrollView.OnScrollChangeListener { v, _, scrollY, _, _ ->
            val contentView = v.getChildAt(v.childCount - 1) ?: return@OnScrollChangeListener
            val scrollViewHeight = v.height
            val contentBottom = contentView.bottom
            val diff = contentBottom - (scrollY + scrollViewHeight)
            UserDataManager.postSearchUserScrollY(binding.root.context, scrollY)
        })
    }

    private val animationDuration = 180L

    private fun showSearchBar() {
        if (binding.headerLayout2.translationY < 0) {
            binding.headerLayout2.animate()
                .translationY(0f)
                .setDuration(animationDuration)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
            binding.headerLayout2.isVisible = true
            binding.swipeRefresh.setPadding(0, 0, 0, binding.swipeRefresh.paddingBottom)
        }
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        scrollListener = context as? ScrollDirectionListener
        scrollListener2 = context as? ScrollDirectionListener
    }

    override fun onDetach() {
        super.onDetach()
        scrollListener = null
        scrollListener2 = null
    }

    override fun onResume() {
        super.onResume()
        fetchFollowingList()
        Log.e("IS_SEARCHING", "IS_SEARCHING>>> " + RTVariable.IS_USER_SEARCH_STARTED)
        // Ajay 2026-12-16 (no fluctuation): put the list back at its old place BEFORE the
        // first frame is drawn. Restoring it one frame later showed the top first and then
        // jumped down.
        if (RTVariable.IS_USER_SEARCH_STARTED) {
            val scrollY = UserDataManager.get_SearchUserScrollY(binding.root.context)
            val sv = binding.nestedScrollView2
            if (sv.scrollY != scrollY) sv.doOnPreDraw { sv.scrollTo(0, scrollY) }
        } else {
            val scrollY = UserDataManager.get_SearchCreatorScrollY(binding.root.context)
            val sv = binding.nestedScrollView
            if (sv.scrollY != scrollY) sv.doOnPreDraw { sv.scrollTo(0, scrollY) }
        }
    }

    override fun onPause() {
        RTVariable.SEARCH_MAIN_CURRENT_PAGE = viewModel.currentPage
        Log.e("IS_SEARCHING", "IS_SEARCHING>>> " + RTVariable.IS_USER_SEARCH_STARTED)
        Log.e("IS_SEARCHING", "IS_SEARCHING>>> " + RTVariable.SEARCH_TEXT)
        super.onPause()
    }

    fun hitSearchUserApi() {
        Log.e("TAG", "get search list: ${binding.searchEdittext.getString()}")
        viewModel2.hitSearchUsersList(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken ?: "", "1", "20", binding.searchEdittext.getString()
        )
    }

    private fun hitServiceListApi(page: Int, genderId: Int? = null) {
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.authToken

        viewModel.hitHomeDataApi(token, page.toString(), "5", genderId.toString())
        viewModel6.hitStatusDataApi(token, "0")
        viewModel.getCreatorList(token, page, genderId, binding.searchEdittext.getString())
    }

    private fun hitLoadMoreCreators(page: Int, genderId: Int? = null) {
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.authToken
        viewModel.getCreatorList(token, page, genderId, binding.searchEdittext.getString())
    }

    /**
     * Client-side filter applied to [viewModel.fullCreatorList].
     * Gender is handled server-side via API re-call.
     */
    private fun applyCreatorFilters(
        city: String,
        category: String,
        onlyVerified: Boolean,
        onlyOnline: Boolean
    ) {
        val filtered = viewModel.fullCreatorList.filter { creator ->
            val detail = creator.creatorDetail

            val cityMatch = city.isEmpty() ||
                detail?.city?.contains(city, ignoreCase = true) == true

            val categoryMatch = category.isEmpty() ||
                detail?.interest_name?.contains(category, ignoreCase = true) == true

            val verifiedMatch = !onlyVerified || detail?.is_creator == 1

            val onlineMatch = !onlyOnline || detail?.user_live_status == "1"

            cityMatch && categoryMatch && verifiedMatch && onlineMatch
        }
        creatorAdapter.clearList()
        creatorAdapter.addList(ArrayList(filtered))
    }

    private fun setObserver() {
        viewModel.getHomeLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            isRefreshedFromMenu = false
                            isHomeDataLoaded = true
                            isMediaUploaded = it.data.payload.is_story_uploaded
                            myStoryData = it.data.payload.my_story ?: MyStory()
                            viewModel.allStory = it.data.payload.stories
                            Log.e("TAG", "setObserver: ${viewModel.allStory}")
                            if (it.data.payload.posts.isNotEmpty()) {
                                searchAdapter.addStory(
                                    listOf(
                                        it.data.payload.my_story ?: MyStory()
                                    ), it.data.payload.stories
                                )
                            }
                            RTVariable.IS_SEARCH_MAIN_LOADED = true
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }

                    if (!makeRefresh) {
                        ProcessDialog.dismissDialog(true)
                    }
                    binding.swipeRefresh.finishRefresh()
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    if (!makeRefresh) {
                        ProcessDialog.dismissDialog(true)
                    }
                    binding.swipeRefresh.finishRefresh()
                }
            }
        }

        viewModel.getCreatorList().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "CreatorList success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1 && it.data.code == 200) {
                        val list = it.data.payload ?: emptyList()
                        if (makeRefresh || viewModel.currentPage == 1) {
                            viewModel.creatorList.clear()
                            viewModel.fullCreatorList.clear()
                            creatorAdapter.clearList()
                        }

                        if (list.isNotEmpty()) {
                            viewModel.creatorList.addAll(list)
                            viewModel.fullCreatorList.addAll(list)

                            val state = SearchFilterState
                            val hasFilters = state.city.isNotEmpty() || state.category.isNotEmpty()
                                || state.onlyVerified || state.onlyOnline
                            if (hasFilters) {
                                applyCreatorFilters(state.city, state.category, state.onlyVerified, state.onlyOnline)
                            } else {
                                creatorAdapter.addList(ArrayList(list))
                            }
                            viewModel.hasMorePages = list.size >= 10
                        } else {
                            viewModel.hasMorePages = false
                        }
                        viewModel.isDataLoaded = true
                    } else {
                        viewModel.hasMorePages = false
                        Toast.makeText(requireContext(), it.data?.message ?: "Failed", Toast.LENGTH_SHORT).show()
                    }

                    if (!makeRefresh) {
                        ProcessDialog.dismissDialog(true)
                    }
                    makeRefresh = false
                    viewModel.isFetchingNextPage = false
                    binding.swipeRefresh.finishRefresh()
                    binding.bottomProgressBar.visibility = View.GONE
                    binding.searchBottomProgressBar.visibility = View.GONE
                }

                Status.LOADING -> {
                    if (viewModel.currentPage > 1) {
                        binding.bottomProgressBar.indeterminateDrawable = requireContext().createPinkProgressDrawable()
                        binding.bottomProgressBar.visibility = View.VISIBLE
                    }
                }

                Status.ERROR -> {
                    Log.e("TAG", "CreatorList error: ${it.message}")
                    if (!makeRefresh) {
                        ProcessDialog.dismissDialog(true)
                    }
                    makeRefresh = false
                    viewModel.isFetchingNextPage = false
                    binding.swipeRefresh.finishRefresh()
                    binding.bottomProgressBar.visibility = View.GONE
                    binding.searchBottomProgressBar.visibility = View.GONE
                }
            }
        }

        viewModel.addStoryLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Add story success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            hitServiceListApi(viewModel.currentPage, selectedGender)
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //if (viewModel.currentPage==1) ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getGenderLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels Gender success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            var data = it.data.payload.genderList
                            genderList = data
                            Log.d("TAG", "setOsdcdcbserver: ${it.data.payload}")
                            if (selectedGender == null) {
                                viewModel.filterById = data[0].id
                                viewModel.filterByName = data[0].gender_name
                            } else {
                                // No longer setting text
                            }
                            viewModel.currentPage = 1
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel2.getUsersListLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "get search list: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            RTVariable.users_List.clear()
                            val users = it.data.payload.users.toMutableList()
                            users.forEach { user ->
                                if (myFollowingIds.contains(user.id)) {
                                    user.is_follow = 1
                                }
                            }
                            RTVariable.users_List.addAll(users)
                            searchAdapter.clearList()
                            searchAdapter.updateList(RTVariable.users_List)
                            if (isSearchStarted) {
                                binding.searchRecycler.visibility = View.VISIBLE
                                binding.creatorsRecycler.visibility = View.GONE
                            }
                            RTVariable.IS_SEARCH_MAIN_LOADED = true
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.LOADING -> {
//                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel6.getStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Status success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            statusListGlobal = it.data.payload
                            RTVariable.statusListGlobal = statusListGlobal
                            Log.e("TAG", "Status success: ${statusListGlobal}")
                        }
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                }
            }
        }
    }

    private fun keyboardListener() {
        view?.let {
            ViewCompat.setOnApplyWindowInsetsListener(it) { _, insets ->
                val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
                if (imeVisible) {
                    (activity as? com.app.hihlo.ui.home.activity.HomeActivity)?.hideNavigationView()
                } else {
                    (activity as? com.app.hihlo.ui.home.activity.HomeActivity)?.showNavigationView()
                }
                insets
            }
        }
    }

    fun mapUserToStory(user: SearchUserListResponse.Payload.User): Story {
        return Story(
            asset_type = user.myStory?.asset_type ?: "",
            asset_url = user.myStory?.url ?: "",
            id = user.myStory?.id ?: 0,
            is_seen = user.is_seen ?: 0,
            userDetail = UserDetails(
                name = user.name,
                username = user.username,
                profile_image = user.profile_image,
                city = user.city,
                country = user.country,
                gender_id = null, // not present in User
                gender_name = user.gender_name,
                email = user.email,
                role = user.role,
                is_creator = user.is_creator.toString() // converting Boolean to String
            )
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data) // Always call super
        Log.i("TAG", "onActivityResult: " + "outside")
        if (resultCode == RESULT_OK) {
            when (requestCode) {
                REQUEST_CODE_CROP_VIDEO -> {
                    val file = File(UserPreference.seletedUri.path)
                    uploadImage(file, "V")
                }

                UCrop.REQUEST_CROP -> {
                    val resultUri = UCrop.getOutput(data!!)
                    Log.i("TAG", "onActivityResult: " + resultUri)
                    val file = MediaUtils.uriToFile(resultUri ?: Uri.EMPTY, requireActivity())
                    uploadImage(file, "I")
                }
            }
        } else {
            Log.w("HomeFragment", " cropping was cancelled or failed with code: $resultCode")
        }
    }

    fun initializeS3Client(accessKey: String, secretKey: String): AmazonS3Client {
        val credentials = BasicAWSCredentials(accessKey, secretKey)
        // Increase timeout settings
        val clientConfig = com.amazonaws.ClientConfiguration()
        clientConfig.connectionTimeout = 120000 // 120 sec
        clientConfig.socketTimeout = 120000 // 120 sec
        clientConfig.maxErrorRetry = 5 // Retry in case of network issues
        return AmazonS3Client(credentials)
    }

    fun uploadImageToS3(
        context: Context,
        file: File,
        bucketName: String,
        objectKey: String,
        accessKey: String,
        secretKey: String,
        assetType: String,
    ) {
        // Initialize S3 client
        val s3Client = initializeS3Client(accessKey, secretKey)

        // Initialize TransferUtility
        val transferUtility = TransferUtility.builder()
            .context(context)
            .s3Client(s3Client)
            .build()

        com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler.getInstance(
            context
        )

        // Start the upload
        val uploadObserver = transferUtility.upload(bucketName, objectKey, file)
        ProcessDialog.showDialog(requireContext(), true)
        // Listen to upload events
        uploadObserver.setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                if (state == TransferState.COMPLETED) {
                    ProcessDialog.dismissDialog(true)
                    val urlCdn = Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.AWS_CDN_URL
                    val slash = "/"
                    val mediaUrl = "$urlCdn$slash$objectKey"
                    println("Image URL: $mediaUrl")
                    val caption = "Test Caption"
                    uploadStory(listOf(file), caption)
                    /*viewModel.hitAddStoryDataApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken,
                        AddStoryRequest(
                            assetUrl = mediaUrl,
                            assetType = assetType,
                            caption = caption
                        )
                    )*/

                } else if (state == TransferState.FAILED) {
                    // Handle failure
                    println("Upload failed")
                }
            }

            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {
                // Handle progress
                val percentDone = (bytesCurrent.toFloat() / bytesTotal.toFloat() * 100).toInt()
                println("Progress: $percentDone%")
            }

            override fun onError(id: Int, ex: Exception) {
                ProcessDialog.dismissDialog(true)
                // Handle error
                ex.printStackTrace()
            }
        })
    }
    private fun uploadStory(mediaFiles: List<File>, caption: String) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        val assetType = MultipartUtils.resolveAssetType(mediaFiles)
        viewModel.hitAddStoryDataApiMultiPart(
            token = authToken,
            assetType = assetType,
            caption = caption,
            mediaFiles = mediaFiles
        )

    }
    private fun uploadImage(imageFile: File, assetType: String) {
        val s3Data = Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.S3Details
        val bucketName = s3Data?.BUCKET_NAME
        val objectKey = "${System.currentTimeMillis()}"
        uploadImageToS3(
            requireContext(),
            imageFile,
            bucketName ?: "",
            objectKey,
            s3Data?.ACCESS_KEY ?: "",
            s3Data?.SECRET_KEY ?: "",
            assetType
        )
    }
}