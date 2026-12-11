package com.app.hihlo.ui.home.bottom_sheet

import com.app.hihlo.utils.uiDensity
import android.app.Dialog
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetLikedUsersBinding
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Actor
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.adapter.AdapterLikedUsers
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Shows a list of actors exactly as the backend returned them.
 * No lookups, no caches, no resolvers. More pages are fetched by the caller (onLoadMore)
 * and handed in through appendUsers().
 */
class LikedUsersBottomSheet : BottomSheetDialogFragment() {

    override fun getTheme(): Int = R.style.BottomSheetDialogTheme

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_USERS = "arg_users"
        private const val ARG_GROUP_KEY = "arg_group_key"

        fun newInstance(users: ArrayList<Actor>, title: String = "Likes", groupKey: String? = null) =
            LikedUsersBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putParcelableArrayList(ARG_USERS, users)
                    putString(ARG_GROUP_KEY, groupKey)
                }
            }
    }

    private var _binding: BottomSheetLikedUsersBinding? = null
    private val binding get() = _binding!!

    private var users: ArrayList<Actor> = arrayListOf()
    private var sheetTitle = "Likes"
    var groupKey: String? = null
        private set

    private var adapter: AdapterLikedUsers? = null
    private var hasMorePages = true

    var onUserClick: ((Actor) -> Unit)? = null
    var onFollowClick: ((Actor, Int) -> Unit)? = null
    var onLoadMore: (() -> Unit)? = null
    var onDismissAction: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sheetTitle = arguments?.getString(ARG_TITLE) ?: "Likes"
        users = arguments?.getParcelableArrayList(ARG_USERS) ?: arrayListOf()
        groupKey = arguments?.getString(ARG_GROUP_KEY)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetLikedUsersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener { styleSheet(dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet)) }
        return dialog
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            styleSheet(findViewById(com.google.android.material.R.id.design_bottom_sheet))
        }
    }

    private fun styleSheet(sheet: View?) {
        sheet ?: return
        sheet.setBackgroundColor(Color.TRANSPARENT)
        sheet.background = null
        val maxHeight = (resources.displayMetrics.heightPixels * 0.75).toInt()
        sheet.layoutParams.height = maxHeight
        BottomSheetBehavior.from(sheet).apply {
            peekHeight = maxHeight
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvSheetTitle.text = sheetTitle
        binding.btnCloseSheet.setOnClickListener { dismiss() }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val d = resources.displayMetrics.uiDensity
            binding.rvLikedUsers.setPadding(0, (8 * d).toInt(), 0, nav + (24 * d).toInt())
            insets
        }

        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.userId?.toString()

        binding.tvEmptyPlaceholder.isVisible = users.isEmpty()
        binding.rvLikedUsers.isVisible = users.isNotEmpty()
        if (users.isEmpty()) return

        adapter = AdapterLikedUsers(
            initial = users,
            myUserId = myUserId,
            onUserClick = { dismiss(); onUserClick?.invoke(it) },
            onFollowClick = { actor, action -> onFollowClick?.invoke(actor, action) }
        )
        binding.rvLikedUsers.adapter = adapter

        binding.rvLikedUsers.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                if (dy > 0 && hasMorePages && lm.itemCount > 0 &&
                    lm.findLastVisibleItemPosition() >= lm.itemCount - 1 &&
                    adapter?.isCurrentlyLoadingMore() != true
                ) {
                    showLoadingMore(true)
                    onLoadMore?.invoke()
                }
            }
        })
    }

    fun setHasMore(hasMore: Boolean) {
        hasMorePages = hasMore
        if (!hasMore) showLoadingMore(false)
    }

    /** Append the next page from the backend. Only de-duplicates by the actor's id from the JSON. */
    fun appendUsers(more: List<Actor>) {
        val seen = users.mapNotNull { it.id }.toHashSet()
        val added = more.filter { it.id == null || seen.add(it.id) }
        showLoadingMore(false)
        if (added.isNotEmpty()) {
            users.addAll(added)
            _binding?.tvEmptyPlaceholder?.isVisible = false
            _binding?.rvLikedUsers?.isVisible = true
            adapter?.setData(users)
        }
    }

    fun showLoadingMore(show: Boolean) {
        if (!hasMorePages && show) return
        adapter?.setLoadingMore(show)
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onDismissAction?.invoke()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
/*
package com.app.hihlo.ui.home.bottom_sheet

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetLikedUsersBinding
import com.app.hihlo.model.notification.response.GetNotificationListResponse
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.adapter.AdapterLikedUsers
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LikedUsersBottomSheet : BottomSheetDialogFragment() {

    override fun getTheme(): Int = R.style.BottomSheetDialogTheme

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_USERS = "arg_users"
        private const val ARG_GROUP_KEY = "arg_group_key"

        fun newInstance(
            users: ArrayList<GetNotificationListResponse.Payload>,
            title: String = "Likes",
            groupKey: String? = null
        ): LikedUsersBottomSheet {
            return LikedUsersBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putParcelableArrayList(ARG_USERS, users)
                    putString(ARG_GROUP_KEY, groupKey)
                }
            }
        }
    }

    private var _binding: BottomSheetLikedUsersBinding? = null
    private val binding get() = _binding!!

    private var usersList: ArrayList<GetNotificationListResponse.Payload> = arrayListOf()
    private var sheetTitle: String = "Likes"
    var groupKey: String? = null
        private set

    private var adapter: AdapterLikedUsers? = null
    private var hasMorePages: Boolean = true

    private val localAvatarCache: MutableMap<String, String> = mutableMapOf()
    private val localLocationCache: MutableMap<String, String> = mutableMapOf()
    private val localVerifiedCache: MutableMap<String, Boolean> = mutableMapOf()

    var onUserClick: ((GetNotificationListResponse.Payload) -> Unit)? = null
    var onFollowClick: ((GetNotificationListResponse.Payload, Int) -> Unit)? = null
    var onLoadMore: (() -> Unit)? = null
    var avatarResolver: ((GetNotificationListResponse.Payload) -> String?)? = null
    var locationResolver: ((GetNotificationListResponse.Payload) -> String?)? = null
    var isVerifiedResolver: ((GetNotificationListResponse.Payload) -> Boolean)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sheetTitle = arguments?.getString(ARG_TITLE) ?: "Likes"
        usersList = arguments?.getParcelableArrayList(ARG_USERS) ?: arrayListOf()
        groupKey = arguments?.getString(ARG_GROUP_KEY)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetLikedUsersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                bottomSheet.setBackgroundColor(Color.TRANSPARENT)
                bottomSheet.background = null
                val displayMetrics = resources.displayMetrics
                val maxSheetHeight = (displayMetrics.heightPixels * 0.75).toInt()
                bottomSheet.layoutParams.height = maxSheetHeight
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.peekHeight = maxSheetHeight
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
        return dialog
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.apply {
                setBackgroundColor(Color.TRANSPARENT)
                background = null
                val displayMetrics = resources.displayMetrics
                val maxSheetHeight = (displayMetrics.heightPixels * 0.75).toInt()
                layoutParams.height = maxSheetHeight
                val behavior = BottomSheetBehavior.from(this)
                behavior.peekHeight = maxSheetHeight
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvSheetTitle.text = sheetTitle
        binding.btnCloseSheet.setOnClickListener { dismiss() }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val navBarInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val basePadding = (24 * resources.displayMetrics.uiDensity).toInt()
            binding.rvLikedUsers.setPadding(
                0,
                (8 * resources.displayMetrics.uiDensity).toInt(),
                0,
                navBarInset + basePadding
            )
            insets
        }

        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.userId?.toString()

        if (usersList.isEmpty()) {
            binding.tvEmptyPlaceholder.isVisible = true
            binding.rvLikedUsers.isVisible = false
        } else {
            binding.tvEmptyPlaceholder.isVisible = false
            binding.rvLikedUsers.isVisible = true

            adapter = AdapterLikedUsers(
                usersList = usersList,
                myUserId = myUserId,
                avatarResolver = { user ->
                    val key = AdapterLikedUsers.normalizeUserKey(user.getEffectiveUsername()) ?: ""
                    localAvatarCache[key]
                        ?: avatarResolver?.invoke(user)
                        ?: user.getEffectiveProfileImage()
                },
                locationResolver = { user ->
                    val key = AdapterLikedUsers.normalizeUserKey(user.getEffectiveUsername()) ?: ""
                    localLocationCache[key]
                        ?: locationResolver?.invoke(user)
                        ?: user.getEffectiveLocation()
                },
                isVerifiedResolver = { user ->
                    val key = AdapterLikedUsers.normalizeUserKey(user.getEffectiveUsername()) ?: ""
                    localVerifiedCache[key]
                        ?: isVerifiedResolver?.invoke(user)
                        ?: user.getEffectiveIsCreator()
                },
                onUserClick = { user ->
                    dismiss()
                    onUserClick?.invoke(user)
                },
                onFollowClick = { user, action ->
                    onFollowClick?.invoke(user, action)
                }
            )
            binding.rvLikedUsers.adapter = adapter

            binding.rvLikedUsers.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    super.onScrolled(recyclerView, dx, dy)
                    val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                    val totalItemCount = lm.itemCount
                    val lastVisibleItem = lm.findLastVisibleItemPosition()
                    if (dy > 0 && hasMorePages && totalItemCount > 0 && lastVisibleItem >= totalItemCount - 1 && adapter?.isCurrentlyLoadingMore() != true) {
                        showLoadingMore(true)
                        onLoadMore?.invoke()
                    }
                }
            })

            adapter?.let { prefetchMissingData(usersList, it) }
        }
    }

    fun setHasMore(hasMore: Boolean) {
        this.hasMorePages = hasMore
        if (!hasMore) {
            showLoadingMore(false)
        }
    }

    fun appendUsers(newUsers: List<GetNotificationListResponse.Payload>) {
        val currentKeys = usersList.mapNotNull {
            val id = it.getEffectiveSenderId()?.toString()
            val user = AdapterLikedUsers.normalizeUserKey(it.getEffectiveUsername())
            when {
                !id.isNullOrBlank() -> "ID_$id"
                !user.isNullOrBlank() -> "USER_$user"
                else -> "ITEM_${it.id}"
            }
        }.toMutableSet()

        val added = mutableListOf<GetNotificationListResponse.Payload>()
        for (u in newUsers) {
            val id = u.getEffectiveSenderId()?.toString()
            val user = AdapterLikedUsers.normalizeUserKey(u.getEffectiveUsername())
            val key = when {
                !id.isNullOrBlank() -> "ID_$id"
                !user.isNullOrBlank() -> "USER_$user"
                else -> "ITEM_${u.id}"
            }
            if (currentKeys.add(key)) {
                usersList.add(u)
                added.add(u)
            }
        }

        showLoadingMore(false)
        if (added.isNotEmpty()) {
            _binding?.tvEmptyPlaceholder?.isVisible = false
            _binding?.rvLikedUsers?.isVisible = true
            adapter?.setData(usersList)
            adapter?.let { prefetchMissingData(added, it) }
        }
    }

    fun showLoadingMore(show: Boolean) {
        if (!hasMorePages && show) return
        adapter?.setLoadingMore(show)
    }

    private fun prefetchMissingData(list: List<GetNotificationListResponse.Payload>, adapter: AdapterLikedUsers) {
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            var hasUpdates = false
            for (item in list) {
                val username = item.getEffectiveUsername() ?: continue
                val cleanKey = AdapterLikedUsers.normalizeUserKey(username) ?: continue

                val loc = localLocationCache[cleanKey] ?: locationResolver?.invoke(item) ?: item.getEffectiveLocation()
                val avatar = localAvatarCache[cleanKey] ?: avatarResolver?.invoke(item) ?: item.getEffectiveProfileImage()

                if (loc.isNullOrBlank() || avatar.isNullOrBlank()) {
                    val cleanSearchKey = username.trim().trimStart('@')
                    try {
                        val res = ApiRepository().getSearchUsersListApi(token, "1", "10", cleanSearchKey)
                        if (res.status == 1 && res.payload.users.isNotEmpty()) {
                            val match = res.payload.users.find {
                                it.username?.equals(cleanSearchKey, ignoreCase = true) == true ||
                                it.name?.equals(cleanSearchKey, ignoreCase = true) == true ||
                                AdapterLikedUsers.normalizeUserKey(it.username) == cleanKey ||
                                AdapterLikedUsers.normalizeUserKey(it.name) == cleanKey
                            } ?: res.payload.users.first()

                            val matchedLoc = listOfNotNull(match.city?.takeIf { it.isNotBlank() }, match.country?.takeIf { it.isNotBlank() }).joinToString(", ")
                            if (matchedLoc.isNotBlank()) {
                                localLocationCache[cleanKey] = matchedLoc
                            }
                            if (!match.profile_image.isNullOrBlank()) {
                                localAvatarCache[cleanKey] = match.profile_image
                            }
                            if (match.is_creator || match.is_verified) {
                                localVerifiedCache[cleanKey] = true
                            }
                            hasUpdates = true
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            if (hasUpdates) {
                withContext(Dispatchers.Main) {
                    adapter.notifyDataSetChanged()
                }
            }
        }
    }

    var onDismissAction: (() -> Unit)? = null

    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        onDismissAction?.invoke()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
*/
