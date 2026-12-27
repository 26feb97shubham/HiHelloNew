package com.app.hihlo.ui.reels.adapter

import com.app.hihlo.utils.uiDensity
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterCommentsReplyBinding
import com.app.hihlo.model.get_reel_comments.response.Replies
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UserDataManager
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import androidx.core.graphics.toColorInt
import com.app.hihlo.model.home.response.Story

class AdapterCommentsReply(
    var comment_id: String,
    var replies: MutableList<Replies>,
    val stories: ArrayList<Story>?,
    val onReplySelect: (String) -> Unit,               // optional — if you still want inline reply
    val onDeleteClick: (replyId: Int) -> Unit,
    val onReplyProfileSelected: (user_id: Int) -> Unit,// ← new
    val onReplyProfileImageSelected: (user_id: Int, view: View) -> Unit,// ← new
    val onMentionClick: (user_id: String) -> Unit
) : RecyclerView.Adapter<AdapterCommentsReply.ViewHolder>() {

    private var selectedPosition: Int = -1

    inner class ViewHolder(val binding: AdapterCommentsReplyBinding): RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(AdapterCommentsReplyBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int {
        return replies.size
    }

    override fun onBindViewHolder(holder: ViewHolder, @SuppressLint("RecyclerView") position: Int) {
        holder.binding.apply {
            if (position == selectedPosition) {
                holder.binding.parentLayout.setBackgroundColor("#1AFFFFFF".toColorInt()) // light highlight
            } else {
                holder.binding.parentLayout.setBackgroundColor(Color.TRANSPARENT)
            }
            val replyUser = replies.getOrNull(position)?.user
            Glide.with(root.context)
                .load(replyUser?.profile_image)
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder).into(userImage)

            val replyUserId = replyUser?.id
            val story = if (replyUserId != null) stories?.find { story -> story.user_id == replyUserId } else null
            userImageCardView.background =
                if(replyUser?.isStoryUploaded==1){
                    if (com.app.hihlo.utils.StorySeen.isUnseen(story)) {
                        root.context.resources.getDrawable(R.drawable.gredient_circle, null)
                    } else {
                        root.context.resources.getDrawable(R.drawable.gredient_circle_black, null)
                    }
                }else{
                    root.context.resources.getDrawable(R.drawable.gredient_circle_transparent, null)
                }
            name.text = replyUser?.username?.let { if (it.startsWith("@")) it else "@$it" } ?: ""
            commentTime.text = com.app.hihlo.utils.TimeUtils.getRelativeTime(replies.getOrNull(position)?.created_at)
            commentTime.isVisible = commentTime.text.isNotEmpty()
            userId.isVisible=false
            var user_id = replies?.get(position)?.user?.id
            verifiedNameTick.isVisible = replies?.get(position)?.user?.isCreator?.toInt() == 2
//            if(replies?.get(position)?.user?.isCreator?.toInt() == 1){
//                verifiedNameTick.isVisible = true
//            }else{
//                verifiedNameTick.isVisible = false
//            }
//            userLocation.text = replies[position]?.user?.city+", "+replies[position]?.user?.country
            //comment.text = replies[position].reply
            //var data = "https://d38vqutibeq2uv.cloudfront.net/1757159096618####@@@@####@hihlo####@@@@####hloo you"
            setRichComment(root.context, comment, replies[position])
            var user = Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.username
            val commentOwner = replies?.get(position)?.comment_owner
            val commentUser = replies?.get(position)?.user?.username
            val commentOwnerUserName = replies?.get(position)?.post_owner_username
            if (commentOwner == 1 || user == commentUser) {
                if(user == commentOwnerUserName){
                    reply.isVisible = true
                }else{
                    if(user == commentUser){
                        reply.isVisible = false
                    } else {
                        reply.isVisible = true
                    }
                }
            } else {
                reply.isVisible = true
            }
            holder.binding.root.setOnLongClickListener {
                val allowLongClick = (commentOwner == 1 || user == commentUser) || user == commentOwnerUserName
                if (allowLongClick) {
                    selectedPosition = position
                    notifyDataSetChanged()
                    RTVariable.COMMENT_POSITION = position
                    RTVariable.REPLY_POSITION = position
                    replies[position].id?.let { replyId ->
                        onDeleteClick(replyId)
                    }
                    true
                } else {
                    val replyText = replies[position].reply ?: ""
                    val isUserMentioned = replyText.contains(user.toString())
                    if(isUserMentioned){
                        selectedPosition = position
                        notifyDataSetChanged()
                        RTVariable.COMMENT_POSITION = position
                        RTVariable.REPLY_POSITION = position
                        replies[position].id?.let { replyId ->
                            onDeleteClick(replyId)
                        }
                        true
                    }else{
                        false
                    }
                }
            }
            holder.binding.comment.setOnLongClickListener {
                val allowLongClick = (commentOwner == 1 || user == commentUser) || user == commentOwnerUserName
                if (allowLongClick) {
                    selectedPosition = position
                    notifyDataSetChanged()
                    RTVariable.COMMENT_POSITION = position
                    RTVariable.REPLY_POSITION = position
                    replies[position].id?.let { replyId ->
                        onDeleteClick(replyId)
                    }
                    true
                } else {
                    val replyText = replies[position].reply ?: ""
                    val isUserMentioned = replyText.contains(user.toString())
                    if(isUserMentioned){
                        selectedPosition = position
                        notifyDataSetChanged()
                        RTVariable.COMMENT_POSITION = position
                        RTVariable.REPLY_POSITION = position
                        replies[position].id?.let { replyId ->
                            onDeleteClick(replyId)
                        }
                        true
                    }else{
                        false
                    }
                }
            }
            holder.binding.userImage.setOnLongClickListener {
                val allowLongClick = (commentOwner == 1 || user == commentUser) || user == commentOwnerUserName
                if (allowLongClick) {
                    selectedPosition = position
                    notifyDataSetChanged()
                    RTVariable.COMMENT_POSITION = position
                    RTVariable.REPLY_POSITION = position
                    replies[position].id?.let { replyId ->
                        onDeleteClick(replyId)
                    }
                    true
                } else {
                    val replyText = replies[position].reply ?: ""
                    val isUserMentioned = replyText.contains(user.toString())
                    if(isUserMentioned){
                        selectedPosition = position
                        notifyDataSetChanged()
                        RTVariable.COMMENT_POSITION = position
                        RTVariable.REPLY_POSITION = position
                        replies[position].id?.let { replyId ->
                            onDeleteClick(replyId)
                        }
                        true
                    }else{
                        false
                    }
                }
            }
            holder.binding.name.setOnLongClickListener {
                val allowLongClick = (commentOwner == 1 || user == commentUser) || user == commentOwnerUserName
                if (allowLongClick) {
                    selectedPosition = position
                    notifyDataSetChanged()
                    RTVariable.COMMENT_POSITION = position
                    RTVariable.REPLY_POSITION = position
                    replies[position].id?.let { replyId ->
                        onDeleteClick(replyId)
                    }
                    true
                } else {
                    val replyText = replies[position].reply ?: ""
                    val isUserMentioned = replyText.contains(user.toString())
                    if(isUserMentioned){
                        selectedPosition = position
                        notifyDataSetChanged()
                        RTVariable.COMMENT_POSITION = position
                        RTVariable.REPLY_POSITION = position
                        replies[position].id?.let { replyId ->
                            onDeleteClick(replyId)
                        }
                        true
                    }else{
                        false
                    }
                }
            }
            holder.binding.reply.setOnClickListener {
                RTVariable.REPLY_COMBINED_IMAGE_USERNAME = replies?.get(position)?.user?.profile_image + RTVariable.REPLY_COMBINED_IMAGE_DELEMETER + replies?.get(position)?.user?.username + RTVariable.REPLY_COMBINED_IMAGE_DELEMETER
                onReplySelect(comment_id)
            }
            holder.binding.userImage.setOnClickListener {
                var user = Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.username
                if (replies?.get(position)?.user?.username==user){
                    UserDataManager.postCommentPosition(root.context, position)
                    UserDataManager.setCommentToScroll(root.context, true)
                    UserDataManager.postCommentIsShow(root.context, true)
                    onReplyProfileSelected(replies?.get(position)?.user?.id ?: -1)
                }else{
                    if(replies?.get(position)?.user?.isStoryUploaded==1){
                        if (com.app.hihlo.utils.StorySeen.isUnseen(story)) {
                            UserDataManager.postCommentPosition(root.context, position)
                            UserDataManager.setCommentToScroll(root.context, true)
                            UserDataManager.postCommentIsShow(root.context, true)
                            onReplyProfileImageSelected(replies?.get(position)?.user?.id ?: -1, holder.binding.userImage)
                        } else {
                            UserDataManager.postCommentPosition(root.context, position)
                            UserDataManager.setCommentToScroll(root.context, true)
                            UserDataManager.postCommentIsShow(root.context, true)
                            onReplyProfileImageSelected(replies?.get(position)?.user?.id ?: -1, holder.binding.userImage)
                        }
                    }else{
                        UserDataManager.postCommentPosition(root.context, position)
                        UserDataManager.setCommentToScroll(root.context, true)
                        UserDataManager.postCommentIsShow(root.context, true)
                        onReplyProfileSelected(replies?.get(position)?.user?.id ?: -1)
                    }
                }

                //UserDataManager.postCommentIsShow(root.context, true)
                //user_id?.let { p1 -> onReplyProfileSelected(p1) }
            }
            holder.binding.name.setOnClickListener {
                UserDataManager.postCommentIsShow(root.context, true)
                user_id?.let { p1 -> onReplyProfileSelected(p1) }
            }
//            holder.binding.delete.setOnClickListener {
//                RTVariable.COMMENT_POSITION = position
//                RTVariable.REPLY_POSITION = position
//                replies[position].id?.let { replyId ->
//                    onDeleteClick(replyId)
//                }
//            }
            /*sendButton.setOnClickListener {
                getSelectedReply(replyInput.text.toString())
            }*/
        }
    }

    fun removeItems(position: Int){
        Log.e("REPLYLOG", "REPLYLOG>>> REPLY "+position)
        replies.removeAt(position)
        notifyItemRemoved(position)
    }

    fun cancelSection(){
        selectedPosition = -1
        notifyDataSetChanged()
    }

    private fun setRichComment(context: Context, textView: TextView, reply: Replies) {
        val scaledDensity = context.resources.displayMetrics.scaledDensity
        val density = context.resources.displayMetrics.uiDensity
        val dpValue = 13.5f * (scaledDensity / density)
        val context = textView.context
        val mentionTypeface: Typeface? = ResourcesCompat.getFont(context, R.font.app_font_semibold)
        val rawComment = reply.reply
        if (rawComment.isNullOrEmpty()) {
            textView.text = ""
            return
        }
        val openMention: (String) -> Unit = { handle ->
            UserDataManager.postCommentIsShow(context, true)
            onMentionClick(handle)
        }
        if (!rawComment.contains(RTVariable.REPLY_COMBINED_IMAGE_DELEMETER)) {
            setCommentTextWithMentions(textView, rawComment, openMention)
            return
        }
        val parts = rawComment.split(RTVariable.REPLY_COMBINED_IMAGE_DELEMETER)
        if (parts.size < 3) {
            setCommentTextWithMentions(textView, rawComment, openMention)
            return
        }
        Log.e("REPLYLOG", "REPLYLOG>>> REPLY "+parts[1].trim())
        val imageUrl = parts[0].trim()
        val mention = parts[1].trim()
        val restText = parts[2].trim()
        // Ajay reference 2026-12-11: "@handle" in blue (regular weight, no little photo), then the text.
        val shown = if (mention.startsWith("@")) mention else "@$mention"
        val spannable = SpannableStringBuilder()
        spannable.append(shown)
        spannable.append(" ")
        spannable.append(restText)
        val clickableSpan = object : android.text.style.ClickableSpan() {
            override fun onClick(widget: View) {
                UserDataManager.postCommentIsShow(context, true)
                onMentionClick(mention.removePrefix("@"))
            }
            override fun updateDrawState(ds: android.text.TextPaint) {
                super.updateDrawState(ds)
                ds.isUnderlineText = false
                ds.color = Color.parseColor(COMMENT_LINK_BLUE)
            }
        }
        spannable.setSpan(clickableSpan, 0, shown.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        // Any @handle typed inside the reply text opens that profile too.
        addMentionSpans(spannable, shown.length + 1, openMention)
        textView.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        textView.highlightColor = Color.TRANSPARENT
        textView.text = spannable
    }
}

/** Blue used for Reply and @mentions in the comment sheet (Ajay reference 2026-12-11). */
const val COMMENT_LINK_BLUE = "#3B8EF0"

private val COMMENT_MENTION_REGEX = Regex("(?<![A-Za-z0-9._])@([A-Za-z0-9._]+)")

/** Makes every "@handle" from [from] on blue and tappable (opens that user's profile). */
fun addMentionSpans(text: SpannableStringBuilder, from: Int, onMention: (String) -> Unit): Boolean {
    var found = false
    COMMENT_MENTION_REGEX.findAll(text, from.coerceIn(0, text.length)).forEach { m ->
        val handle = m.groupValues[1].trimEnd('.')
        if (handle.isEmpty()) return@forEach
        found = true
        text.setSpan(object : android.text.style.ClickableSpan() {
            override fun onClick(widget: View) = onMention(handle)
            override fun updateDrawState(ds: android.text.TextPaint) {
                super.updateDrawState(ds)
                ds.isUnderlineText = false
                ds.color = Color.parseColor(COMMENT_LINK_BLUE)
            }
        }, m.range.first, m.range.first + 1 + handle.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return found
}

/** Plain comment/reply text, with typed @mentions blue and tappable. */
fun setCommentTextWithMentions(textView: TextView, raw: String, onMention: (String) -> Unit) {
    val sb = SpannableStringBuilder(raw)
    if (addMentionSpans(sb, 0, onMention)) {
        textView.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        textView.highlightColor = Color.TRANSPARENT
        textView.text = sb
    } else {
        textView.movementMethod = null
        textView.text = raw
    }
}
