package com.app.hihlo.ui.chat.adapter


import com.app.hihlo.utils.uiDensity
import android.annotation.SuppressLint
import android.graphics.Color
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.databinding.DataBindingUtil
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ChatCallingBinding
import com.app.hihlo.databinding.ChatCoinBinding
import com.app.hihlo.databinding.ChatMediaLeftBinding
import com.app.hihlo.databinding.ChatMediaRightBinding
import com.app.hihlo.databinding.ChatitemleftBinding
import com.app.hihlo.databinding.ChatitemrightBinding
import com.app.hihlo.databinding.ChatVoiceBinding
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.model.chat.isEdited
import com.app.hihlo.model.chat.isForwarded
import com.app.hihlo.model.chat.isTyping
import com.app.hihlo.ui.chat.ChatCall
import com.app.hihlo.ui.chat.ReplyTo
import com.app.hihlo.ui.chat.voice.Voice
import com.app.hihlo.ui.chat.voice.VoicePlayer
import com.app.hihlo.utils.ChatUtils
import com.app.hihlo.utils.ChatUtils.checkMessageStatus
import com.app.hihlo.enum.MediaType
import com.app.hihlo.utils.CommonUtils
import com.bumptech.glide.Glide
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.IOException

class
MessageAdapter(
    private val getSelectedItem: (String, String, Messages, Int) -> Unit,
    private val listType: String,
    private val onLongTap: (Messages, View, Boolean) -> Unit,
    val currentUserId: Int?,
    val closeKeyboard:()->Unit,
    private val voicePlayer: VoicePlayer,
    private val swipeListener: OnMessageSwipeListener,
    private val onGiftDetails: (Messages) -> Unit,
    /** A tap on a missed call: true for a video call. */
    private val onCallBack: (Boolean) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var listOfMessage = mutableListOf<Messages>()
    /** First name of the other person, for "... replied to you". */
    var friendName = ""
    /** The pictures on voice messages. */
    var myImage: String? = null
    var friendImage: String? = null

    private val LEFT_TEXT = 0
    private val RIGHT_TEXT = 1
    private val LEFT_MEDIA = 2
    private val RIGHT_MEDIA = 3
    private val VIEW_TYPE_VOICE = 4
    private val VIEW_TYPE_COIN = 7
    private val VIEW_TYPE_CALLING = 8
    private val VIEW_TYPE_STORY = 9
    private val VIEW_TYPE_TYPING = 10


    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when(viewType) {
            LEFT_TEXT -> LeftTextViewHolder(
                DataBindingUtil.inflate(
                    LayoutInflater.from(parent.context),
                    R.layout.chatitemleft, parent, false
                )
            )

            RIGHT_TEXT -> RightTextViewHolder(
                DataBindingUtil.inflate(
                    LayoutInflater.from(parent.context),
                    R.layout.chatitemright, parent, false
                )
            )
            LEFT_MEDIA -> LeftMediaViewHolder(
                DataBindingUtil.inflate(
                    LayoutInflater.from(parent.context),
                    R.layout.chat_media_left, parent, false
                )
            )
            RIGHT_MEDIA -> RightMediaViewHolder(
                DataBindingUtil.inflate(
                    LayoutInflater.from(parent.context),
                    R.layout.chat_media_right, parent, false
                )
            )
            VIEW_TYPE_VOICE -> VoiceViewHolder(
                DataBindingUtil.inflate(
                    LayoutInflater.from(parent.context),
                    R.layout.chat_voice, parent, false
                )
            )
            VIEW_TYPE_COIN -> {
                CoinViewHolder(
                    DataBindingUtil.inflate(
                        LayoutInflater.from(parent.context),
                        R.layout.chat_coin, parent, false
                    )
                )
            }
            VIEW_TYPE_STORY -> StoryReplyViewHolder(buildStoryReplyView(parent))
            VIEW_TYPE_TYPING -> BaseViewHolder(
                LayoutInflater.from(parent.context).inflate(R.layout.chat_typing, parent, false)
            )
            VIEW_TYPE_CALLING -> {
                CallingViewHolder(
                    DataBindingUtil.inflate(
                        LayoutInflater.from(parent.context),
                        R.layout.chat_calling, parent, false
                    )
                )
            }
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun getItemCount() = listOfMessage.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when(holder){
            is RightTextViewHolder ->{
                holder.bind(listOfMessage[position], position)
                setDay(holder, position)
            }
            is LeftTextViewHolder ->{
                holder.bind(listOfMessage[position], position)
                setDay(holder, position)
            }
            is RightMediaViewHolder ->{
                holder.bind(listOfMessage[position])
                setDay(holder, position)
            }
            is LeftMediaViewHolder ->{
                holder.bind(listOfMessage[position])
                setDay(holder, position)
            }
            is VoiceViewHolder -> {
                holder.bind(listOfMessage[position])
                setDay(holder, position)
            }
            is CoinViewHolder -> {
                holder.bind(listOfMessage[position])
                setDay(holder, position)
            }
            is CallingViewHolder -> {
                holder.bind(listOfMessage[position])
                setDay(holder, position)
            }
            is StoryReplyViewHolder -> {
                holder.bind(listOfMessage[position])
                setDay(holder, position)
            }
        }
    }

    // ───────────── Story reply / reaction / coins (Instagram style) ─────────────
    // "You reacted to their story" + rounded story thumbnail, the emoji over its corner,
    // then the reply text / coins under it. Built in code; sizes in dp.

    private fun dp(v: Float, ctx: android.content.Context) =
        (v * ctx.resources.displayMetrics.uiDensity).toInt()

    private fun buildStoryReplyView(parent: ViewGroup): View {
        val ctx = parent.context
        val root = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(-1, -2)
            setPadding(dp(12f, ctx), dp(4f, ctx), dp(12f, ctx), dp(4f, ctx))
            clipChildren = false
            clipToPadding = false
        }
        root.addView(TextView(ctx).apply {
            id = R.id.date
            textSize = 10.5f
            typeface = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.app_font_medium)
            setTextColor(0xFFA3A3A8.toInt())
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(8f, ctx), 0, dp(8f, ctx))
            visibility = View.GONE
        }, android.widget.LinearLayout.LayoutParams(-1, -2))
        root.addView(TextView(ctx).apply {
            tag = "storyLabel"
            textSize = 13.5f
            setTextColor(0xFFA0A0A8.toInt())
        }, android.widget.LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(4f, ctx) })
        val frame = android.widget.FrameLayout(ctx).apply {
            tag = "storyFrame"
            clipChildren = false
            clipToPadding = false
            setPadding(dp(18f, ctx), 0, 0, dp(8f, ctx))
        }
        val radius = dp(10f, ctx).toFloat()
        frame.addView(android.widget.ImageView(ctx).apply {
            tag = "storyThumb"
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF2A2A2E.toInt())
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            clipToOutline = true
        }, android.widget.FrameLayout.LayoutParams(dp(112f, ctx), dp(186f, ctx)))
        frame.addView(android.widget.ImageView(ctx).apply {
            tag = "storyPlay"
            setImageResource(R.drawable.ic_reel_video_play_badge)
        }, android.widget.FrameLayout.LayoutParams(dp(18f, ctx), dp(18f, ctx)).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.END
            topMargin = dp(8f, ctx); marginEnd = dp(8f, ctx)
        })
        frame.addView(TextView(ctx).apply {
            tag = "storyEmoji"
            textSize = 34f
            // Emoji take their alpha from the text colour: the theme's default grey
            // text colour made them look dimmed, like an overlay. Opaque = normal emoji.
            setTextColor(android.graphics.Color.WHITE)
            includeFontPadding = false
            setShadowLayer(dp(3f, ctx).toFloat(), 0f, dp(1f, ctx).toFloat(), 0x66000000)
        }, android.widget.FrameLayout.LayoutParams(-2, -2).apply {
            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.START
            marginStart = -dp(18f, ctx)
            bottomMargin = -dp(8f, ctx)
        })
        root.addView(frame, android.widget.LinearLayout.LayoutParams(-2, -2))
        root.addView(TextView(ctx).apply {
            tag = "storyText"
            textSize = 16f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(dp(12f, ctx), dp(8f, ctx), dp(12f, ctx), dp(8f, ctx))
            maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.7f).toInt()
        }, android.widget.LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4f, ctx) })
        root.addView(LayoutInflater.from(ctx).inflate(R.layout.layout_gift_card, root, false).apply {
            tag = "storyGift"
            (layoutParams as android.widget.LinearLayout.LayoutParams).topMargin = dp(4f, ctx)
        })
        root.addView(TextView(ctx).apply {
            tag = "storyTime"
            textSize = 13f
            setTextColor(0xFFDADADA.toInt())
        }, android.widget.LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3f, ctx) })
        return root
    }

    inner class StoryReplyViewHolder(view: View) : BaseViewHolder(view) {
        override val date: TextView = view.findViewById(R.id.date)
        private val label: TextView = view.findViewWithTag("storyLabel")
        private val frame: View = view.findViewWithTag("storyFrame")
        private val thumb: android.widget.ImageView = view.findViewWithTag("storyThumb")
        private val play: View = view.findViewWithTag("storyPlay")
        private val emoji: TextView = view.findViewWithTag("storyEmoji")
        private val text: TextView = view.findViewWithTag("storyText")
        private val time: TextView = view.findViewWithTag("storyTime")
        private val gift: View = view.findViewWithTag("storyGift")
        private val giftCard = GiftCard(gift)

        fun bind(message: Messages) {
            val mine = message.sender == currentUserId.toString()
            val kind = message.storyKind.orEmpty()
            val isCoins = kind == com.app.hihlo.utils.StoryChat.KIND_COINS || message.messageType == MediaType.COIN.name
            val isReaction = kind == com.app.hihlo.utils.StoryChat.KIND_REACTION
            label.text = when {
                isReaction && mine -> "You reacted to their story"
                isReaction -> "Reacted to your story"
                isCoins && mine -> "You sent a gift on their story"
                isCoins -> "Sent a gift on your story"
                mine -> "You replied to their story"
                else -> "Replied to your story"
            }
            val side = if (mine) android.view.Gravity.END else android.view.Gravity.START
            listOf(label, frame, text, gift, time).forEach {
                (it.layoutParams as android.widget.LinearLayout.LayoutParams).gravity = side
            }

            val url = message.storyUrl.orEmpty()
            val isVideo = message.storyType == "V"
            play.isVisible = isVideo
            com.app.hihlo.utils.VideoFrameCache.cancel(thumb)
            Glide.with(thumb).clear(thumb)
            thumb.setImageDrawable(null)
            if (isVideo) {
                com.app.hihlo.utils.VideoFrameCache.load(thumb, listOf(url), dp(200f, thumb.context))
            } else if (url.isNotEmpty()) {
                Glide.with(thumb).load(url).centerCrop().into(thumb)
            }

            emoji.isVisible = isReaction
            if (isReaction) emoji.text = message.message
            text.isVisible = !isReaction && !isCoins
            text.text = message.message
            text.setBackgroundResource(if (mine) R.drawable.bg_cx_bubble_mine else R.drawable.bg_cx_bubble)
            // The gift card has its own time.
            gift.isVisible = isCoins
            time.isVisible = !isCoins
            if (isCoins) giftCard.bind(message, mine, onGiftDetails)
            time.text = ChatUtils.convertToTime(message.time ?: "", "yyyy-MM-dd HH:mm:ss", "h:mm a")

            val longPress = View.OnLongClickListener { v ->
                onLongTap(message, v, mine)
                true
            }
            frame.setOnLongClickListener(longPress)
            text.setOnLongClickListener(longPress)
            gift.setOnLongClickListener(longPress)
            itemView.setOnClickListener { closeKeyboard() }
        }
    }

    fun isIncoming(position: Int) = listOfMessage.getOrNull(position)?.sender != currentUserId.toString()

    /** The small DP beside the bubble; a voice message has it inside. */
    fun hasDpBeside(position: Int) =
        isIncoming(position) && listOfMessage.getOrNull(position)?.messageType != MediaType.AUDIO.name

    /** The emojis under a message, each once. */
    fun reactions(position: Int) = listOfMessage.getOrNull(position)?.reactions?.values?.distinct().orEmpty()

    private fun setDay(holder: BaseViewHolder, position: Int) {
        holder.date?.let { date ->
            // Incoming rows start after the DP: move the date back to the middle of the screen.
            date.translationX = if (hasDpBeside(position)) {
                -date.resources.getDimensionPixelSize(IncomingAvatarDecoration.INSET) / 2f
            } else 0f
            if (position > 0) {
                if (listOfMessage[position - 1].date != listOfMessage[position].date) {
                    date.isVisible = true
                    date.text = listOfMessage[position].date
                } else {
                    date.isVisible = false
                }
            } else {
                date.isVisible = true
                date.text = listOfMessage[position].date
            }
        }
    }


    inner class RightTextViewHolder(val binding: ChatitemrightBinding) :
        BaseViewHolder(binding.root) {
        override val date: TextView = binding.date
        private val quote = ReplyQuoteView(binding.root.findViewById(R.id.replyQuote))
        @SuppressLint("ClickableViewAccessibility")
        fun bind(message: Messages, position: Int) {
            val gestureDetector =
                GestureDetector(itemView.context, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onLongPress(e: MotionEvent) {
                        onLongTap(message, binding.mainLayout, true)
                    }
                    override fun onSingleTapUp(p0: MotionEvent): Boolean {
                        closeKeyboard()
                        return true
                    }
                })
            binding.root.setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                true
            }
            quote.bind(ReplyTo.original(listOfMessage, position), mine = true, currentUserId.toString(), friendName)
            binding.showMessage.visibility = View.VISIBLE
            binding.showMessage.text = message.message
            binding.forwardedLabel.isVisible = message.isForwarded
//            binding.reaction.text = getUniqueEmojis(message.reaction)
            binding.timeView.text = textTime(message)
//            if (listType== toggleChatsType[0]){
            Log.i("TAG", "check mess bind: "+message)
                binding.statusIcon.setImageResource(checkMessageStatus(message))
//            }else{
//                binding.statusIcon.isVisible=false
//            }
        }
    }
    inner class VoiceViewHolder(val binding: ChatVoiceBinding) : BaseViewHolder(binding.root) {
        override val date: TextView = binding.date
        private var message = Messages()
        private var levels = emptyList<Int>()
        private var shownDp: String? = null
        private val showPlayback = ::showProgress

        init {
            binding.voicePlay.setOnClickListener {
                message.url?.takeIf { it.isNotBlank() }?.let { voicePlayer.toggle(message.messageId.orEmpty(), it) }
            }
            binding.voiceWave.onSeek = { voicePlayer.seek(message.messageId.orEmpty(), it) }
            val hold = View.OnLongClickListener {
                onLongTap(message, binding.mainLayout, isMine(message))
                true
            }
            listOf(binding.innerLayout, binding.voicePlay, binding.voiceWave).forEach { it.setOnLongClickListener(hold) }
            binding.innerLayout.setOnClickListener { closeKeyboard() }
            binding.mainLayout.setOnClickListener { closeKeyboard() }
            binding.root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = voicePlayer.addListener(showPlayback)
                override fun onViewDetachedFromWindow(v: View) = voicePlayer.removeListener(showPlayback)
            })
        }

        fun bind(message: Messages) {
            this.message = message
            val mine = isMine(message)
            putBubble(binding.innerLayout, mine)
            levels = Voice.levels(message)
            binding.voiceMicEdge.setColorFilter(Color.parseColor(if (mine) "#3B3483" else "#242426"))
            binding.voiceWave.style(
                big = false, played = Color.WHITE,
                rest = Color.parseColor(if (mine) "#A29CD0" else "#87878C"), dotColor = Color.WHITE
            )
            val textColor = Color.parseColor(if (mine) "#D8D4EE" else "#CFCFCF")
            binding.voiceLength.setTextColor(textColor)
            binding.voiceTime.setTextColor(textColor)
            binding.voiceTime.text = timeOf(message)
            binding.statusIcon.isVisible = mine
            binding.statusIcon.setImageResource(checkMessageStatus(message))
            val dp = if (mine) myImage else friendImage
            // A new tick redraws the row; the picture stays.
            if (shownDp == null || shownDp != dp.orEmpty()) {
                shownDp = dp.orEmpty()
                Glide.with(binding.voiceDp).load(dp).circleCrop()
                    .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(binding.voiceDp)
            }
            showProgress()
        }

        /** The part that changes while it plays. */
        private fun showProgress() {
            val id = message.messageId.orEmpty()
            val playing = voicePlayer.isPlaying(id)
            val progress = voicePlayer.progress(id)
            val length = Voice.durationMs(message)
            binding.voicePlay.setImageResource(if (playing) R.drawable.ic_voice_pause else R.drawable.ic_voice_play)
            binding.voicePlay.contentDescription = if (playing) "Pause voice message" else "Play voice message"
            binding.voiceWave.show(levels, progress)
            // How far it is while it plays, its length otherwise.
            binding.voiceLength.text = Voice.length(if (progress > 0f) (length * progress).toLong() else length)
        }
    }

    private fun isMine(message: Messages) = message.sender == currentUserId.toString()

    private fun timeOf(message: Messages) = ChatUtils.convertToTime(message.time ?: "", "yyyy-MM-dd HH:mm:ss", "h:mm a")

    /** Mine on the right in blue violet, theirs on the left in grey. */
    private fun putBubble(bubble: View, mine: Boolean) {
        bubble.setBackgroundResource(if (mine) R.drawable.bg_cx_bubble_mine else R.drawable.bg_cx_bubble)
        bubble.updateLayoutParams<LinearLayout.LayoutParams> {
            gravity = if (mine) Gravity.END else Gravity.START
            marginStart = bubble.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._8sdp)
            marginEnd = bubble.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._7sdp)
        }
    }

    inner class LeftMediaViewHolder(val binding: ChatMediaLeftBinding) :
        BaseViewHolder(binding.root) {
        override val date: TextView = binding.date
        fun bind(message: Messages) {
            val gestureDetector =
                GestureDetector(itemView.context, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onLongPress(e: MotionEvent) {
                        onLongTap(message, binding.mainLayout, false)
                    }
                    override fun onSingleTapUp(p0: MotionEvent): Boolean {
                        getSelectedItem(message.message ?: "", message.messageType ?: "", message, 1)
                        return true
                    }
                })
            binding.root.setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                true
            }
//            binding.reaction.setOnClickListener {
//                getSelectedItem(message.message ?: "", message.messageType ?: "", message, 1)
//            }
//            binding.reaction.text = getUniqueEmojis(message.reaction)
            binding.timeView.text = ChatUtils.convertToTime(message.time ?: "", "yyyy-MM-dd HH:mm:ss", "h:mm a")
            when(message.messageType) {
                MediaType.IMAGE.name ->{
                    binding.videoIcon.isVisible=false
                    binding.mediaImage.scaleType = ImageView.ScaleType.CENTER_CROP
                    Glide.with(binding.root.context).load(message.url).error(R.drawable.placeholder_image).placeholder(R.drawable.placeholder_image).into(binding.mediaImage)
                }
                MediaType.VIDEO.name ->{
                    binding.videoIcon.isVisible=true
                    binding.mediaImage.scaleType = ImageView.ScaleType.CENTER_CROP
                    Glide.with(binding.root.context).load(message.message).error(R.drawable.placeholder_image).placeholder(R.drawable.placeholder_image).into(binding.mediaImage)
                }
                MediaType.DOCUMENT.name ->{
                    binding.videoIcon.isVisible=false
                    binding.mediaImage.scaleType = ImageView.ScaleType.FIT_CENTER
                    var mimeType = ""
                    getMimeType(message.message ?: ""){
                        if (it != null) {
                            mimeType = it
                        }
                    }
//                    Glide.with(binding.root.context).load(Utils.getFileIcon(mimeType)).into(binding.mediaImage)
                }
            }
        }
    }
    inner class RightMediaViewHolder(val binding: ChatMediaRightBinding) :
        BaseViewHolder(binding.root) {
        override val date: TextView = binding.date
        fun bind(message: Messages) {
            val gestureDetector =
                GestureDetector(itemView.context, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onLongPress(e: MotionEvent) {
                        onLongTap(message, binding.mainLayout, true)
                    }
                    override fun onSingleTapUp(p0: MotionEvent): Boolean {
                        getSelectedItem(message.message ?: "", message.messageType ?: "", message, 1)
                        return true
                    }
                })
            binding.root.setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                true
            }
//            binding.reaction.setOnClickListener {
//                getSelectedItem(message.message ?: "", message.messageType ?: "", message, 1)
//            }
//            binding.reaction.text = getUniqueEmojis(message.reaction)
//            binding.reaction.text = message.reaction["0"]?.emoji
            binding.timeView.text = ChatUtils.convertToTime(message.time ?: "", "yyyy-MM-dd HH:mm:ss", "h:mm a")
//            if (listType== toggleChatsType[0]){
                binding.statusIcon.setImageResource(checkMessageStatus(message))
//            }else{
//                binding.statusIcon.isVisible=false
//            }
            when(message.messageType) {
                MediaType.IMAGE.name ->{
                    binding.videoIcon.isVisible=false
                    binding.mediaImage.scaleType = ImageView.ScaleType.CENTER_CROP
                    Glide.with(binding.root.context).load(message.url).error(R.drawable.placeholder_image).placeholder(R.drawable.placeholder_image).into(binding.mediaImage)
                }
                MediaType.VIDEO.name ->{
                    binding.videoIcon.isVisible=true
                    binding.mediaImage.scaleType = ImageView.ScaleType.CENTER_CROP
                    Glide.with(binding.root.context).load(message.message).error(R.drawable.placeholder_image).placeholder(R.drawable.placeholder_image).into(binding.mediaImage)
                }
                MediaType.DOCUMENT.name ->{
                    binding.videoIcon.isVisible=false
                    binding.mediaImage.scaleType = ImageView.ScaleType.FIT_CENTER
                    var mimeType = ""
                    getMimeType(message.message ?: ""){
                        if (it != null) {
                            mimeType = it
                        }
                    }
//                    Glide.with(binding.root.context).load(Utils.getFileIcon(mimeType)).into(binding.mediaImage)
                }
            }
        }
    }
    inner class LeftTextViewHolder(val binding: ChatitemleftBinding) :
        BaseViewHolder(binding.root) {
        override val date: TextView = binding.date
        private val quote = ReplyQuoteView(binding.root.findViewById(R.id.replyQuote))
        fun bind(message: Messages, position: Int) {
            val gestureDetector =
                GestureDetector(itemView.context, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onLongPress(e: MotionEvent) {
                        onLongTap(message, binding.mainLayout, true)
                    }
                    override fun onSingleTapUp(p0: MotionEvent): Boolean {
                        closeKeyboard()
                        return true
                    }
                })
            binding.root.setOnTouchListener { _, event ->
                gestureDetector?.onTouchEvent(event)
                true
            }
            quote.bind(ReplyTo.original(listOfMessage, position), mine = false, currentUserId.toString(), friendName)
//            binding.reaction.setOnClickListener {
//                getSelectedItem(message.message ?: "", message.messageType ?: "", message, 1)
//            }
//            binding.reaction.text = message.reaction["0"]?.emoji
//            binding.reaction.text = getUniqueEmojis(message.reaction)
            binding.showMessage.visibility = View.VISIBLE
            binding.showMessage.text = message.message
            binding.forwardedLabel.isVisible = message.isForwarded
            binding.timeView.text = textTime(message)
        }
    }

    private fun textTime(message: Messages): String {
        val time = ChatUtils.convertToTime(message.time ?: "", "yyyy-MM-dd HH:mm:ss", "h:mm a")
        return if (message.isEdited) "Edited  $time" else time
    }

    /** Gift sent in the chat: a card drawn by the app, never a picture. */
    inner class CoinViewHolder(val binding: ChatCoinBinding) :
        BaseViewHolder(binding.root) {
        override val date: TextView = binding.date
        private val cardView: View = binding.root.findViewById(R.id.innerLayout)
        private val card = GiftCard(cardView)
        @SuppressLint("ClickableViewAccessibility")
        fun bind(message: Messages) {
            val mine = currentUserId.toString() == message.sender
            val gestureDetector =
                GestureDetector(itemView.context, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onLongPress(e: MotionEvent) {
                        onLongTap(message, binding.mainLayout, mine)
                    }
                    override fun onSingleTapUp(p0: MotionEvent): Boolean {
                        closeKeyboard()
                        return true
                    }
                })
            binding.root.setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                true
            }
            cardView.layoutParams = (cardView.layoutParams as android.widget.LinearLayout.LayoutParams).apply {
                gravity = if (mine) Gravity.END else Gravity.START
            }
            card.bind(message, mine, onGiftDetails)
            cardView.findViewById<View>(R.id.giftDetails).setOnLongClickListener {
                onLongTap(message, binding.mainLayout, mine)
                true
            }
        }
    }
    inner class CallingViewHolder(val binding: ChatCallingBinding) : BaseViewHolder(binding.root) {
        override val date: TextView = binding.date
        fun bind(message: Messages) {
            val mine = isMine(message)
            val call = ChatCall(message, mine)
            putBubble(binding.innerLayout, mine)
            binding.callImage.setImageResource(call.icon)
            binding.callTitle.text = call.title
            binding.callDetail.text = call.detail
            binding.timeView.text = timeOf(message)
            val grey = Color.parseColor(if (mine) "#C6B9BE" else "#BCBCC0")
            binding.callDetail.setTextColor(grey)
            binding.timeView.setTextColor(grey)
            binding.mainLayout.setOnClickListener { closeKeyboard() }
            binding.innerLayout.setOnClickListener { if (call.missed) onCallBack(call.video) else closeKeyboard() }
            binding.innerLayout.setOnLongClickListener {
                onLongTap(message, binding.mainLayout, mine)
                true
            }
        }
    }
    /*fun getUniqueEmojis(reactionMap: Map<String, Reaction>): String {
        val uniqueEmojis = mutableSetOf<String>() // Use a Set to ensure uniqueness

        for (reaction in reactionMap.values) {
            if (uniqueEmojis.size < 3) {
                uniqueEmojis.add(reaction.emoji) // Add emoji only if unique
            } else {
                break // Stop when we have 3 unique emojis
            }
        }

        return uniqueEmojis.joinToString("") // Concatenate emojis into a string
    }*/

    override fun getItemViewType(position: Int):Int{
        val sender = listOfMessage[position].sender
        val type =  listOfMessage[position].messageType
       val currentUser = currentUserId.toString()
        Log.i("TAG", "getItemViewType: "+sender+"   "+currentUser)

        if (listOfMessage[position].isTyping) return VIEW_TYPE_TYPING
        if (!listOfMessage[position].storyUrl.isNullOrBlank()) return VIEW_TYPE_STORY
        return if (sender == currentUser && (type==MediaType.TEXT.name||type==MediaType.REPLY.name)) {
           RIGHT_TEXT
       }else if (sender != currentUser && (type==MediaType.TEXT.name||type==MediaType.REPLY.name)){
           LEFT_TEXT
       } else if (sender == currentUser && (type==MediaType.IMAGE.name || type==MediaType.VIDEO.name || type==MediaType.DOCUMENT.name)) {
           RIGHT_MEDIA
       }else if (sender != currentUser && (type==MediaType.IMAGE.name || type==MediaType.VIDEO.name || type==MediaType.DOCUMENT.name)){
           LEFT_MEDIA
       }else if (type==MediaType.AUDIO.name) {
            VIEW_TYPE_VOICE
        }else if ((type==MediaType.COIN.name)){
            VIEW_TYPE_COIN
        }else if (type==MediaType.CALL.name){
            VIEW_TYPE_CALLING
        }
        else {
           0
       }
        return LEFT_TEXT
    }

    /**
     * Shows [newList]. When only ticks or the typing bubble changed, just those rows are redrawn.
     */
    fun update(newList: List<Messages>) {
        val old = listOfMessage
        val oldCount = old.count { !it.isTyping }
        val count = newList.count { !it.isTyping }
        listOfMessage = newList.toMutableList()
        if (oldCount != count || (0 until count).any { old[it].messageId != newList[it].messageId }) {
            notifyDataSetChanged()
            return
        }
        // The payload redraws the row in place, without the fade.
        for (i in 0 until count) if (old[i] != newList[i]) notifyItemChanged(i, "status")
        val wasTyping = old.size > oldCount
        val isTyping = newList.size > count
        if (wasTyping && !isTyping) notifyItemRemoved(count)
        if (!wasTyping && isTyping) notifyItemInserted(count)
    }

    fun setList(newList: MutableList<Messages>) {
        this.listOfMessage = newList
    }
//    fun addOfflineMessage(message:Messages){
//        this.listOfMessage.add(message)
//        notifyDataSetChanged()
//    }
    fun getMimeType(url: String, callback: (String?) -> Unit) {
        val mimeType = getMimeTypeFromUrl(url)
        if (mimeType != null) {
            callback(mimeType)
        } else {
            fetchMimeTypeFromHeader(url, callback)
        }
    }
    private fun getMimeTypeFromUrl(url: String): String? {
        return MimeTypeMap.getFileExtensionFromUrl(url)?.let { extension ->
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase())
        }
    }

    private fun fetchMimeTypeFromHeader(url: String, callback: (String?) -> Unit) {
        val request = Request.Builder().url(url).head().build()
        val client = OkHttpClient()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback(null)
            }

            override fun onResponse(call: Call, response: Response) {
                val contentType = response.header("Content-Type")
                callback(contentType)
            }
        })
    }
    open class BaseViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        open val date: TextView? = null
    }
    interface OnMessageSwipeListener {
        fun onMessageSwiped(message: Messages)
    }


}

