package com.app.hihlo.ui.home.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.RotateAnimation
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemLikedUserBinding
import com.app.hihlo.databinding.ItemLoadingFooterBinding
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Actor
import com.app.hihlo.utils.TimeUtils
import com.bumptech.glide.Glide

/**
 * Pure renderer for a notification's `actors[]`. Order = server order (newest first).
 * No resolvers, no username normalising, no message/title heuristics.
 * Fields the JSON doesn't carry (location, verified, online, follow state) are simply hidden.
 */
class AdapterLikedUsers(
    initial: List<Actor>,
    private val myUserId: String?,
    private val onUserClick: (Actor) -> Unit,
    private val onFollowClick: (Actor, Int) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val users = initial.toMutableList()
    private var isLoadingMore = false

    fun setData(newList: List<Actor>) {
        isLoadingMore = false
        users.clear(); users.addAll(newList)
        notifyDataSetChanged()
    }

    fun setLoadingMore(loading: Boolean) {
        if (isLoadingMore == loading) return
        isLoadingMore = loading
        if (loading) notifyItemInserted(users.size) else notifyItemRemoved(users.size)
    }

    fun isCurrentlyLoadingMore() = isLoadingMore

    inner class ViewHolder(val binding: ItemLikedUserBinding) : RecyclerView.ViewHolder(binding.root)

    inner class LoadingViewHolder(val binding: ItemLoadingFooterBinding) : RecyclerView.ViewHolder(binding.root) {
        fun startSpin() {
            binding.ivLoadingSpinner.clearAnimation()
            binding.ivLoadingSpinner.startAnimation(
                RotateAnimation(0f, 360f, RotateAnimation.RELATIVE_TO_SELF, 0.5f, RotateAnimation.RELATIVE_TO_SELF, 0.5f).apply {
                    duration = 800
                    repeatCount = RotateAnimation.INFINITE
                    interpolator = LinearInterpolator()
                }
            )
        }
    }

    override fun getItemViewType(position: Int) =
        if (isLoadingMore && position == users.size) VIEW_TYPE_LOADING else VIEW_TYPE_ITEM

    override fun getItemCount() = users.size + if (isLoadingMore) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_LOADING)
            LoadingViewHolder(ItemLoadingFooterBinding.inflate(inflater, parent, false))
        else
            ViewHolder(ItemLikedUserBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is LoadingViewHolder) { holder.startSpin(); return }
        if (holder !is ViewHolder || position >= users.size) return

        val actor = users[position]
        holder.binding.apply {
            tvUserName.text = actor.name ?: actor.username.orEmpty()
            tvUserHandle.text = actor.username?.let { "@" + it.trimStart('@') }.orEmpty()
            tvUserHandle.isVisible = !actor.username.isNullOrBlank()

            Glide.with(holder.itemView.context).load(actor.profile_image).circleCrop()
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder).into(userImage)

            verifiedTick.isVisible = actor.is_creator == 1
            onlineStatusImage.isVisible = actor.user_live_status == "1"

            val location = actor.location?.takeIf { it.isNotBlank() }
            val timeText = TimeUtils.getCompactRelativeTime(actor.last_activity_at ?: "")
            val hasLocation = location != null
            val hasTime = timeText.isNotBlank()
            metaLayout.isVisible = hasLocation || hasTime
            tvUserLocation.isVisible = hasLocation
            tvUserLocation.text = location
            tvDotSeparator.isVisible = hasLocation && hasTime
            tvTime.isVisible = hasTime
            tvTime.text = timeText

            val isMe = actor.id != null && actor.id.toString() == myUserId
            followButtonContainer.isVisible = !isMe && actor.id != null
            btnFollowUser.setImageResource(
                if (actor.is_follow == 1) R.drawable.ic_following_user else R.drawable.ic_follow_user
            )
            btnFollowUser.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val action = if (users[pos].is_follow == 1) 0 else 1
                users[pos] = users[pos].copy(is_follow = action)   // new object, no in-place mutation
                notifyItemChanged(pos)
                onFollowClick(users[pos], action)
            }

            root.setOnClickListener { onUserClick(actor) }
        }
    }

    companion object {
        private const val VIEW_TYPE_ITEM = 0
        private const val VIEW_TYPE_LOADING = 1
    }
}
/*
package com.app.hihlo.ui.home.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemLikedUserBinding
import com.app.hihlo.databinding.ItemLoadingFooterBinding
import com.app.hihlo.model.notification.response.GetNotificationListResponse
import com.app.hihlo.utils.TimeUtils
import com.bumptech.glide.Glide

class AdapterLikedUsers(
    private var usersList: List<GetNotificationListResponse.Payload>,
    private val myUserId: String?,
    private val avatarResolver: ((GetNotificationListResponse.Payload) -> String?)? = null,
    private val locationResolver: ((GetNotificationListResponse.Payload) -> String?)? = null,
    private val isVerifiedResolver: ((GetNotificationListResponse.Payload) -> Boolean)? = null,
    private val onUserClick: (GetNotificationListResponse.Payload) -> Unit,
    private val onFollowClick: (GetNotificationListResponse.Payload, Int) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_ITEM = 0
        private const val VIEW_TYPE_LOADING = 1

        fun normalizeUserKey(name: String?): String? {
            if (name.isNullOrBlank()) return null
            return name.lowercase().trim().trimStart('@').replace(Regex("[^a-z0-9]"), "")
        }
    }

    private var isLoadingMore: Boolean = false

    fun setLoadingMore(loading: Boolean) {
        if (this.isLoadingMore != loading) {
            this.isLoadingMore = loading
            if (loading) {
                notifyItemInserted(usersList.size)
            } else {
                notifyItemRemoved(usersList.size)
            }
        }
    }

    fun isCurrentlyLoadingMore(): Boolean = isLoadingMore

    inner class ViewHolder(val binding: ItemLikedUserBinding) : RecyclerView.ViewHolder(binding.root)
    inner class LoadingViewHolder(val binding: ItemLoadingFooterBinding) : RecyclerView.ViewHolder(binding.root) {
        fun startSpin() {
            binding.ivLoadingSpinner.clearAnimation()
            val rotateAnimation = android.view.animation.RotateAnimation(
                0f, 360f,
                android.view.animation.RotateAnimation.RELATIVE_TO_SELF, 0.5f,
                android.view.animation.RotateAnimation.RELATIVE_TO_SELF, 0.5f
            ).apply {
                duration = 800
                repeatCount = android.view.animation.RotateAnimation.INFINITE
                interpolator = android.view.animation.LinearInterpolator()
            }
            binding.ivLoadingSpinner.startAnimation(rotateAnimation)
        }
    }

    override fun getItemViewType(position: Int): Int {
        return if (isLoadingMore && position == usersList.size) {
            VIEW_TYPE_LOADING
        } else {
            VIEW_TYPE_ITEM
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == VIEW_TYPE_LOADING) {
            LoadingViewHolder(
                ItemLoadingFooterBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )
        } else {
            ViewHolder(
                ItemLikedUserBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is LoadingViewHolder) {
            holder.startSpin()
            return
        }

        if (holder is ViewHolder && position < usersList.size) {
            val user = usersList[position]
            holder.binding.apply {
                val username = user.getEffectiveUsername() ?: "User"
                val cleanHandle = username.trim().trimStart('@')

                val rawName = user.name?.takeIf { it.isNotBlank() }
                    ?: user.user?.name?.takeIf { it.isNotBlank() }
                    ?: user.sender?.name?.takeIf { it.isNotBlank() }
                    ?: user.user_details?.name?.takeIf { it.isNotBlank() }
                    ?: user.follower?.name?.takeIf { it.isNotBlank() }
                    ?: username

                val genericTitles = listOf("new follower", "post liked", "reel liked", "new comment", "comment", "gift received", "notification", "new post", "new reel", "reel like", "post like")
                val displayName = if (genericTitles.any { rawName.equals(it, ignoreCase = true) }) {
                    username
                } else {
                    rawName
                }

                tvUserName.text = displayName
                tvUserHandle.text = "@$cleanHandle"

                // Verified Badge
                val isVerified = isVerifiedResolver?.invoke(user) ?: user.getEffectiveIsCreator()
                verifiedTick.isVisible = isVerified

                // Resolve avatar URL
                val resolvedAvatar = avatarResolver?.invoke(user)
                    ?: user.getEffectiveProfileImage()

                Glide.with(holder.itemView.context)
                    .load(resolvedAvatar)
                    .circleCrop()
                    .placeholder(R.drawable.profile_placeholder)
                    .error(R.drawable.profile_placeholder)
                    .into(userImage)

                // Online status indicator
                val liveStatus = user.user_live_status ?: user.user?.user_live_status ?: user.user_details?.user_live_status
                onlineStatusImage.isVisible = liveStatus == "1"

                // Resolve location and relative time
                val location = locationResolver?.invoke(user) ?: user.getEffectiveLocation()
                val timeText = TimeUtils.getCompactRelativeTime(user.created_at)

                val hasLocation = !location.isNullOrBlank()
                val hasTime = timeText.isNotBlank()

                if (hasLocation && hasTime) {
                    metaLayout.isVisible = true
                    tvUserLocation.isVisible = true
                    tvUserLocation.text = location
                    tvDotSeparator.isVisible = true
                    tvTime.isVisible = true
                    tvTime.text = timeText
                } else if (hasLocation) {
                    metaLayout.isVisible = true
                    tvUserLocation.isVisible = true
                    tvUserLocation.text = location
                    tvDotSeparator.isVisible = false
                    tvTime.isVisible = false
                } else if (hasTime) {
                    metaLayout.isVisible = true
                    tvUserLocation.isVisible = false
                    tvDotSeparator.isVisible = false
                    tvTime.isVisible = true
                    tvTime.text = timeText
                } else {
                    metaLayout.isVisible = false
                }

                val senderId = user.getEffectiveSenderId()?.toString()
                val isCurrentUser = !senderId.isNullOrBlank() && senderId == myUserId

                if (isCurrentUser) {
                    followButtonContainer.isVisible = false
                } else {
                    followButtonContainer.isVisible = true
                    val isFollowed = user.is_follow == 1 || user.is_following == 1
                    btnFollowUser.setImageResource(
                        if (isFollowed) R.drawable.ic_following_user else R.drawable.ic_follow_user
                    )

                    btnFollowUser.setOnClickListener {
                        val currentStatus = user.is_follow == 1 || user.is_following == 1
                        val newAction = if (currentStatus) 0 else 1
                        user.is_follow = newAction
                        user.is_following = newAction
                        btnFollowUser.setImageResource(
                            if (newAction == 1) R.drawable.ic_following_user else R.drawable.ic_follow_user
                        )
                        onFollowClick(user, newAction)
                    }
                }

                root.setOnClickListener {
                    onUserClick(user)
                }
            }
        }
    }

    override fun getItemCount(): Int = usersList.size + if (isLoadingMore) 1 else 0

    fun setData(newList: List<GetNotificationListResponse.Payload>) {
        this.isLoadingMore = false
        this.usersList = newList
        notifyDataSetChanged()
    }
}
*/
