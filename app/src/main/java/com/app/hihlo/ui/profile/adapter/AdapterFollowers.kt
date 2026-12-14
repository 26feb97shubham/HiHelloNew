package com.app.hihlo.ui.profile.adapter

import com.app.hihlo.utils.uiDensity
import android.content.Context
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterFollowersBinding
import com.app.hihlo.model.following_list.response.Following
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.HomeNew.adapter.PostsAdapter.PostClickAction
import com.app.hihlo.utils.RTVariable
import com.bumptech.glide.Glide

class AdapterFollowers(
    val isMyProfile: String,
    val getSelectedUser: (userId: Int, isFollowing: Int, click: Int, view: View, followingUser: Following?) -> Unit,
) :
    RecyclerView.Adapter<AdapterFollowers.ViewHolder>() {
    private val my_storiesList: MutableList<MyStory> = mutableListOf()
    private val storiesList: MutableList<Story> = mutableListOf()

    fun getMyStoriesList(): List<MyStory> = my_storiesList.toList()
    fun getStoriesList(): List<Story> = storiesList.toList()
    var resultList: List<Following>? = null
    var from = ""

    fun Int.toPx(context: Context): Int {
        return (this * context.resources.displayMetrics.uiDensity).toInt()
    }

    inner class ViewHolder(var binding: AdapterFollowersBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(data: Following, position: Int) {
            binding.apply {
                name.text = data.userDetails.name
                userName.text = data.userDetails.username
                // "City, India"; just "India" when the city is empty (Ajay screenshot 2026-12-14).
                val place = listOf(data.userDetails.city, data.userDetails.country)
                    .filter { !it.isNullOrBlank() && it != "null" }
                    .joinToString(", ")
                userLocation.text = com.app.hihlo.utils.PlaceName.pretty(place)
                locationRow.isVisible = place.isNotEmpty()
                Glide.with(itemView.context).load(data.userDetails.profile_image).placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(userImage)
                when(data.userDetails.user_live_status){
                    "1"->{
                        onlineStatusImage.setImageResource(R.drawable.online_status_green)
                    }
                    "2", "3"->{
                        onlineStatusImage.setImageResource(R.drawable.offline_status_red)
                    }
                    /*"3"->{
                        onlineStatusImage.setImageResource(R.drawable.busy_status)
                    }*/
                }
                if (data.userDetails.isCreator==1){
                    verifiedNameTick.isVisible=true
                }else{
                    verifiedNameTick.isVisible=false
                }
                if (isMyProfile=="0"){
                    followButton.isVisible=false
                    followButtonLayout.isVisible=true
                    followButtonLayout2.isVisible=false
                }else{
                    followButton.isVisible=false
                    followButtonLayout.isVisible=false
                    followButtonLayout2.isVisible=true
                }
                if (isMyProfile=="0"){
                    Log.e("FOLLOW", "FOLLOW>>> "+data.isFollowing)
                    var user = Preferences.getCustomModelPreference<LoginResponse>(binding.root.context, LOGIN_DATA)?.payload?.username
                    if (data.userDetails.username==user){
                        followButtonLayout.isVisible = false
                    }else{
                        if (data.isFollowedByMe!=1){
                            followButtonLayout.isVisible = true
                            setFollowPill(followButtonImage, following = false)
                        }else{
                            setFollowPill(followButtonImage, following = true)
                            followButtonLayout.isVisible = true
                        }
                    }
                }else{
                    if(from=="followers"){
                        if (data.isFollowing==1){
                            //followButton.text = "Unfollow"
                            setFollowPill(followButtonImage2, following = true)
                            followButtonLayout2.isVisible = true
                        }else{
                            //followButton.text = "Follow Back"
                            followButtonLayout2.isVisible = true
                            setFollowPill(followButtonImage2, following = false)
                        }
                    }else{
                        //followButton.text = "Unfollow"
                        setFollowPill(followButtonImage2, following = true)
                        followButtonLayout2.isVisible = true
                    }
                }
                if(from=="followers"){
                    val story = storiesList?.find { story -> story.user_id == data.follower_id }
                    Log.e("TTTTT", "SSSSS>>> 1 "+story)
                    userImageCardView.background =
                        if(data.isStoryUploaded==1){
                            /*val padding = 6.toPx(root.context)
                            userImageCardView.setPadding(
                                padding,
                                padding,
                                padding,
                                padding
                            )
                            val sizeInDp = 42
                            val scale = root.context.resources.displayMetrics.uiDensity
                            val sizeInPx = (sizeInDp * scale).toInt()
                            val params = innerCard.layoutParams
                            params.width = sizeInPx
                            params.height = sizeInPx
                            innerCard.layoutParams = params */
                            if (story != null && story.is_seen == 0) {
                                root.context.resources.getDrawable(R.drawable.gredient_circle, null)
                            } else {
                                root.context.resources.getDrawable(R.drawable.gredient_circle_black, null)
                            }
                        }else{
                            /*userImageCardView.setPadding(0, 0, 0, 0)
                            val sizeInDp = 55
                            val scale = root.context.resources.displayMetrics.uiDensity
                            val sizeInPx = (sizeInDp * scale).toInt()
                            val params = innerCard.layoutParams
                            params.width = sizeInPx
                            params.height = sizeInPx
                            innerCard.layoutParams = params */
                            root.context.resources.getDrawable(R.drawable.gredient_circle_transparent, null)
                        }
                }else{
                    val story = storiesList?.find { story -> story.user_id == data.following_id }
                    Log.e("TTTTT", "SSSSS>>> 2 "+story)
                    userImageCardView.background =
                        if(data.isStoryUploaded==1){
                            /*val padding = 6.toPx(root.context)
                            userImageCardView.setPadding(
                                padding,
                                padding,
                                padding,
                                padding
                            )
                            val sizeInDp = 42
                            val scale = root.context.resources.displayMetrics.uiDensity
                            val sizeInPx = (sizeInDp * scale).toInt()
                            val params = innerCard.layoutParams
                            params.width = sizeInPx
                            params.height = sizeInPx
                            innerCard.layoutParams = params */
                            if (story != null && story.is_seen == 0) {
                                root.context.resources.getDrawable(R.drawable.gredient_circle, null)
                            } else {
                                root.context.resources.getDrawable(R.drawable.gredient_circle_black, null)
                            }
                        }else{
                            /*userImageCardView.setPadding(0, 0, 0, 0)
                            val sizeInDp = 55
                            val scale = root.context.resources.displayMetrics.uiDensity
                            val sizeInPx = (sizeInDp * scale).toInt()
                            val params = innerCard.layoutParams
                            params.width = sizeInPx
                            params.height = sizeInPx
                            innerCard.layoutParams = params */
                            root.context.resources.getDrawable(R.drawable.gredient_circle_transparent, null)
                        }
                }
                if (isMyProfile=="0"){
                    userImageCardView.setOnClickListener {
                        var user = Preferences.getCustomModelPreference<LoginResponse>(binding.root.context, LOGIN_DATA)?.payload?.username
                        if (data.userDetails.username==user){
                            if(from=="followers"){
                                getSelectedUser(data.follower_id, data.follower_id, 1, userImageCardView, data)
                            }else{
                                getSelectedUser(data.following_id, data.following_id, 1, userImageCardView, data)
                            }
                        }else{
                            if(data?.isStoryUploaded==1){
                                if(from=="followers"){
                                    RTVariable.USER_ID = data.follower_id.toString()
                                    getSelectedUser(data.follower_id, data.follower_id, 4, userImageCardView, data)
                                }else{
                                    RTVariable.USER_ID = data.following_id.toString()
                                    getSelectedUser(data.following_id, data.following_id, 4, userImageCardView, data)
                                }
                            }else{
                                if(from=="followers"){
                                    getSelectedUser(data.follower_id, data.follower_id, 1, userImageCardView, data)
                                }else{
                                    getSelectedUser(data.following_id, data.following_id, 1, userImageCardView, data)
                                }
                            }
                        }
                    }
                    userName.setOnClickListener {
                        if(from=="followers"){
                            getSelectedUser(data.follower_id, data.follower_id, 1, userName, data)
                        }else{
                            getSelectedUser(data.following_id, data.following_id, 1, userName, data)
                        }
                    }
                }else{
                    userImageCardView.setOnClickListener {
                        if(data?.isStoryUploaded==1){
                            if(from=="followers"){
                                RTVariable.USER_ID = data.follower_id.toString()
                                getSelectedUser(data.follower_id, data.follower_id, 4, userImageCardView, data)
                            }else{
                                RTVariable.USER_ID = data.following_id.toString()
                                getSelectedUser(data.following_id, data.following_id, 4, userImageCardView, data)
                            }
                        }else{
                            if(from=="followers"){
                                getSelectedUser(data.follower_id, data.follower_id, 1, userImageCardView, data)
                            }else{
                                getSelectedUser(data.following_id, data.following_id, 1, userImageCardView, data)
                            }
                        }
                    }
                    userName.setOnClickListener {
                        if(from=="followers"){
                            getSelectedUser(data.follower_id, data.follower_id, 1, userName, data)
                        }else{
                            getSelectedUser(data.following_id, data.following_id, 1, userName, data)
                        }
                    }
                }
                followButton.setOnClickListener {
                    if(from=="followers"){
                        if (data.isFollowing==1){
                            getSelectedUser(data.follower_id, data.isFollowing, 0, followButton, data)
                        }else{
                            getSelectedUser(data.follower_id, data.isFollowing, 0, followButton, data)
                        }
                    }else{
                        getSelectedUser(data.following_id, -1, 0, followButton, data)
                    }
                }
                followButtonImage.setOnClickListener {
                    Log.e("FOLLOW", "FOLLOW>>> "+data.isFollowing)
                    //getSelectedUser(data.follower_id, data.isFollowing, 3)
                    if(from=="followers"){
                        if (data.isFollowedByMe!=1){
                            getSelectedUser(data.follower_id, data.isFollowing, 2, followButtonImage, data)
                        }else{
                            getSelectedUser(data.follower_id, data.isFollowing, 3, followButtonImage, data)
                        }
                    }else{
                        if (data.isFollowedByMe!=1){
                            getSelectedUser(data.following_id, data.isFollowing, 2, followButtonImage, data)
                        }else{
                            getSelectedUser(data.following_id, data.isFollowing, 3, followButtonImage, data)
                        }
                    }
                }
                followButtonImage2.setOnClickListener {
                    Log.e("FOLLOW", "FOLLOW>>> "+data.isFollowing)
                    //getSelectedUser(data.follower_id, data.isFollowing, 3)
                    if(from=="followers"){
                        if (data.isFollowing==1){
                            getSelectedUser(data.follower_id, data.isFollowing, 0, followButtonImage2, data)
                        }else{
                            getSelectedUser(data.follower_id, data.isFollowing, 0, followButtonImage2, data)
                        }
                    }else{
                        getSelectedUser(data.following_id, -1, 0, followButtonImage2, data)
                    }
                }
            }
        }
    }

    /** Outlined white "Follow" pill, or dark grey filled "Following" pill (Ajay screenshot 2026-12-14). */
    private fun setFollowPill(pill: TextView, following: Boolean) {
        val res = pill.resources
        pill.text = if (following) "Following" else "Follow"
        pill.setBackgroundResource(
            if (following) R.drawable.bg_follow_list_following else R.drawable.bg_follow_list_follow
        )
        pill.textSize = if (following) 10f else 13f
        pill.typeface = ResourcesCompat.getFont(
            pill.context,
            if (following) R.font.app_font_semibold else R.font.app_font_bold
        )
        pill.layoutParams = pill.layoutParams.apply {
            width = res.getDimensionPixelSize(
                if (following) com.intuit.sdp.R.dimen._55sdp else com.intuit.sdp.R.dimen._54sdp
            )
            height = res.getDimensionPixelSize(
                if (following) com.intuit.sdp.R.dimen._21sdp else com.intuit.sdp.R.dimen._19sdp
            )
        }
    }

    override fun getItemCount(): Int {
        if (resultList == null) {
            return 0
        } else {
            return resultList?.size!!
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = AdapterFollowersBinding.inflate(inflater, parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(resultList!![position], position)
    }

    fun setData(it: List<Following>) {
        resultList = it
        notifyDataSetChanged()
    }

    fun addStory(my_story: List<MyStory>, stories_List: List<Story>) {
        my_storiesList.addAll(my_story)
        storiesList.addAll(stories_List)
        notifyDataSetChanged()
    }

    fun updateStories(stories_List: List<Story>) {
        Log.e("TAG", "updateStories size = ${stories_List.size}")
        storiesList.clear()
        storiesList.addAll(stories_List)
        notifyItemRangeChanged(0, itemCount)
    }

}