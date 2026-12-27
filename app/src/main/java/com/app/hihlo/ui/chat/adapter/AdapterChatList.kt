package com.app.hihlo.ui.chat.adapter

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterChatListBinding
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.model.chat.MessageStatus
import com.app.hihlo.ui.chat.ChatListRules
import com.app.hihlo.ui.chat.ChatReceipts
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.RTVariable
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.load.engine.DiskCacheStrategy

/**
 * One Chats row (Ajay screenshots 2026-12-24). Click codes sent to [getSelectedChat]:
 * 1 = open chat, 2 = open story (DP tap when the person has a story),
 * [CLICK_DELETE] = Delete on a Requests row. Long press -> [onLongTap].
 */
class AdapterChatList(
    var chats: List<RecentChat>,
    val getSelectedChat: (position: Int, click: Int, view: View) -> Unit,
    val onLongTap: (position: Int, click: Int, view: View) -> Unit,
    val view: View,
    /** True on the Requests tab: Delete instead of the unread count. */
    val isRequests: Boolean
) : RecyclerView.Adapter<AdapterChatList.ViewHolder>() {

    companion object {
        const val CLICK_DELETE = 3
        private val GREY = Color.parseColor("#98979C")
        private val TIME = Color.parseColor("#9C9BA0")
        private val REQUEST_TIME = Color.parseColor("#F77B80")
        private val RED = Color.parseColor("#EA7273")
    }

    private val storiesList: MutableList<Story> = mutableListOf()

    inner class ViewHolder(val binding: AdapterChatListBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private var longPressTriggered = false

        private val gestureDetector = GestureDetector(binding.root.context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean {
                    longPressTriggered = false
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    longPressTriggered = true
                    onLongTap(bindingAdapterPosition, 0, binding.root)
                }

                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    if (!longPressTriggered) getSelectedChat(bindingAdapterPosition, 1, binding.root)
                    return true
                }
            }
        )

        init {
            binding.root.setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                true
            }
            binding.btnDelete.setOnClickListener {
                if (bindingAdapterPosition != RecyclerView.NO_POSITION) getSelectedChat(bindingAdapterPosition, CLICK_DELETE, it)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(AdapterChatListBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = chats.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val chat = chats[position]
        val user = chat.userDetails
        val ctx = holder.binding.root.context
        val myId = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.userId
        holder.binding.apply {
            name.text = user?.name?.takeIf { it.isNotBlank() } ?: user?.username.orEmpty()
            verifiedNameTick.isVisible = user?.isCreator == 1

            Glide.with(root.context)
                .load(user?.profileImage ?: user?.profile_image)
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .priority(Priority.HIGH)
                .thumbnail(0.1f)
                .override(200, 200)
                .centerCrop()
                .dontAnimate()
                .into(userImage)

            onlineStatusImage.setImageResource(
                if (user?.user_live_status == "1") R.drawable.ic_chat_dot_online else R.drawable.ic_chat_dot_offline
            )

            // Story ring (unchanged rule): coloured when the story is not seen, grey when seen.
            if (user?.isStoryUploaded == 1) {
                val story = storiesList.find { it.user_id == user?.id }
                myStoryGradient.setBackgroundResource(
                    if (com.app.hihlo.utils.StorySeen.isUnseen(story)) R.drawable.gredient_circle else R.drawable.gredient_circle_black
                )
            } else {
                myStoryGradient.setBackgroundResource(R.drawable.gredient_circle_transparent)
            }
            val dpSize = root.resources.getDimensionPixelSize(
                if (user?.isStoryUploaded == 1) com.intuit.sdp.R.dimen._36sdp else com.intuit.sdp.R.dimen._40sdp
            )
            if (userImageCardView.layoutParams.width != dpSize) {
                userImageCardView.layoutParams = userImageCardView.layoutParams.apply { width = dpSize; height = dpSize }
            }
            userImageCardView.radius = dpSize / 2f
            userImage.setOnClickListener {
                if (user?.isStoryUploaded == 1) {
                    RTVariable.USER_ID = user?.id.toString()
                    getSelectedChat(holder.bindingAdapterPosition, 2, userImage)
                } else {
                    getSelectedChat(holder.bindingAdapterPosition, 1, root)
                }
            }

            // Last message line
            val mine = ChatListRules.isMine(chat, myId)
            val preview = ChatListRules.preview(chat.message, mine)
            val unread = ChatListRules.isUnread(chat, myId)
            val isCall = ChatListRules.isCall(preview.kind)

            outgoingMessageStatus.isVisible = mine && !isCall && preview.kind != ChatListRules.Kind.COINS
            if (outgoingMessageStatus.isVisible) {
                val status = ChatReceipts.lastStatus.value[user?.id?.toString()]
                val read = chat.readStatus.equals("read", true) || status == MessageStatus.SEEN.name
                val reached = read || status == MessageStatus.DELIVERED.name
                outgoingMessageStatus.setImageResource(
                    when {
                        read -> R.drawable.ic_chat_list_tick_seen
                        reached -> R.drawable.ic_chat_list_tick_delivered
                        else -> R.drawable.ic_chat_list_tick_sent
                    }
                )
            }

            val textColor = if (preview.red) RED else GREY
            previewIcon.isVisible = preview.icon != null
            preview.icon?.let {
                previewIcon.setImageResource(it)
                // The coin picture has empty space around it: bigger box, same visible size.
                val coin = preview.kind == ChatListRules.Kind.COINS
                previewIcon.layoutParams = (previewIcon.layoutParams as ViewGroup.MarginLayoutParams).apply {
                    width = root.resources.getDimensionPixelSize(if (coin) com.intuit.sdp.R.dimen._14sdp else if (isCall) com.intuit.sdp.R.dimen._13sdp else com.intuit.sdp.R.dimen._11sdp)
                    height = width
                    marginStart = if (coin) -root.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._1sdp) else 0
                    marginEnd = root.resources.getDimensionPixelSize(if (coin) com.intuit.sdp.R.dimen._1sdp else com.intuit.sdp.R.dimen._4sdp)
                }
                // The coin keeps its own colours.
                ImageViewCompat.setImageTintList(
                    previewIcon,
                    if (coin) null else ColorStateList.valueOf(textColor)
                )
            }
            userId.text = preview.text
            userId.setTextColor(textColor)

            // Right side
            btnDelete.isVisible = isRequests
            lastMessageTime.text = ChatListRules.time(chat.chatUpdatedAt)
            lastMessageTime.setTextColor(
                when {
                    isRequests -> REQUEST_TIME
                    unread -> ContextCompat.getColor(ctx, R.color.chats_green)
                    else -> TIME
                }
            )
            // Coloured times are a little bolder than the grey ones.
            lastMessageTime.typeface = ResourcesCompat.getFont(
                ctx, if (unread || isRequests) R.font.app_font_medium else R.font.app_font_regular
            )
            val count = ChatListRules.unreadCount(chat, myId)
            unreadBadge.isVisible = unread && !isRequests
            // Count unknown (server sends no count yet): plain green dot, never a made-up number.
            unreadBadge.text = if (count != null && count > 0) (if (count > 99) "99+" else count.toString()) else ""
            val dot = count == null || count <= 0
            unreadBadge.layoutParams = unreadBadge.layoutParams.apply {
                height = root.resources.getDimensionPixelSize(if (dot) com.intuit.sdp.R.dimen._7sdp else com.intuit.sdp.R.dimen._15sdp)
            }
            val side = if (dot) 0 else root.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._3sdp)
            unreadBadge.setPadding(side, 0, side, 0)
            unreadBadge.minWidth = root.resources.getDimensionPixelSize(if (dot) com.intuit.sdp.R.dimen._7sdp else com.intuit.sdp.R.dimen._15sdp)
        }
    }

    fun updateList(list: List<RecentChat>) {
        val old = chats
        chats = list
        // One chat gone (archived / unarchived by swipe or menu): animate just that row out.
        if (old.size == list.size + 1) {
            val gone = old.indexOfFirst { o -> list.none { it.chatId == o.chatId } }
            if (gone >= 0 && old.filterIndexed { i, _ -> i != gone }.map { it.chatId } == list.map { it.chatId }) {
                notifyItemRemoved(gone)
                return
            }
        }
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    fun updateStories(stories_List: List<Story>) {
        storiesList.clear()
        storiesList.addAll(stories_List)
        notifyItemRangeChanged(0, itemCount)
    }
}
