package com.app.hihlo.ui.search.adapter

import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterFollowersBinding
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.search_user_list.response.SearchUserListResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.utils.atUsername
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.showFollowListPill
import com.app.hihlo.utils.sizeToNameFont
import com.bumptech.glide.Glide

/**
 * Search results. Same row as the Followers / Following page (Ajay 2026-12-26 and 2026-12-27, no
 * city / country): adapter_followers.xml with its Follow / Following pill.
 */
class SearchAdapter(val users: MutableList<SearchUserListResponse.Payload.User>, val getSelectedChat: (Int, Int, View) -> Unit): RecyclerView.Adapter<SearchAdapter.ViewHolder>() {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ViewHolder {
        val binding = AdapterFollowersBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        // Rows a little closer than on the Followers page (Ajay screenshot 2026-12-27).
        binding.userDetailsLayout.layoutParams = binding.userDetailsLayout.layoutParams.apply {
            height = parent.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._55sdp)
        }
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: ViewHolder,
        position: Int
    ) {
        val user = users[position]
        holder.binding.apply {
            val me = Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.username
            val isMe = user.username == me

            when (user.user_live_status) {
                "1" -> onlineStatusImage.setImageResource(R.drawable.online_status_green)
                "2", "3" -> onlineStatusImage.setImageResource(R.drawable.offline_status_red)
            }
            name.text = user.name
            verifiedNameTick.sizeToNameFont(name)
            verifiedNameTick.isVisible = user.is_creator || user.role.equals("Creator", ignoreCase = true)
            userName.text = atUsername(user.username)
            Glide.with(root.context).load(user.profile_image)
                .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(userImage)

            val story = storiesList.find { it.user_id == user.id }
            userImageCardView.setBackgroundResource(
                when {
                    isMe || user.isStoryUploaded != 1 -> R.drawable.gredient_circle_transparent
                    com.app.hihlo.utils.StorySeen.isUnseen(story) -> R.drawable.gredient_circle
                    else -> R.drawable.gredient_circle_black
                }
            )

            val following = user.is_follow == 1
            val requested = !following && PrivateAccount.isRequested(user.follow_status)
            followButtonLayout.isVisible = !isMe
            followButtonImage.showFollowListPill(following, requested)

            userImage.setOnClickListener {
                if (!isMe && user.isStoryUploaded == 1) {
                    RTVariable.USER_ID = user.id.toString()
                    RTVariable.STORY_POSITION = storiesList.indexOfFirst { it.user_id == user.id }
                    getSelectedChat(position, 4, userImage)
                } else {
                    getSelectedChat(position, 1, userImage)
                }
            }
            name.setOnClickListener {
                getSelectedChat(position, 1, name)
            }
            followButtonImage.setOnClickListener {
                // 5 = take back a waiting request, 3 = unfollow (both ask first), 2 = follow.
                getSelectedChat(position, if (following) 3 else if (requested) 5 else 2, followButtonImage)
            }
            root.setOnClickListener {
                getSelectedChat(position, 1, root)
            }
        }

    }

    /** Swap one row's pill without reloading the list. */
    fun setFollowState(userId: Int, following: Boolean, requested: Boolean = false) {
        users.forEachIndexed { i, user ->
            if (user.id == userId) {
                user.is_follow = if (following) 1 else 0
                user.follow_status = if (requested) "REQUESTED" else null
                notifyItemChanged(i)
            }
        }
    }

    override fun getItemCount(): Int {
        return users.size
    }

    inner class ViewHolder(val binding: AdapterFollowersBinding): RecyclerView.ViewHolder(binding.root)

    private val my_storiesList: MutableList<MyStory> = mutableListOf()
    private val storiesList: MutableList<Story> = mutableListOf()

    fun getMyStoriesList(): List<MyStory> = my_storiesList.toList()
    fun getStoriesList(): List<Story> = storiesList.toList()

    fun updateList(users: List<SearchUserListResponse.Payload.User>) {
        Log.i("TAG", "updateList: "+users)
        var start = if (this.users.isNotEmpty())
            this.users.size else 0
        this.users.addAll(users)
        notifyItemRangeInserted(start, this.users.size)
    }

    fun updateStories(stories_List: List<Story>) {
        Log.e("TAG", "updateStories size = ${stories_List.size}")
        storiesList.clear()
        storiesList.addAll(stories_List)
        notifyItemRangeChanged(0, itemCount)
    }
    fun clearList(){
        var size = users.size
        users.clear()
        notifyItemRangeRemoved(0, size)
    }

    fun addStory(my_story: List<MyStory>, stories_List: List<Story>) {
        my_storiesList.addAll(my_story)
        storiesList.addAll(stories_List)
        notifyDataSetChanged()
    }
}