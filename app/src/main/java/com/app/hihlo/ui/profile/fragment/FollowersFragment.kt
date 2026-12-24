package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.sizeToNameFont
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
import androidx.recyclerview.widget.RecyclerView
import android.widget.TextView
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
import com.app.hihlo.utils.PrivateAccount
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
    // Swipe tabs (Ajay 2026-12-14): one adapter + page per tab, both loaded.
    private lateinit var followersAdapter: AdapterFollowers
    private lateinit var followingAdapter: AdapterFollowers
    /** The adapter of the tab on screen. */
    private val adapterFollowers: AdapterFollowers
        get() = if (screenCheck == "following") followingAdapter else followersAdapter
    private fun bothAdapters() = listOf(followersAdapter, followingAdapter)
    /** Page views by position (0 = Followers, 1 = Following), once created. */
    private val pages = arrayOfNulls<View>(2)
    private fun page(tab: String): View? = pages[if (tab == "following") 1 else 0]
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
        binding.titleVerifiedTick.sizeToNameFont(binding.title)
        updateTabs()
        setUI()

        // ── Pull-to-refresh: set on each page in loadRcv ───────────────────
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
                    bothAdapters().forEach { it.updateStories(viewModel5.stories) }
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
    private var listBottomPad = 0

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
                // Never give the strip a height of 0: in a ConstraintLayout that means
                // MATCH_CONSTRAINT and it covers the whole page in black (Galaxy S24 bug).
                b.navBarStrip.isVisible = nav > 0
                if (nav > 0 && b.navBarStrip.layoutParams.height != nav) {
                    b.navBarStrip.layoutParams = b.navBarStrip.layoutParams.also { it.height = nav }
                }
                listBottomPad = nav + resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._4sdp)
                pages.filterNotNull().forEach { pg ->
                    val rv = pg.findViewById<RecyclerView>(R.id.pageRecycler)
                    if (rv.paddingBottom != listBottomPad) rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, listBottomPad)
                }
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
        val index = if (tab == "following") 1 else 0
        if (binding.followersPager.currentItem != index) binding.followersPager.setCurrentItem(index, true)
    }

    /** "9 Followers" / "14 Following"; selected tab white with magenta underline, other grey. */
    private fun updateTabs() {
        val b = _binding ?: return
        b.tabFollowersText.text = followersCount?.let { "$it Followers" } ?: "Followers"
        b.tabFollowingText.text = followingCount?.let { "$it Following" } ?: "Following"
        showTabProgress(if (screenCheck == "following") 1f else 0f)
    }

    /**
     * Tab look for a pager position 0..1 (0 = Followers, 1 = Following): the magenta underline
     * slides under the tabs with the finger and the titles fade between white and grey.
     */
    private fun showTabProgress(progress: Float) {
        val b = _binding ?: return
        if (b.tabFollowers.width == 0) {
            b.tabFollowers.post { showTabProgress(progress) }
            return
        }
        val p = progress.coerceIn(0f, 1f)
        val evaluator = android.animation.ArgbEvaluator()
        b.tabFollowersText.setTextColor(evaluator.evaluate(p, Color.WHITE, TAB_GREY) as Int)
        b.tabFollowingText.setTextColor(evaluator.evaluate(p, TAB_GREY, Color.WHITE) as Int)
        b.tabFollowersLine.visibility = View.VISIBLE
        b.tabFollowingLine.visibility = View.INVISIBLE
        b.tabFollowersLine.translationX = p * b.tabFollowers.width
    }

    private fun loadRcv(){
        followersAdapter = AdapterFollowers(isMyProfile, ::getSelectedUser).apply { from = "followers" }
        followingAdapter = AdapterFollowers(isMyProfile, ::getSelectedUser).apply { from = "following" }
        val pager = binding.followersPager
        pager.offscreenPageLimit = 1
        pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = 2
            override fun getItemViewType(position: Int) = position
            override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val v = android.view.LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_followers_page, parent, false)
                v.layoutParams = RecyclerView.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                val rv = v.findViewById<RecyclerView>(R.id.pageRecycler)
                rv.layoutManager = LinearLayoutManager(parent.context, LinearLayoutManager.VERTICAL, false)
                rv.adapter = if (viewType == 1) followingAdapter else followersAdapter
                if (listBottomPad > 0) rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, listBottomPad)
                v.findViewById<com.scwang.smart.refresh.layout.SmartRefreshLayout>(R.id.pageRefresh)
                    .setOnRefreshListener { loadList(if (viewType == 1) "following" else "followers") }
                pages[viewType] = v
                // Show what already arrived for this page.
                applyPlaceholder(if (viewType == 1) "following" else "followers")
                return object : RecyclerView.ViewHolder(v) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
        }
        pager.setCurrentItem(if (screenCheck == "following") 1 else 0, false)
        pager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                showTabProgress(position + positionOffset)
            }
            override fun onPageSelected(position: Int) {
                screenCheck = if (position == 1) "following" else "followers"
                showTabProgress(position.toFloat())
                _binding?.noDataFoundPlaceholder?.isVisible = false
                logLayout(screenCheck)
            }
        })
    }

    /** Empty text per page: "No Followers" / "No Following" once that list came back empty. */
    private val loaded = mutableMapOf<String, Boolean>()
    /** Tab whose last load failed (list could not be read / no network): shows a retry text. */
    private val failed = mutableMapOf<String, Boolean>()
    /** One quiet automatic retry per tab before the failure text is shown. */
    private val retried = mutableSetOf<String>()
    /** Last failure reason per tab (exception / server answer), shown small under the failure text. */
    private val lastError = mutableMapOf<String, String>()

    /**
     * Ajay 2026-12-15: the failing phone is not his (no adb), so the reason must be readable
     * from a screenshot. Big title, then the check in small grey text. Only used in the
     * failure / odd cases, the normal page is unchanged.
     */
    private fun withCheck(title: String, check: String): CharSequence {
        val sb = android.text.SpannableStringBuilder(title).append("\n\n")
        val start = sb.length
        sb.append(check.trim())
        sb.setSpan(android.text.style.RelativeSizeSpan(0.5f), start, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(android.text.style.ForegroundColorSpan(TAB_GREY), start, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.NORMAL), start, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    private fun deviceLine(): String =
        "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (${android.os.Build.VERSION.SDK_INT})"
    private fun applyPlaceholder(tab: String) {
        val pg = page(tab) ?: return
        val count = (if (tab == "following") followingAdapter else followersAdapter).itemCount
        val showFail = failed[tab] == true && count == 0
        val empty = loaded[tab] == true && count == 0
        pg.findViewById<TextView>(R.id.pagePlaceholder).apply {
            text = when {
                showFail -> withCheck("Couldn't load list\nPull down to try again", "${lastError[tab].orEmpty()}\n${deviceLine()}")
                tab == "following" -> "No Following"
                else -> "No Followers"
            }
            isVisible = showFail || empty
        }
    }

    /**
     * Followers / Following list answer (Ajay 2026-12-15, list missing on some phones): the list
     * is shown whenever the server sent one; a failure is no longer silent (it used to leave the
     * page blank with no text): it is logged under FOLLOW_LIST, retried once, then shown.
     */
    private fun onListResult(tab: String, res: com.app.hihlo.utils.network_utils.Resources<com.app.hihlo.model.following_list.response.FollowingListResponse>) {
        if (_binding == null) return
        when (res.status) {
            Status.LOADING -> {
                ProcessDialog.showDialog(requireContext(), true)
                return
            }
            Status.SUCCESS -> {
                val data = res.data
                val list = if (tab == "following") data?.payload?.followingList else data?.payload?.followersList
                if (data != null && data.status == 1 && data.code == 200 && list != null) {
                    if (tab == "following") followingCount = list.size else followersCount = list.size
                    updateTabs()
                    (if (tab == "following") followingAdapter else followersAdapter).setData(list)
                    loaded[tab] = true
                    failed[tab] = false
                    retried.remove(tab)
                } else {
                    Log.e("FOLLOW_LIST", "$tab: server said status=${data?.status} code=${data?.code} message=${data?.message}")
                    lastError[tab] = "server: status ${data?.status}, code ${data?.code}, ${data?.message.orEmpty()}".take(160)
                    failed[tab] = true
                    if (!data?.message.isNullOrBlank()) Toast.makeText(requireContext(), data?.message, Toast.LENGTH_SHORT).show()
                }
            }
            Status.ERROR -> {
                Log.e("FOLLOW_LIST", "$tab list failed: ${res.message}")
                if (retried.add(tab)) {
                    // First failure (slow network, server hiccup): try once more quietly.
                    viewLifecycleOwner.lifecycleScope.launch {
                        delay(1500)
                        if (_binding != null) loadList(tab)
                    }
                    return
                }
                lastError[tab] = res.message.orEmpty().take(160)
                failed[tab] = true
                Toast.makeText(requireContext(), res.message ?: "Couldn't load list", Toast.LENGTH_SHORT).show()
            }
        }
        applyPlaceholder(tab)
        ProcessDialog.dismissDialog(true)
        finishRefresh(tab)
        logLayout(tab)
    }

    /**
     * Ajay 2026-12-15: same account shows the list on one phone and not on another. Writes the
     * page's real sizes and state to logcat (tag FOLLOW_LIST) once the rows are laid out, so the
     * failing phone tells us whether the rows are there but hidden/zero-size, or never arrived.
     */
    /**
     * Rows arrived but the list is not really on screen (zero / tiny size, nothing drawn), or
     * the server sent 0 rows while the profile counts say there are some: shows the check in
     * small text over the page so a screenshot from the failing phone tells why. Hidden otherwise.
     */
    private fun showOddCheck(tab: String, pg: View?, rv: RecyclerView?) {
        val bb = _binding ?: return
        val currentTab = if (bb.followersPager.currentItem == 1) "following" else "followers"
        if (tab != currentTab) return
        val rows = (if (tab == "following") followingAdapter else followersAdapter).itemCount
        val expected = if (tab == "following") args.followingCount.toIntOrNull() else args.followersCount.toIntOrNull()
        val minH = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._40sdp)
        val problem = when {
            rows > 0 && (rv == null || pg?.isShown != true) -> "rows $rows but list page not on screen"
            rows > 0 && rv != null && rv.height < minH -> "rows $rows but list height ${rv.height}px"
            rows > 0 && rv != null && rv.childCount == 0 -> "rows $rows but 0 drawn (list ${rv.width}x${rv.height})"
            loaded[tab] == true && rows == 0 && (expected ?: 0) > 0 -> "server sent 0 rows, profile says $expected"
            else -> null
        }
        val check = bb.noDataFoundPlaceholder
        if (problem == null) {
            check.isVisible = false
            return
        }
        val pager = bb.followersPager
        check.textSize = 10f
        check.setTextColor(TAB_GREY)
        check.translationZ = 100f
        check.text = "Check: $problem\n${com.app.hihlo.model.following_list.FollowListParser.lastInfo[if (tab == "following") "followingList" else "followersList"].orEmpty()}\n" +
            "pager ${pager.width}x${pager.height}, screen ${resources.displayMetrics.widthPixels}x${resources.displayMetrics.heightPixels}, " +
            "font ${resources.configuration.fontScale}\n${deviceLine()}"
        check.isVisible = true
    }

    private fun logLayout(tab: String) {
        val b = _binding ?: return
        b.root.postDelayed({
            val bb = _binding ?: return@postDelayed
            val pg = page(tab)
            val rv = pg?.findViewById<RecyclerView>(R.id.pageRecycler)
            val dm = resources.displayMetrics
            Log.d("FOLLOW_LIST", "$tab layout: sdk=${android.os.Build.VERSION.SDK_INT} " +
                "device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} " +
                "screen=${dm.widthPixels}x${dm.heightPixels} dpi=${dm.densityDpi} font=${resources.configuration.fontScale} " +
                "root=${bb.root.width}x${bb.root.height} padTop=${bb.root.paddingTop} " +
                "pager=${bb.followersPager.width}x${bb.followersPager.height} item=${bb.followersPager.currentItem} " +
                "page=${pg?.width}x${pg?.height} shown=${pg?.isShown} " +
                "list=${rv?.width}x${rv?.height} padBottom=${rv?.paddingBottom} children=${rv?.childCount} " +
                "rows=${(if (tab == "following") followingAdapter else followersAdapter).itemCount} " +
                "navStrip=${bb.navBarStrip.height}")
            showOddCheck(tab, pg, rv)
        }, 600)
    }
    private fun finishRefresh(tab: String) {
        page(tab)?.findViewById<com.scwang.smart.refresh.layout.SmartRefreshLayout>(R.id.pageRefresh)?.finishRefresh()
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
                bothAdapters().forEach { it.setFollowState(userId, true) }
                getSendFollow(userId.toString())
            }
            3 -> {
                if (userId in pendingFollow) return
                UnfollowUserDialog.show(requireContext(), targetUsername, targetProfilePic) {
                    if (!pendingFollow.add(userId)) return@show
                    bothAdapters().forEach { it.setFollowState(userId, false) }
                    getSendUnFollow(userId.toString())
                }
            }
            5 -> {
                if (userId in pendingFollow) return
                UnfollowUserDialog.show(requireContext(), targetUsername, targetProfilePic, cancelRequest = true) {
                    if (!pendingFollow.add(userId)) return@show
                    bothAdapters().forEach { it.setFollowState(userId, false) }
                    sendFollowChange(userId.toString(), follow = false, wasRequested = true)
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
    private fun sendFollowChange(user_id: String, follow: Boolean, wasRequested: Boolean = false) {
        val id = user_id.toIntOrNull() ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            var ok = false
            var requested = false
            var message: String? = null
            try {
                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
                val response = if (follow) {
                    RetrofitBuilder.apiService.followUser(token = token, FollowRequest(following_id = user_id))
                } else {
                    RetrofitBuilder.apiService.unfollowUser(token = token, FollowRequest(unfollowId = user_id))
                }
                requested = follow && PrivateAccount.isRequested(response)
                ok = response.status == 1 && response.code == 200
                message = response.message
            } catch (e: Exception) {
                Log.e("FOLLOW", "Follow change failed: ${e.message}")
            }
            pendingFollow.remove(id)
            if (_binding == null) return@launch
            if (requested) {
                // Private account: the follow is only a request until they accept.
                bothAdapters().forEach { it.setFollowState(id, following = false, requested = true) }
            } else if (!ok) {
                bothAdapters().forEach { it.setFollowState(id, !follow && !wasRequested, wasRequested) }
                Toast.makeText(requireContext(), message ?: "Failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Loads both tabs' lists (both pages are swipeable), plus stories. */
    private fun setUI() {
        loadList("followers")
        loadList("following")
        viewModel5.hitHomeDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "1", "10", "0")
        viewModel6.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
    }

    private fun loadList(tab: String) {
        val token = "Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
        val self = if (isMyProfile == "1") "true" else ""
        val other = if (isMyProfile == "1") "" else "true"
        val other_id = if (isMyProfile == "1") "" else userId
        if (tab == "following") {
            viewModel.hitFollowingListDataApi(token, self = self, other = other, otherUserId = other_id)
        } else {
            viewModel.hitFollowersDataApi(token, self = self, other = other, otherUserId = other_id)
        }
    }
    private fun setObserver() {
        viewModel.getFollowersLiveData().observe(viewLifecycleOwner) { onListResult("followers", it) }
        viewModel.getFollowingListLiveData().observe(viewLifecycleOwner) { onListResult("following", it) }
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
                            bothAdapters().forEach { a -> a.addStory(listOf(it.data.payload.my_story ?: MyStory()), it.data.payload.stories) }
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
