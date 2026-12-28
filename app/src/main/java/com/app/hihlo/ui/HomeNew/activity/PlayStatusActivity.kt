package com.app.hihlo.ui.HomeNew.activity

import com.app.hihlo.utils.uiDensity
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.ScrollingMovementMethod
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.app.hihlo.R
import com.app.hihlo.utils.OwnerHeaderView.Pill
import com.app.hihlo.databinding.ActivityPlayStatusBinding
import com.app.hihlo.databinding.PopupChatSideOptionsBinding
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.save_recent_chat.request.SaveRecentChatRequest
import com.app.hihlo.model.story_delete.request.StoryDeleteRequest
import com.app.hihlo.model.story_response.Story
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.utils.StorySeen
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.HomeNew.adapter.PostsAdapter
import com.app.hihlo.ui.HomeNew.utility.CircleOutlineProvider
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.home.view_model.NewStoryViewModel
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.utils.BlockReportUserDialog
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.CommonUtils.toPx
import com.app.hihlo.HiHloApplication
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.palette.graphics.Palette
import com.app.hihlo.utils.FastBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import androidx.core.net.toUri
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi

class PlayStatusActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayStatusBinding

    private var player: ExoPlayer? = null
    private lateinit var userStoryList: ArrayList<StoryUser>

    private var currentUserIndex = 0
    private var currentStoryIndex = 0

    private var isPaused = false
    /** True only between onResume and onPause; nothing may play while the app is in the background. */
    private var isActivityResumed = false
    /** The story was paused because the app went to the background (not by the user). */
    private var pausedByLifecycle = false
    private var isSinglePlayMode = false

    private val handler = Handler(Looper.getMainLooper())
    private val progressHandler = Handler(Looper.getMainLooper())

    private var imageDuration = 10000L
    private var imageRemaining = 5000L
    private var imageStartTime = 0L
    private var isKeyboardVisible = false

    private val viewModel: NewStoryViewModel by viewModels()

    // Swipe down variables
    private var downYRight = 0f
    private var downXRight = 0f
    private var isSwipeDownRight = false
    private var downYLeft = 0f
    private var downXLeft = 0f
    private var isSwipeDownLeft = false

    private var swipeThreshold = 0f
    private var touchSlop = 0
    private var clickThreshold = 0f

    // Hold-to-pause variables
    private var holdRunnable: Runnable? = null
    private var isHolding = false
    private val HOLD_DELAY_MS = 150L
    private val HOLD_MOVE_THRESHOLD_DP = 50f
    private var isHoldPause = false
    private var isDismissing = false
    /** Set once the viewer starts closing; nothing may advance or touch the story list after it. */
    private var isClosing = false
    private var wasMutedBeforeBackground = false
    private var isUserMuteStory = false

    private val imageRunnable = Runnable { playNext() }
    private val progressRunnable = object : Runnable {
        override fun run() {
            updateVideoProgress()
            progressHandler.postDelayed(this, 50)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overridePendingTransition(0, 0)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        binding = ActivityPlayStatusBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // 9:16 story card with a slight curve on all 4 corners (Ajay, 2026-12-08); photos
        // and videos are clipped to it.
        binding.storyFrame.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(
                    0, 0, view.width, view.height,
                    com.app.hihlo.utils.StoryCardLayout.RADIUS_DP * view.resources.displayMetrics.uiDensity
                )
            }
        }
        binding.storyFrame.clipToOutline = true
        binding.root.setBackgroundColor(Color.BLACK)
        // The card's size and place come from the real window size (see applyStoryFrame).
        binding.root.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) binding.root.post { applyStoryFrame() }
        }

        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val initialStatusHeight = if (resId > 0) resources.getDimensionPixelSize(resId) else 0
        val lp = binding.view.layoutParams
        if (lp != null && lp.height != initialStatusHeight) {
            lp.height = initialStatusHeight
            binding.view.layoutParams = lp
        }

        RTVariable.IS_STORY_VIEW = true
        UserDataManager.postCommentIsShow(this@PlayStatusActivity, false)

        // Parse story list
        val json = intent.getStringExtra("story_list") ?: "[]"
        val type = object : TypeToken<ArrayList<StoryUser>>() {}.type
        val fullUserStoryList: ArrayList<StoryUser> = Gson().fromJson(json, type)

        val isSinglePlay = intent.getBooleanExtra("is_play_single", false)
        val targetUserId = intent.getStringExtra("user_id") ?: ""
        isSinglePlayMode = isSinglePlay

        userStoryList = if (isSinglePlay && targetUserId.isNotEmpty()) {
            ArrayList(fullUserStoryList.filter { it.user_id.toString() == targetUserId })
        } else {
            fullUserStoryList
        }

        currentUserIndex = if (isSinglePlayMode) 0 else intent.getIntExtra("play_position", 0)

        if (userStoryList.isEmpty()) {
            finish()
            return
        }

        swipeThreshold = 120 * resources.displayMetrics.uiDensity
        clickThreshold = 10 * resources.displayMetrics.uiDensity
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val holdMovePx = HOLD_MOVE_THRESHOLD_DP * resources.displayMetrics.uiDensity

        // ====== LEFT / RIGHT touch listeners with hold & swipe ======
        binding.rightClickArea.setOnTouchListener { v, event ->
            handleSideTouch(event, v, isRight = true, holdMovePx)
        }
        binding.leftClickArea.setOnTouchListener { v, event ->
            handleSideTouch(event, v, isRight = false, holdMovePx)
        }

        // Touch listeners
        binding.rightClickArea.setOnTouchListener { v, event ->
            handleSideTouch(event, v, isRight = true, holdMovePx)
        }
        binding.leftClickArea.setOnTouchListener { v, event ->
            handleSideTouch(event, v, isRight = false, holdMovePx)
        }

        binding.rightClickArea.setOnClickListener { playNext() }
        binding.leftClickArea.setOnClickListener { playPrevious() }

        binding.ivMenu.bringToFront()
        binding.ivMenu.setOnClickListener {
            pauseStory()
            openSideOptionsPopup(binding.ivMenu)
        }

        // Reply box like chat (Ajay 2026-12-09): the button right of the box is Gift; a tap on
        // the box opens the quick reactions above it (Instagram); as soon as there is text
        // the Gift becomes Send, and empty again turns it back into Gift. The button follows
        // the TEXT, not the focus (before, Send stayed after the keyboard was closed).
        binding.sendEditText.setOnClickListener {
            pauseStory()
            if (binding.sendEditText.text.isNullOrBlank()) openReactionPill()
        }
        binding.sendEditText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                pauseStory()
                if (binding.sendEditText.text.isNullOrBlank()) openReactionPill()
            }
        }
        binding.sendEditText.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val hasText = !s.isNullOrBlank()
                if (hasText) closeReactionPill(resume = false)
                // Text deleted and the box still active: the quick emojis come back, like
                // when the box was first tapped (Ajay 2026-12-12). Gift comes back via setTyping.
                else if (!clearingSentText && binding.sendEditText.hasFocus()) openReactionPill()
                setTyping(hasText)
            }
        })

        binding.sendButton.setOnClickListener {
            val message = binding.sendEditText.text.toString()
            if (message.isBlank()) {
                Toast.makeText(this, "Please enter something!", Toast.LENGTH_SHORT).show()
            } else {
                sendMessage(getCurrentStory(), message)
                // Clearing the sent text must not pop the emojis back up.
                clearingSentText = true
                binding.sendEditText.clearFocus()
                binding.sendEditText.setText("")
                clearingSentText = false
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(binding.sendEditText.windowToken, 0)
                setTyping(false)
                if (!isKeyboardVisible) resumeStory()
            }
        }

        setupOwnStoryBar()
        com.app.hihlo.utils.shadow.LightBackdrop(binding.root).follow(lifecycle)
        setupStoryReactions()

        binding.deleteButton.setOnClickListener {
            pauseStory()
            showDeleteStoryDialog()
        }

        binding.cvUserPic.setOnClickListener { getClick(0) }
        binding.blurBackground.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                updateKeyboardVisibility(false)
                resumeStory()
            }
            true
        }
        binding.btnMuteUnmute.setOnClickListener {
            if (isUserMuteStory) {
                isUserMuteStory = false
                player?.volume = 1f
                wasMutedBeforeBackground = false
                binding.btnMuteUnmute.setImageResource(R.drawable.un_mute_icon)
            } else {
                isUserMuteStory = true
                player?.volume = 0f
                wasMutedBeforeBackground = true
                binding.btnMuteUnmute.setImageResource(R.drawable.mute_icon)
            }
        }

        com.app.hihlo.utils.VolumeUnmute.whileResumed(this) {
            // Same as a tap on the muted speaker icon.
            if (isUserMuteStory && currentStoryOrNull()?.asset_type == "V") binding.btnMuteUnmute.performClick()
        }

        setupSwipeToDismiss()
        playCurrentStory()
        setObserver()

        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            // Punch-hole / notch phones can report a cutout taller than the status bar.
            val statusBarHeight = maxOf(
                insets.getInsets(WindowInsetsCompat.Type.statusBars()).top,
                insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top
            )
            val lp = binding.view.layoutParams
            if (lp.height != statusBarHeight) {
                lp.height = statusBarHeight
                binding.view.layoutParams = lp
            }
            val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val navHeight = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            // Full-width 9:16 card under the status bar, caption under it, all above
            // the navigation bar. Same maths as the story editor: see StoryCardLayout.
            storyStatusInset = statusBarHeight
            storyNavInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            applyStoryFrame()
            val keyboardVisible = imeHeight > navHeight
            // Keyboard closed with nothing typed: leave typing mode (smiley + gift come back).
            if (!keyboardVisible && isKeyboardVisible && binding.sendEditText.text.isNullOrBlank()) {
                binding.sendEditText.clearFocus()
                closeReactionPill(resume = false)
            }
            if (keyboardVisible) {
                isKeyboardVisible = true
                pauseStory()
                binding.bottomLayout.translationY = -(imeHeight - navHeight).toFloat()
                // Lift the Message box (on the photo) just above the keyboard.
                val below = binding.root.height - binding.replyBar.bottom
                binding.replyBar.translationY =
                    -(imeHeight - below + dpToPx(8)).coerceAtLeast(0).toFloat()
                // The quick reactions sit right above the lifted Message box.
                binding.reactionPill.translationY = binding.replyBar.translationY
            } else {
                isKeyboardVisible = false
                if (!reactionUiOpen) resumeStory()
                binding.bottomLayout.translationY = 0f
                binding.replyBar.translationY = 0f
                binding.reactionPill.translationY = 0f
            }
            insets
        }
    }

    // =========================================================================
    // Story card size / place (client reference, 2026-12-08)
    // =========================================================================

    private var storyStatusInset = 0
    private var storyNavInset = 0
    private var storyFrameSpec: com.app.hihlo.utils.StoryCardLayout.Frame? = null
    private var isOwnStoryShown = false

    /**
     * Full screen width, exactly 9:16, never narrower (that was the "side margin"):
     * see StoryCardLayout.compute. The story editor uses the same numbers, so a story
     * sits in the same place while adding it and while watching it.
     */
    private fun applyStoryFrame() {
        val w = binding.root.width
        val h = binding.root.height
        if (w <= 0 || h <= 0) return
        val f = com.app.hihlo.utils.StoryCardLayout.compute(
            w, h, storyStatusInset, storyNavInset, resources.displayMetrics.uiDensity
        )
        if (f == storyFrameSpec) return
        storyFrameSpec = f
        (binding.storyFrame.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
            lp.dimensionRatio = null
            lp.width = f.width
            lp.height = f.height
            lp.topMargin = f.top
            binding.storyFrame.layoutParams = lp
        }
        (binding.storyProgressContainer.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
            lp.topMargin = f.progressTop
            binding.storyProgressContainer.layoutParams = lp
        }
        applyCaptionPosition()
        showCaptionLine()
    }

    /**
     * Caption just UNDER the card (reference). On short phones with no room under the
     * card it sits on the card's bottom, over a soft dark fade.
     * The mute button sits above whatever is at the bottom of the card.
     */
    private fun applyCaptionPosition() {
        val unset = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
        val inside = storyFrameSpec?.captionInside == true
        val bottomRow = if (isOwnStoryShown) binding.bottomLayout.id else binding.replyBar.id
        // Ajay (2026-12-09, sir's phone, again): the caption must be at the BOTTOM on every
        // device. On phones with no room under the card the caption used to sit on the card
        // ABOVE the Message row (looked "upar"). Now it is the last thing on the card, and
        // the Message row / own-story bar moves up above it: same order as on tall phones.
        val hasCaption = !binding.captionCollapsed.text.isNullOrBlank()
        val captionAtCardBottom = inside && hasCaption
        for (row in listOf(binding.replyBar, binding.bottomLayout)) {
            (row.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { rl ->
                val wantTop = if (captionAtCardBottom) binding.captionContainer.id else unset
                val wantBottom = if (captionAtCardBottom) unset else binding.storyFrame.id
                val wantMargin = dpToPx(if (captionAtCardBottom) 6 else if (row === binding.replyBar) 10 else 12)
                if (rl.bottomToTop != wantTop || rl.bottomToBottom != wantBottom || rl.bottomMargin != wantMargin) {
                    rl.bottomToTop = wantTop
                    rl.bottomToBottom = wantBottom
                    rl.bottomMargin = wantMargin
                    row.layoutParams = rl
                }
            }
        }
        (binding.captionContainer.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
            lp.topToBottom = unset
            lp.topToTop = unset
            lp.bottomToTop = unset
            lp.bottomToBottom = unset
            lp.topMargin = 0
            lp.bottomMargin = 0
            // The card can be narrower than the screen (tablets): the strip keeps to the card.
            lp.startToStart = binding.storyFrame.id
            lp.endToEnd = binding.storyFrame.id
            if (inside) {
                lp.bottomToBottom = binding.storyFrame.id
                lp.bottomMargin = dpToPx(4)
            } else {
                lp.topToBottom = binding.storyFrame.id
                lp.topMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._2sdp)
            }
            binding.captionContainer.layoutParams = lp
        }
        binding.replyScrim.isVisible = inside
        (binding.btnMuteUnmute.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
            val anchor = bottomRow
            if (lp.bottomToTop != anchor || lp.bottomMargin != dpToPx(12)) {
                lp.bottomToTop = anchor
                lp.bottomToBottom = unset
                lp.bottomMargin = dpToPx(12)
                binding.btnMuteUnmute.layoutParams = lp
            }
        }
    }

    // =========================================================================
    // Own story actions (Instagram style): Activity, Share to, Share on...,
    // Boost, Mention, More — white icons in gray circles with labels.
    // =========================================================================

    /** Views count under the eye button; updated for every story. */
    private var ownStoryViewsLabel: TextView? = null

    private fun setupOwnStoryBar() {
        val bar = binding.ownStoryBar
        bar.removeAllViews()
        // Sits ON the bottom of the story card (client, 2026-12-08).
        bar.setPadding(dpToPx(14), 0, dpToPx(14), 0)
        // TOP + every button reserves its label line: both circles stay on one line
        // whether or not the eye shows a count (Ajay, 2026-12-08).
        bar.gravity = android.view.Gravity.TOP
        // Only two buttons: views (eye + count) on the left, 3 dots on the right.
        // The views button only shows the count; tapping it does nothing (Ajay).
        ownStoryViewsLabel = addOwnStoryAction(bar, R.drawable.ic_story_activity, "0", null)
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        addOwnStoryAction(bar, R.drawable.ic_story_more, null) { showOwnStoryMoreSheet() }
    }

    private fun updateOwnStoryViews(story: Story) {
        ownStoryViewsLabel?.text = RTVariable.formatCount(story.seen_count ?: 0)
    }

    private fun addOwnStoryAction(
        bar: LinearLayout,
        iconRes: Int,
        label: String?,
        onClick: (() -> Unit)?
    ): TextView? {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
        }
        val circle = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_story_action_circle)
            layoutParams = LinearLayout.LayoutParams(dpToPx(48), dpToPx(48))
        }
        circle.addView(ImageView(this).apply {
            setImageResource(iconRes)
            layoutParams = FrameLayout.LayoutParams(dpToPx(22), dpToPx(22), android.view.Gravity.CENTER)
        })
        item.addView(circle)
        val labelView = (label ?: "0").let {
            com.app.hihlo.utils.shadow.SoftShadowTextView(this).apply {
                text = it
                // No label: an invisible one keeps the same height, so circles line up.
                visibility = if (label == null) View.INVISIBLE else View.VISIBLE
                setTextColor(Color.WHITE)
                textSize = 15.5f
                maxLines = 1
                typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.app_font_semibold)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dpToPx(5) }
            }
        }
        item.addView(labelView)
        bar.addView(item)
        return if (label != null) labelView else null
    }

    private fun comingSoon(feature: String) {
        Toast.makeText(this, "$feature is coming soon", Toast.LENGTH_SHORT).show()
    }

    private fun storyUrl(): String {
        val raw = getCurrentStory().asset_url
        return if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
    }

    /** Activity: who has seen this story (count from the server). */
    private fun showStoryActivity() {
        pauseStory()
        val count = getCurrentStory().seen_count ?: 0
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        // Ajay 2026-12-14: sheet colour runs down behind the phone's nav buttons (no gap).
        com.app.hihlo.utils.SheetChrome.flushToBottom(sheet)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_story_more_sheet)
            setPadding(dpToPx(20), dpToPx(14), dpToPx(20), dpToPx(28))
        }
        content.addView(View(this).apply {
            setBackgroundColor(0x66FFFFFF)
            layoutParams = LinearLayout.LayoutParams(dpToPx(36), dpToPx(4)).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = dpToPx(16)
            }
        })
        content.addView(TextView(this).apply {
            text = "Activity"
            setTextColor(Color.WHITE)
            textSize = 21f
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.app_font_bold)
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(14), 0, 0)
        }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_story_activity)
            layoutParams = LinearLayout.LayoutParams(dpToPx(22), dpToPx(22))
        })
        row.addView(TextView(this).apply {
            text = if (count == 1) "1 view" else "$count views"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(dpToPx(10), 0, 0, 0)
        })
        content.addView(row)
        sheet.setContentView(content)
        (content.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.setOnDismissListener { resumeStory() }
        sheet.show()
    }

    /** Share to / Share on...: system share sheet, or straight to [targetPackage] if installed. */
    private var resumeStoryOnReturn = false

    private fun shareStory(targetPackage: String?) {
        pauseStory()
        resumeStoryOnReturn = true
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, storyUrl())
        }
        val direct = targetPackage?.let { pkg ->
            Intent(send).setPackage(pkg).takeIf { it.resolveActivity(packageManager) != null }
        }
        try {
            startActivity(direct ?: Intent.createChooser(send, "Share story"))
        } catch (e: Exception) {
            Toast.makeText(this, "No app found to share", Toast.LENGTH_SHORT).show()
            resumeStoryOnReturn = false
            resumeStory()
        }
    }

    /** Saves the story photo / video to the phone (Downloads). */
    private fun saveStoryToPhone() {
        val story = getCurrentStory()
        val isVideo = story.asset_type == "V"
        val url = storyUrl()
        if (url.contains(".m3u8", ignoreCase = true)) {
            Toast.makeText(this, "This story can't be saved yet", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val name = "HiHlo_story_${story.id}" + if (isVideo) ".mp4" else ".jpg"
            val request = android.app.DownloadManager.Request(android.net.Uri.parse(url))
                .setTitle(name)
                .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name)
            (getSystemService(DOWNLOAD_SERVICE) as android.app.DownloadManager).enqueue(request)
            Toast.makeText(this, if (isVideo) "Saving video…" else "Saving photo…", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't save the story", Toast.LENGTH_SHORT).show()
        }
    }

    private var captionSheet: com.app.hihlo.utils.MoreTextSheet.Sheet? = null

    /** Caption of the story on screen. */
    private var shownCaption = ""

    /** The same sheet as on Clips: who posted it, Follow and the full caption; story paused. */
    private fun showCaptionSheet(fullText: String) {
        if (userStoryList.isEmpty() || captionSheet?.isShowing == true) return
        val user = getCurrentUser()
        val person = user.userDetail
        captionSheet = com.app.hihlo.utils.MoreTextSheet.show(
            this,
            com.app.hihlo.utils.MoreTextSheet.Person(
                name = binding.tvUserName.text.toString(),
                photo = person.profile_image,
                verified = binding.ivVerifiedNameTick.isVisible,
                createdAt = getCurrentStory().created_at,
                onOpenProfile = { getClick(0) },
                onFollow = { following ->
                    if (following) askUnfollow(user.user_id, person.username, person.profile_image)
                    else setFollowing(user.user_id, true)
                }
            ),
            fullText,
            follow = when {
                isOwnStoryShown -> Pill.NONE
                following[user.user_id] == null -> Pill.WAITING
                following[user.user_id] == true -> Pill.FOLLOWING
                else -> Pill.FOLLOW
            },
            look = com.app.hihlo.utils.MoreTextSheet.Look.STORY,
            onShown = { pauseStory() },
            onClosed = {
                captionSheet = null
                resumeStory()
            }
        )
        if (!isOwnStoryShown) loadFollowState(user.user_id)
    }

    /** Whether I follow the story owners asked about so far. Stories come without it. */
    private val following = HashMap<Int, Boolean>()
    private val followAsked = HashSet<Int>()

    /** Asked while the story plays, so the pill is there when its caption opens. */
    private fun loadFollowState(userId: Int) {
        if (!followAsked.add(userId)) return
        lifecycleScope.launch {
            val answer = com.app.hihlo.utils.PrivateAccount.isFollowing(this@PlayStatusActivity, userId)
            if (answer == null) followAsked.remove(userId) // asked again with the next story
            else showFollowing(userId, answer)
        }
    }

    private fun showFollowing(userId: Int, follows: Boolean) {
        following[userId] = follows
        if (userStoryList.getOrNull(currentUserIndex)?.user_id == userId) captionSheet?.showFollowing(follows)
    }

    private fun askUnfollow(userId: Int, name: String?, photo: String?) =
        com.app.hihlo.utils.UnfollowUserDialog.show(this, name, photo) { setFollowing(userId, false) }

    /** Shows at once; goes back when the server did not take it (or took it as a request). */
    private fun setFollowing(userId: Int, follow: Boolean) {
        showFollowing(userId, follow)
        lifecycleScope.launch {
            val api = RetrofitBuilder.apiService
            val answer = try {
                if (follow) api.followUser(authToken(), com.app.hihlo.model.follow.request.FollowRequest(following_id = userId.toString()))
                else api.unfollowUser(authToken(), com.app.hihlo.model.follow.request.FollowRequest(unfollowId = userId.toString()))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (follow && com.app.hihlo.utils.PrivateAccount.isRequested(answer)) {
                showFollowing(userId, false)
                com.app.hihlo.utils.PrivateAccount.toastRequestSent(this@PlayStatusActivity)
            } else if (answer?.status != 1) {
                showFollowing(userId, !follow)
                Toast.makeText(
                    this@PlayStatusActivity,
                    answer?.message?.takeIf { it.isNotBlank() }
                        ?: "Couldn't ${if (follow) "follow" else "unfollow"}. Please try again.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /** "More" sheet, same options as Instagram's own-story menu (icons + dividers). */
    private fun showOwnStoryMoreSheet() {
        pauseStory()
        val isVideo = getCurrentStory().asset_type == "V"
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        // Ajay 2026-12-14: sheet colour runs down behind the phone's nav buttons (no gap).
        com.app.hihlo.utils.SheetChrome.flushToBottom(sheet)
        var keepPaused = false
        val content = layoutInflater.inflate(R.layout.sheet_own_story_more, null)
        content.findViewById<TextView>(R.id.tvSaveLabel).text =
            if (isVideo) "Save video" else "Save photo"
        content.findViewById<View>(R.id.rowDelete).setOnClickListener {
            keepPaused = true
            sheet.dismiss()
            showDeleteStoryDialog()
        }
        content.findViewById<View>(R.id.rowSave).setOnClickListener {
            sheet.dismiss()
            saveStoryToPhone()
        }
        content.findViewById<View>(R.id.rowShare).setOnClickListener {
            keepPaused = true
            sheet.dismiss()
            shareStory(null)
        }
        sheet.setContentView(content)
        (content.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.window?.setDimAmount(0.55f)
        sheet.setOnDismissListener { if (!keepPaused) resumeStory() }
        sheet.show()
    }

    /** Custom "Delete Story?" popup; the story stays paused while it is open. */
    private fun showDeleteStoryDialog() {
        pauseStory()
        val storyId = getCurrentStory().id
        // New confirm design (Ajay 2026-12-10), same popup as post / clip delete.
        com.app.hihlo.utils.DeleteConfirmDialog.show(
            this,
            title = "Delete story?",
            message = "This story will be permanently deleted.\nYou can't undo this.",
            onDismissWithoutDelete = { resumeStory() },
            onYes = { getDelete(storyId) }
        )
    }

    private fun getCurrentUser() = userStoryList[currentUserIndex]

    private fun getCurrentStory() = getCurrentUser().stories[currentStoryIndex]

    private fun currentStoryOrNull(): Story? =
        userStoryList.getOrNull(currentUserIndex)?.stories?.getOrNull(currentStoryIndex)

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSwipeToDismiss() {
        var downY = 0f
        var downX = 0f
        var isSwipingUp = false
        binding.root.setOnTouchListener { _, event ->
            if (isKeyboardVisible || isDismissing) return@setOnTouchListener false

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    downX = event.rawX
                    isDismissing = false
                    isSwipingUp = false
                    startHoldTimer()
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val diff = event.rawY - downY
                    val diffX = kotlin.math.abs(event.rawX - downX)

                    if (diff < -40 * resources.displayMetrics.uiDensity && diffX < kotlin.math.abs(diff) * 1.5f) {
                        isSwipingUp = true
                        cancelHold()
                    }

                    if (kotlin.math.abs(diff) > 20) {
                        cancelHold()
                        if (isHolding) {
                            isHolding = false
                            resumeStory()
                            isHoldPause = false
                        }
                    }
                    if (diff > 0 && !isHolding && !isSwipingUp) {
                        binding.root.translationY = diff
                        val progress = (diff / binding.root.height).coerceIn(0f, 1f)
                        binding.root.scaleX = 1f - (progress * 0.15f)
                        binding.root.scaleY = 1f - (progress * 0.15f)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    cancelHold()
                    val diff = event.rawY - downY
                    val diffX = kotlin.math.abs(event.rawX - downX)

                    if (isSwipingUp || (diff < -40 * resources.displayMetrics.uiDensity && diffX < kotlin.math.abs(diff) * 1.5f)) {
                        isHolding = false
                        isHoldPause = false
                        openCommentBoxWithKeyboard()
                        return@setOnTouchListener true
                    }

                    if (isHolding) {
                        isHolding = false
                        resumeStory()
                        isHoldPause = false
                        return@setOnTouchListener true
                    }

                    if (diff > 250) {
                        isDismissing = true
                        binding.root.animate()
                            .translationY(binding.root.height.toFloat())
                            .scaleX(0.9f)
                            .scaleY(0.9f)
                            .setDuration(180)
                            .withEndAction { finish() }
                            .start()
                    } else {
                        binding.root.animate()
                            .translationY(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(150)
                            .start()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun setupProgressBars() {
        val container = binding.storyProgressContainer
        container.removeAllViews()
        container.isVisible = true

        val count = getCurrentUser().stories.size

        for (i in 0 until count) {
            // Create a FrameLayout to hold track + progress fill
            val progressWrapper = FrameLayout(this).apply {
                // Thin Instagram-like segments: 2dp tall, 2dp gap.
                layoutParams = LinearLayout.LayoutParams(0, dpToPx(2), 1f).apply {
                    marginStart = if (i == 0) 0 else dpToPx(1)
                    marginEnd = if (i == count - 1) 0 else dpToPx(1)
                }
            }

            // Track (background)
            val track = View(this).apply {
                setBackgroundColor(Color.parseColor("#808080"))
            }

            progressWrapper.addView(
                track,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            // Progress fill (foreground)
            val fill = View(this).apply {
                setBackgroundColor(Color.WHITE)
            }
            val fillParams = FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
            fillParams.gravity = Gravity.START
            progressWrapper.addView(fill, fillParams)

            // Store the fill view for later progress updates
            progressWrapper.tag = fill   // we'll use tag to retrieve it

            container.addView(progressWrapper)

            // Set initial progress for already watched stories
            if (i < currentStoryIndex) {
                (fill.layoutParams as FrameLayout.LayoutParams).width =
                    ViewGroup.LayoutParams.MATCH_PARENT
                fill.requestLayout()
            }
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.uiDensity).toInt()
    }

    @OptIn(UnstableApi::class)
    private fun playCurrentStory() {
        if (currentUserIndex !in userStoryList.indices) {
            finish()
            return
        }
        val user = getCurrentUser()
        if (currentStoryIndex !in user.stories.indices) {
            moveToNextUser()
            return
        }

        setupProgressBars()
        val story = getCurrentStory()

        StorySeen.onWatched(story.id, authToken())

        updateUIForStory(story)
        prefetchUpcomingStories()
        // Keep one player for the whole viewer (like the Home feed) instead of building a
        // new ExoPlayer for every story: the next video starts on a warm decoder and cache.
        player?.let {
            it.playWhenReady = false
            it.stop()
            it.clearMediaItems()
        }
        handler.removeCallbacks(imageRunnable)
        progressHandler.removeCallbacksAndMessages(null)

        val rawUrl = story.asset_url ?: ""
        val validUrl = if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) "https://$rawUrl" else rawUrl

        if (story.asset_type == "I") {
            binding.storyBackground.visibility = View.VISIBLE
            binding.storyImage.visibility = View.VISIBLE
            binding.playerView.visibility = View.GONE

            Glide.with(this)
                .asBitmap()
                .load(validUrl)
                .into(object : CustomTarget<Bitmap>() {
                    override fun onResourceReady(
                        resource: Bitmap,
                        transition: Transition<in Bitmap>?,
                    ) {
                        val softwareBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            && resource.config == Bitmap.Config.HARDWARE) {
                            resource.copy(Bitmap.Config.ARGB_8888, false)
                        } else resource

                        // Automatically crop baked-in black letterbox borders if present
                        val cleanBitmap = cropLetterboxBorders(softwareBitmap)

                        // Fill the 9:16 card (centre crop) so the story shows
                        // exactly as framed in the story editor.
                        binding.storyImage.adjustViewBounds = false
                        binding.storyImage.scaleType = ImageView.ScaleType.CENTER_CROP
                        binding.storyImage.setImageBitmap(cleanBitmap)

                        // Apply top-to-bottom color gradient background from the clean image
                        applyColorGradientBackground(cleanBitmap)
                    }

                    override fun onLoadCleared(placeholder: Drawable?) {}

                    override fun onLoadFailed(errorDrawable: Drawable?) {
                        super.onLoadFailed(errorDrawable)
                    }
                })

            imageRemaining = imageDuration
            if (isActivityResumed) startImageProgress() else holdUntilResumed()
        } else {
            binding.storyBackground.visibility = View.VISIBLE
            binding.storyImage.visibility = View.GONE
            binding.playerView.visibility = View.VISIBLE
            // Stream the story in chunks through the shared disk cache instead of a plain
            // full download; only a few seconds are buffered ahead of the playhead.
            val player = storyPlayer()
            this.player = player
            if (binding.playerView.player !== player) binding.playerView.player = player
            // Fill the 9:16 card; anything outside it is cropped.
            binding.playerView.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            val rawUrl = story.asset_url ?: ""
            val validUrl = if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) "https://$rawUrl" else rawUrl
            val mediaItem = MediaItem.fromUri(validUrl.toUri())
            player?.setMediaItem(mediaItem)
            player?.prepare()

            // Set solid black background for videos (no gradient)
            binding.storyBackground.setBackgroundColor(Color.BLACK)
            binding.root.setBackgroundColor(Color.BLACK)
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))

            if (isUserMuteStory) {
                player?.volume = 0f
                wasMutedBeforeBackground = true
                binding.btnMuteUnmute.setImageResource(R.drawable.mute_icon)
            } else {
                player?.volume = 1f
                wasMutedBeforeBackground = false
                binding.btnMuteUnmute.setImageResource(R.drawable.un_mute_icon)
            }

            if (isActivityResumed) {
                player?.play()
                startVideoProgress()
            } else {
                // Moved on to this story while in the background (e.g. a timer fired
                // just before onPause): load it but don't play until the user is back.
                player?.playWhenReady = false
                holdUntilResumed()
            }
        }
    }

    /** Keeps the current story paused until [onResume] starts it. */
    private fun holdUntilResumed() {
        isPaused = true
        pausedByLifecycle = true
        handler.removeCallbacks(imageRunnable)
        progressHandler.removeCallbacksAndMessages(null)
    }

    /** The viewer's single, reused player; streams in chunks through the shared cache. */
    @OptIn(UnstableApi::class)
    private fun storyPlayer(): ExoPlayer {
        player?.let { return it }
        return ExoPlayer.Builder(this)
            .setLoadControl(com.app.hihlo.utils.MediaStreaming.chunkedLoadControl())
            .setBandwidthMeter(com.app.hihlo.utils.MediaStreaming.bandwidthMeter(this))
            .setMediaSourceFactory(com.app.hihlo.utils.MediaStreaming.mediaSourceFactory(this))
            .build()
            .also { p ->
                p.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) playNext()
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: androidx.media3.common.Player.PositionInfo,
                        newPosition: androidx.media3.common.Player.PositionInfo,
                        reason: Int
                    ) {
                        // Rewound while the app was away: the story bar goes back too.
                        if (reason == Player.DISCONTINUITY_REASON_SEEK) updateVideoProgress()
                    }
                })
                com.app.hihlo.utils.VideoRestart.register(p)
                player = p
            }
    }

    /**
     * Instagram-style: warm up only the next two stories. Videos get their first chunk
     * cached, images are fetched into Glide's cache, so tapping forward is instant.
     */
    private fun prefetchUpcomingStories() {
        val upcoming = ArrayList<Story>(2)
        var u = currentUserIndex
        var s = currentStoryIndex + 1
        while (upcoming.size < 2 && u in userStoryList.indices) {
            val stories = userStoryList[u].stories
            if (s in stories.indices) {
                upcoming.add(stories[s]); s++
            } else {
                u++; s = 0
            }
        }
        val videoUrls = upcoming.filter { it.asset_type != "I" }
            .map { com.app.hihlo.utils.MediaStreaming.normalize(it.asset_url) }
        com.app.hihlo.utils.MediaStreaming.cancelPrefetchesExcept(videoUrls)
        upcoming.forEach { st ->
            val url = com.app.hihlo.utils.MediaStreaming.normalize(st.asset_url) ?: return@forEach
            if (st.asset_type == "I") {
                Glide.with(this).load(url).preload()
            } else {
                com.app.hihlo.utils.MediaStreaming.prefetch(this, url)
            }
        }
    }

    private fun updateUIForStory(story: Story) {
        val user = getCurrentUser()
        binding.tvUserName.text = user.userDetail.name
        // "City, Country" without a stray comma when the city is missing.
        val location = listOf(user.userDetail.city, user.userDetail.country ?: "India")
            .mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .joinToString(", ")
        binding.tvUserLocation.text = com.app.hihlo.utils.PlaceName.pretty(location)
        binding.llUserLocation.visibility = if (location.isEmpty()) View.GONE else View.VISIBLE
        Glide.with(this).load(user.userDetail.profile_image)
            .placeholder(R.drawable.profile_placeholder).into(binding.ivUserPic)

        if (user.userDetail.is_creator == 2 || user.userDetail.is_verified == 1) {
            binding.ivVerifiedNameTick.visibility = View.VISIBLE
        } else {
            binding.ivVerifiedNameTick.visibility = View.GONE
        }

        val time = CommonUtils.getTimeAgo(story.created_at)
        binding.tvStatusTime.text = time
        binding.btnMuteUnmute.isVisible = story.asset_type == "V"

        val loginUserId = Preferences.getCustomModelPreference<LoginResponse>(
            this, LOGIN_DATA
        )?.payload?.userId
        val isMyStory = loginUserId != null && loginUserId == user.user_id

        if (isMyStory) {
            // Own story: Instagram's action row replaces the old eye + delete row
            // (Delete is now under "More").
            binding.seenLayout.visibility = View.GONE
            binding.seenCount.text = (story.seen_count ?: 0).toString()
            updateOwnStoryViews(story)
            binding.ownStoryBar.visibility = View.VISIBLE
            binding.deleteButton.visibility = View.GONE
            binding.sendButton.visibility = View.GONE
            binding.sendEditText.visibility = View.GONE
            binding.replyBar.visibility = View.GONE
            binding.replyScrim.visibility = View.GONE
            closeReactionPill(resume = false)
            binding.ivMenu.visibility = View.GONE
        } else {
            binding.seenLayout.visibility = View.GONE
            binding.ownStoryBar.visibility = View.GONE
            binding.deleteButton.visibility = View.GONE
            // Send only while there is text; otherwise Gift (setTyping keeps them in step).
            binding.sendButton.visibility = if (isTyping) View.VISIBLE else View.INVISIBLE
            binding.storyEmojiButton.visibility = View.GONE
            binding.sendEditText.visibility = View.VISIBLE
            binding.replyBar.visibility = View.VISIBLE
            // The Message box is under the photo now, so no dark fade on the photo.
            binding.replyScrim.visibility = View.GONE
            binding.ivMenu.visibility = View.VISIBLE
        }
        // Own story: views + 3 dots on the card bottom; someone else's: the Message
        // row on the card bottom. The caption is under the card in both cases.
        isOwnStoryShown = isMyStory
        setupCaption(story.caption)
    }

    private fun cropLetterboxBorders(bitmap: Bitmap): Bitmap {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 20 || h <= 20) return bitmap

            var top = 0
            var bottom = h - 1
            var left = 0
            var right = w - 1

            val sampleStepX = (w / 40).coerceAtLeast(1)
            val sampleStepY = (h / 40).coerceAtLeast(1)

            // Scan top rows for black letterbox (up to 45% of height)
            for (y in 0 until (h * 0.45).toInt()) {
                var totalBrightness = 0L
                var count = 0
                for (x in 0 until w step sampleStepX) {
                    val pixel = bitmap.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    totalBrightness += (r + g + b) / 3
                    count++
                }
                val avgBrightness = if (count > 0) totalBrightness / count else 0
                if (avgBrightness > 28) {
                    top = y
                    break
                }
            }

            // Scan bottom rows for black letterbox (from bottom up to 55% of height)
            for (y in (h - 1) downTo (h * 0.55).toInt()) {
                var totalBrightness = 0L
                var count = 0
                for (x in 0 until w step sampleStepX) {
                    val pixel = bitmap.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    totalBrightness += (r + g + b) / 3
                    count++
                }
                val avgBrightness = if (count > 0) totalBrightness / count else 0
                if (avgBrightness > 28) {
                    bottom = y
                    break
                }
            }

            // Scan left columns for black pillarbox (up to 30% of width)
            for (x in 0 until (w * 0.30).toInt()) {
                var totalBrightness = 0L
                var count = 0
                for (y in top..bottom step sampleStepY) {
                    val pixel = bitmap.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    totalBrightness += (r + g + b) / 3
                    count++
                }
                val avgBrightness = if (count > 0) totalBrightness / count else 0
                if (avgBrightness > 28) {
                    left = x
                    break
                }
            }

            // Scan right columns for black pillarbox (from right down to 70% of width)
            for (x in (w - 1) downTo (w * 0.70).toInt()) {
                var totalBrightness = 0L
                var count = 0
                for (y in top..bottom step sampleStepY) {
                    val pixel = bitmap.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    totalBrightness += (r + g + b) / 3
                    count++
                }
                val avgBrightness = if (count > 0) totalBrightness / count else 0
                if (avgBrightness > 28) {
                    right = x
                    break
                }
            }

            val croppedWidth = right - left + 1
            val croppedHeight = bottom - top + 1

            if (croppedWidth > 30 && croppedHeight > 30 &&
                (top > 5 || bottom < h - 6 || left > 5 || right < w - 6)) {
                Bitmap.createBitmap(bitmap, left, top, croppedWidth, croppedHeight)
            } else {
                bitmap
            }
        } catch (e: Exception) {
            bitmap
        }
    }

    private fun extractEdgeColorGradient(bitmap: Bitmap): GradientDrawable {
        return try {
            val palette = try { Palette.from(bitmap).generate() } catch (e: Exception) { null }
            val defaultTop = palette?.getVibrantColor(0)
                ?: palette?.getLightVibrantColor(0)
                ?: palette?.getDominantColor(0xFF334155.toInt())
                ?: 0xFF334155.toInt()

            val defaultBtm = palette?.getDarkVibrantColor(0)
                ?: palette?.getMutedColor(0)
                ?: palette?.getDarkMutedColor(0xFF1E293B.toInt())
                ?: 0xFF1E293B.toInt()

            val sampleW = 60
            val sampleH = 60
            val scaled = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)

            // Extract TOP region color - search in top 40% for non-black pixels
            var topR = 0L
            var topG = 0L
            var topB = 0L
            var topCount = 0

            val topLimit = (sampleH * 0.40).toInt().coerceIn(1, sampleH / 2)
            for (y in 0 until topLimit) {
                for (x in 0 until sampleW) {
                    val pixel = scaled.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    val brightness = (r + g + b) / 3
                    val alpha = Color.alpha(pixel)
                    if (alpha > 40 && brightness > 40) {
                        topR += r
                        topG += g
                        topB += b
                        topCount++
                    }
                }
            }

            // Extract BOTTOM region color - search in bottom 40% for non-black pixels
            var btmR = 0L
            var btmG = 0L
            var btmB = 0L
            var btmCount = 0

            val btmStart = (sampleH * 0.60).toInt().coerceIn(sampleH / 2, sampleH - 1)
            for (y in btmStart until sampleH) {
                for (x in 0 until sampleW) {
                    val pixel = scaled.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    val brightness = (r + g + b) / 3
                    val alpha = Color.alpha(pixel)
                    if (alpha > 40 && brightness > 40) {
                        btmR += r
                        btmG += g
                        btmB += b
                        btmCount++
                    }
                }
            }

            val topColor = if (topCount > 10) {
                Color.rgb((topR / topCount).toInt().coerceIn(0, 255), (topG / topCount).toInt().coerceIn(0, 255), (topB / topCount).toInt().coerceIn(0, 255))
            } else {
                if (defaultTop != 0) defaultTop else 0xFF334155.toInt()
            }

            val btmColor = if (btmCount > 10) {
                Color.rgb((btmR / btmCount).toInt().coerceIn(0, 255), (btmG / btmCount).toInt().coerceIn(0, 255), (btmB / btmCount).toInt().coerceIn(0, 255))
            } else {
                if (defaultBtm != 0) defaultBtm else 0xFF1E293B.toInt()
            }

            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(topColor, btmColor)
            )
        } catch (e: Exception) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF334155.toInt(), 0xFF1E293B.toInt())
            )
        }
    }

    private fun applyColorGradientBackground(bitmap: Bitmap) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            binding.storyBackground.setRenderEffect(null)
        }
        val gradient = extractEdgeColorGradient(bitmap)
        // Only inside the card; around the 9:16 card the screen stays black.
        binding.storyBackground.background = gradient
        binding.root.setBackgroundColor(Color.BLACK)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        binding.storyBackground.visibility = View.VISIBLE
    }

    private fun moveToNextUser() {
        if (currentUserIndex + 1 >= userStoryList.size) {
            // Last story of the last person: close without moving the indexes past the end.
            // They used to point one past the list, so onPause -> pauseStory() during the
            // close animation read userStoryList[size] and crashed the app.
            currentStoryIndex = (getCurrentUser().stories.size - 1).coerceAtLeast(0)
            finish()
            return
        }
        currentUserIndex++
        currentStoryIndex = 0
        playCurrentStory()
    }

    private fun playNext() {
        if (isClosing || currentUserIndex !in userStoryList.indices) return
        currentStoryIndex++
        val user = getCurrentUser()
        if (currentStoryIndex >= user.stories.size) {
            moveToNextUser()
        } else {
            playCurrentStory()
        }
    }

    /**
     * Left tap = previous story. Ajay (2026-12-09, recurring): a story opened from a
     * profile DP, a Clip DP or a post DP (single-person mode) CLOSED on a left tap even
     * when that person had 2-3 stories, because single mode finished at once here. Now it
     * goes back through that person's stories in every mode. On the very first story a
     * left tap restarts it (Instagram); only Back / swipe down closes the viewer.
     */
    private fun playPrevious() {
        if (isClosing || currentUserIndex !in userStoryList.indices) return
        if (currentStoryIndex > 0) {
            currentStoryIndex--
        } else if (currentUserIndex > 0) {
            currentUserIndex--
            currentStoryIndex = (getCurrentUser().stories.size - 1).coerceAtLeast(0)
        } else {
            currentStoryIndex = 0
        }
        playCurrentStory()
    }

    /**
     * One line under the story, with the "more" chevron when it does not fit (Ajay, 2026-12-27).
     * A tap anywhere on the strip opens the whole caption; the story stays paused meanwhile.
     */
    private fun setupCaption(fullText: String?) {
        val caption = fullText?.trim().orEmpty()
        shownCaption = caption
        // Line breaks of the caption become spaces, so the one line shows as much as fits.
        val oneLine = caption.replace(Regex("\\s+"), " ")
        binding.captionContainer.isVisible = caption.isNotEmpty()
        binding.captionCollapsed.text = oneLine
        binding.captionContainer.contentDescription = oneLine
        applyCaptionPosition()
        if (caption.isEmpty()) {
            binding.captionContainer.setOnClickListener(null)
            return
        }
        // Before the first cut decides it: no "more", no sheet.
        binding.captionContainer.setOnClickListener(null)
        showCaptionLine()
        if (!isOwnStoryShown) loadFollowState(getCurrentUser().user_id)
    }

    /** Cut to the card's width at once, chevron included, so it is right from the first frame. */
    private fun showCaptionLine() {
        val card = storyFrameSpec?.width ?: resources.displayMetrics.widthPixels
        val sides = 2 * (resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._4sdp) +
            resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._8sdp))
        com.app.hihlo.utils.MoreTextSheet.showOneLine(
            binding.captionCollapsed, binding.captionContainer.contentDescription ?: "", card - sides
        ) { cut ->
            // The sheet opens only when the line shows "more" (Ajay 2026-12-28).
            binding.captionContainer.setOnClickListener(if (cut) View.OnClickListener { showCaptionSheet(shownCaption) } else null)
        }
    }

    private fun startImageProgress() {
        // Continue from where the photo story was paused instead of restarting it.
        imageStartTime = System.currentTimeMillis() - (imageDuration - imageRemaining).coerceAtLeast(0)
        progressHandler.post(object : Runnable {
            override fun run() {
                if (isPaused) return
                val elapsed = System.currentTimeMillis() - imageStartTime
                val progressFraction = (elapsed.toFloat() / imageDuration).coerceAtMost(1f)
                val wrapper =
                    binding.storyProgressContainer.getChildAt(currentStoryIndex) as? FrameLayout
                val fill = wrapper?.tag as? View
                fill?.let {
                    val totalWidth = wrapper.width
                    val fillWidth = (totalWidth * progressFraction).toInt()
                    (it.layoutParams as FrameLayout.LayoutParams).width = fillWidth
                    it.requestLayout()
                }

                if (elapsed < imageDuration) {
                    progressHandler.postDelayed(this, 50)
                } else {
                    playNext()
                }
            }
        })
    }

    private fun startVideoProgress() {
        progressHandler.post(progressRunnable)
    }

    private fun updateVideoProgress() {
        player?.let {
            val dur = it.duration
            val cur = it.currentPosition
            if (dur > 0) {
                val progressFraction = (cur.toFloat() / dur).coerceAtMost(1f)
                val wrapper =
                    binding.storyProgressContainer.getChildAt(currentStoryIndex) as? FrameLayout
                val fill = wrapper?.tag as? View
                fill?.let { fil ->
                    val totalWidth = wrapper.width
                    val fillWidth = (totalWidth * progressFraction).toInt()
                    (fil.layoutParams as FrameLayout.LayoutParams).width = fillWidth
                    fil.requestLayout()
                }
            }
        }
    }

    private fun pauseStory() {
        if (isPaused) return
        isPaused = true
        player?.pause()
        if (currentStoryOrNull()?.asset_type == "I") {
            val elapsed = System.currentTimeMillis() - imageStartTime
            imageRemaining = (imageDuration - elapsed).coerceAtLeast(0)
        }
        handler.removeCallbacks(imageRunnable)
        progressHandler.removeCallbacksAndMessages(null)
        binding.blurBackground.isVisible = !isHoldPause
    }

    private fun resumeStory() {
        if (!isPaused) return
        // Quick reactions or the Reactions sheet are open: stay paused until they close.
        if (reactionUiOpen) return
        // e.g. a bottom sheet dismissed while the app is in the background.
        if (!isActivityResumed) {
            pausedByLifecycle = true
            return
        }
        if (isClosing) return
        val story = currentStoryOrNull() ?: return
        isPaused = false
        if (story.asset_type == "I") {
            startImageProgress()
        } else {
            player?.play()
            startVideoProgress()
        }
        binding.blurBackground.isVisible = false
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    private fun handleSideTouch(
        event: MotionEvent,
        v: View,
        isRight: Boolean,
        holdMovePx: Float,
    ): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (isRight) {
                    downYRight = event.rawY
                    downXRight = event.rawX
                    isSwipeDownRight = false
                } else {
                    downYLeft = event.rawY
                    downXLeft = event.rawX
                    isSwipeDownLeft = false
                }
                startHoldTimer()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val downX = if (isRight) downXRight else downXLeft
                val downY = if (isRight) downYRight else downYLeft
                val diffY = event.rawY - downY
                val diffX = kotlin.math.abs(event.rawX - downX)

                if (diffY < -40 * resources.displayMetrics.uiDensity && diffX < kotlin.math.abs(diffY) * 1.5f) {
                    // Swiping UP
                    cancelHold()
                }

                if (kotlin.math.abs(diffY) > holdMovePx || diffX > holdMovePx) {
                    cancelHold()
                    if (isPaused && isHoldPause) {
                        resumeStory()
                        isHoldPause = false
                    }
                }

                if (diffY > swipeThreshold && diffX < holdMovePx * 3) {
                    if (isRight) isSwipeDownRight = true else isSwipeDownLeft = true
                }
                if ((isRight && isSwipeDownRight) || (!isRight && isSwipeDownLeft)) {
                    handleSwipeDownAnimation(event, downY)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cancelHold()
                val downX = if (isRight) downXRight else downXLeft
                val downY = if (isRight) downYRight else downYLeft
                val diffY = event.rawY - downY
                val diffX = kotlin.math.abs(event.rawX - downX)
                val totalMoveX = diffX
                val totalMoveY = kotlin.math.abs(diffY)

                if (diffY < -40 * resources.displayMetrics.uiDensity && diffX < kotlin.math.abs(diffY) * 1.5f) {
                    // Swipe up detected - open comment box with keyboard
                    isHolding = false
                    isHoldPause = false
                    openCommentBoxWithKeyboard()
                    return true
                }

                if ((isRight && isSwipeDownRight) || (!isRight && isSwipeDownLeft)) {
                    handleSwipeDownAnimation(event, downY)
                } else if (totalMoveX < touchSlop && totalMoveY < touchSlop) {
                    if (!isHolding) {
                        v.performClick()
                    } else {
                        isHolding = false
                        resumeStory()
                        isHoldPause = false
                    }
                } else if (isHolding) {
                    isHolding = false
                    resumeStory()
                    isHoldPause = false
                }
                return true
            }

            else -> return false
        }
    }

    private fun openCommentBoxWithKeyboard() {
        if (isDismissing) return
        if (binding.sendEditText.visibility != View.VISIBLE) return
        pauseStory()
        binding.sendEditText.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(binding.sendEditText, InputMethodManager.SHOW_IMPLICIT)
        binding.sendEditText.postDelayed({
            val imm2 = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm2?.showSoftInput(binding.sendEditText, InputMethodManager.SHOW_IMPLICIT)
        }, 100)
    }

    private fun handleSwipeDownAnimation(event: MotionEvent, startY: Float): Boolean {
        when (event.action) {
            MotionEvent.ACTION_MOVE -> {
                val diff = event.rawY - startY
                if (diff > 0) binding.root.translationY = diff
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val diff = event.rawY - startY

                if (diff > 250) {
                    // Smoothly continue animation downward before closing
                    binding.root.animate()
                        .translationY(binding.root.height.toFloat())
                        .setDuration(180)
                        .withEndAction {
                            // Reset translation before finish so animation works correctly
                            binding.root.translationY = 0f
                            finish()
                        }
                        .start()
                } else {
                    binding.root.animate()
                        .translationY(0f)
                        .setDuration(150)
                        .start()
                }
                return true
            }

            else -> return false
        }
    }

    private fun startHoldTimer() {
        holdRunnable?.let { handler.removeCallbacks(it) }
        isHolding = false
        val action = Runnable {
            if (!isPaused) {
                isHoldPause = true
                isHolding = true
                pauseStory()
            }
        }
        holdRunnable = action
        handler.postDelayed(action, HOLD_DELAY_MS)
    }

    private fun cancelHold() {
        holdRunnable?.let { handler.removeCallbacks(it) }
    }

    private fun updateKeyboardVisibility(visible: Boolean) {
        if (isKeyboardVisible == visible) return
        isKeyboardVisible = visible
        if (visible) pauseStory()
        else {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(currentFocus?.windowToken, 0)
            binding.blurBackground.isVisible = false
            resumeStory()
        }
    }

    fun getClick(click: Int) {
        if (click == 0 && currentUserIndex in userStoryList.indices) {
            val userId = userStoryList[currentUserIndex].user_id.toString()
            HiHloApplication.isStackMode = true
            RTVariable.IS_STATUS_PROFILE_CLICKED = true
            val intent = Intent(this, HomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                putExtra("navigate_to_profile", true)
                putExtra("profile_user_id", userId)
                putExtra("profile_from", "secondStory")
            }
            startActivity(intent)
        }
    }

    private fun getDelete(storyId: Int) {
        lifecycleScope.launch {
            try {
                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    this@PlayStatusActivity, LOGIN_DATA
                )?.payload?.authToken
                val response = RetrofitBuilder.apiService.deleteStory(
                    token,
                    StoryDeleteRequest(storyId = storyId.toString())
                )
                if (response.status == 1) {
                    RTVariable.IS_STATUS_DELETED = true
                    val currentUser = getCurrentUser()
                    if (currentStoryIndex in currentUser.stories.indices) {
                        currentUser.stories.removeAt(currentStoryIndex)

                        // agar user ki sari stories delete ho gayi
                        if (currentUser.stories.isEmpty()) {
                            userStoryList.removeAt(currentUserIndex)

                            // agar sare users khatam
                            if (userStoryList.isEmpty()) {
                                finish()
                                return@launch
                            }

                            // last user delete hua ho to previous valid index
                            if (currentUserIndex >= userStoryList.size) {
                                currentUserIndex = userStoryList.lastIndex
                            }
                            currentStoryIndex = 0
                        }
                        // The story was paused for the popup; the next one plays normally.
                        isPaused = false
                        binding.blurBackground.isVisible = false
                        setStory()
                    }
                } else {
                    Toast.makeText(this@PlayStatusActivity, response.message.ifBlank { "Couldn't delete the story" }, Toast.LENGTH_SHORT).show()
                    resumeStory()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this@PlayStatusActivity, "Couldn't delete the story", Toast.LENGTH_SHORT).show()
                resumeStory()
            }
        }
    }

    private fun setStory() {
        val user = getCurrentUser()
        if (currentStoryIndex >= user.stories.size) {
            moveToNextUser()
        } else {
            playCurrentStory()
        }
    }

    private fun openSideOptionsPopup(view: View) {
        pauseStory()
        val currentUserId = getCurrentUser().user_id.toString()
        BlockReportUserDialog.show(
            context = this,
            anchorView = view,
            onBlock = {
                BlockFlagBottomSheet().apply {
                    arguments = Bundle().apply {
                        putString("screen", "block")
                        putString("userId", currentUserId)
                    }
                }.show(supportFragmentManager, "BlockBottomSheet")
            },
            onReport = {
                BlockFlagBottomSheet().apply {
                    arguments = Bundle().apply {
                        putString("screen", "flag")
                        putString("userId", currentUserId)
                    }
                }.show(supportFragmentManager, "FlagBottomSheet")
            },
            onCancel = {
                resumeStory()
            }
        )
    }

    // =========================================================================
    // Someone else's story: quick emoji reactions, full emoji picker and gift.
    // =========================================================================

    private val giftViewModel: com.app.hihlo.ui.reels.view_model.ReelsViewModel by viewModels()
    private var availableCoins: Int? = null
    private var pendingGiftCoins: String? = null
    private var pendingGift: com.app.hihlo.ui.chat.SentGift? = null

    private fun authToken(): String = "Bearer " + (Preferences.getCustomModelPreference<LoginResponse>(
        this, LOGIN_DATA
    )?.payload?.authToken ?: "")

    private fun setupStoryReactions() {
        listOf(
            binding.storyEmoji1, binding.storyEmoji2, binding.storyEmoji3, binding.storyEmoji4,
            binding.storyEmoji5, binding.storyEmoji6, binding.storyEmoji7
        ).forEach { tv ->
            tv.setOnClickListener {
                // Send first, so the animation starts from where the emoji sits in the pill.
                sendStoryReaction(tv.text.toString(), source = tv)
                hideReplyKeyboard()
                closeReactionPill(resume = true)
            }
        }
        binding.storyEmojiButton.setOnClickListener {
            if (reactionUiOpen) closeReactionPill(resume = true) else openReactionPill()
        }
        binding.storyEmojiMore.setOnClickListener {
            closeReactionPill(resume = false)
            showEmojiPicker()
        }
        binding.reactionScrim.setOnClickListener {
            // Tap outside the reactions: close them and the keyboard, the story plays on.
            if (binding.sendEditText.text.isNullOrBlank()) hideReplyKeyboard()
            closeReactionPill(resume = !isKeyboardVisible || binding.sendEditText.text.isNullOrBlank())
        }
        binding.storyGiftButton.setOnClickListener {
            closeReactionPill(resume = false)
            openStoryGift()
        }
        // Added first so the reactions callback (added after it) still wins while open.
        onBackPressedDispatcher.addCallback(this, storyBackCallback)
        onBackPressedDispatcher.addCallback(this, reactionBackCallback)

        giftViewModel.getCoinDetailsLiveData().observe(this) {
            if (it.status == Status.SUCCESS && it.data?.status == 1) {
                availableCoins = it.data.payload.coins
            }
        }
        giftViewModel.getSendGiftLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1) {
                        StoryReactions.fly(binding.reactionFxLayer, "🎁")
                        val sent = pendingGiftCoins ?: it.data?.payload?.gift?.coins
                        pendingGiftCoins = null
                        val gift = com.app.hihlo.ui.chat.SentGift.of(pendingGift, it.data?.payload)
                        pendingGift = null
                        if (!sent.isNullOrBlank() && userStoryList.isNotEmpty()) sendMessage(getCurrentStory(), sent, coins = true, gift = gift)
                        com.app.hihlo.utils.CoinsSentPopup.showAfterGift(this, it.data?.payload?.gift?.coins, it.data?.payload?.gift?.recipientName)
                        giftViewModel.hitCoinDetailsApi(authToken())
                    } else {
                        Toast.makeText(this, it.data?.message ?: "Couldn't send the gift", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.ERROR -> Toast.makeText(this, "Couldn't send the gift", Toast.LENGTH_SHORT).show()
                else -> {}
            }
        }
        giftViewModel.hitCoinDetailsApi(authToken())
    }

    /** Quick reactions pill or the Reactions sheet is on screen (the story stays paused). */
    private var reactionUiOpen = false
    /** True while the box is emptied after Send, so the quick emojis stay closed. */
    private var clearingSentText = false
    private var isTyping = false

    /**
     * Phone back / back gesture (Ajay, 2026-12-12): inside one person's stories, back steps
     * to that person's previous story (restarted, progress bars reset like a left tap).
     * On that person's FIRST story back closes the viewer, also when it is the 2nd or 3rd
     * person in the row: back never jumps to the previous person's stories any more.
     */
    private val storyBackCallback = object : androidx.activity.OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (isClosing || currentUserIndex !in userStoryList.indices || currentStoryIndex <= 0) {
                finish(); return
            }
            currentStoryIndex--
            playCurrentStory()
        }
    }

    private val reactionBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            closeReactionPill(resume = true)
        }
    }

    /** Smiley: the pill grows out of the smiley, then the emojis pop in one by one. */
    private fun openReactionPill() {
        if (reactionUiOpen || userStoryList.isEmpty()) return
        pauseStory()
        reactionUiOpen = true
        reactionBackCallback.isEnabled = true
        binding.reactionScrim.visibility = View.VISIBLE
        val pill = binding.reactionPill
        pill.animate().cancel()
        pill.translationY = binding.replyBar.translationY
        pill.visibility = View.VISIBLE
        pill.alpha = 0f
        pill.scaleX = 0.3f
        pill.scaleY = 0.3f
        pill.post {
            pill.pivotX = pill.width / 2f
            pill.pivotY = pill.height.toFloat()
            pill.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
        }
        for (i in 0 until pill.childCount) {
            val child = pill.getChildAt(i)
            val isPlus = child === binding.storyEmojiMore || child === binding.storyEmojiMore.parent
            child.animate().cancel()
            child.alpha = 0f
            child.scaleX = 0.4f
            child.scaleY = 0.4f
            child.translationY = if (isPlus) 0f else dpToPx(12).toFloat()
            child.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setStartDelay(if (isPlus) 200L else i * 30L).setDuration(250)
                .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
        }
    }

    private fun closeReactionPill(resume: Boolean) {
        if (!reactionUiOpen) return
        reactionUiOpen = false
        reactionBackCallback.isEnabled = false
        binding.reactionScrim.visibility = View.GONE
        val pill = binding.reactionPill
        pill.animate().cancel()
        pill.animate().alpha(0f).scaleX(0.3f).scaleY(0.3f).setDuration(150)
            .withEndAction { pill.visibility = View.GONE }.start()
        if (resume) resumeStory()
    }

    private fun hideReplyKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.sendEditText.windowToken, 0)
        binding.sendEditText.clearFocus()
    }

    /** Text in the Message box: Gift turns into Send (and back when empty), like chat. */
    private fun setTyping(typing: Boolean) {
        if (isTyping == typing) return
        isTyping = typing
        val bar = binding.replyBar
        android.transition.TransitionManager.beginDelayedTransition(
            bar, android.transition.ChangeBounds().setDuration(280)
        )
        (binding.sendEditText.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
            lp.endToStart = if (typing) binding.sendButton.id else binding.storyGiftButton.id
            binding.sendEditText.layoutParams = lp
        }
        // No smiley any more (Ajay 2026-12-09): Gift <-> Send only.
        val icons = listOf(binding.storyGiftButton)
        val send = binding.sendButton
        icons.forEach { it.animate().cancel() }
        send.animate().cancel()
        if (typing) {
            icons.forEach { v ->
                v.animate().alpha(0f).scaleX(0.3f).scaleY(0.3f).setDuration(200)
                    .withEndAction { v.visibility = View.INVISIBLE }.start()
            }
            send.visibility = View.VISIBLE
            send.alpha = 0f
            send.scaleX = 0.3f
            send.scaleY = 0.3f
            send.rotation = -30f
            send.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(0f)
                .setStartDelay(80).setDuration(250)
                .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
        } else {
            send.animate().alpha(0f).scaleX(0.3f).scaleY(0.3f).setStartDelay(0).setDuration(150)
                .withEndAction { send.visibility = View.INVISIBLE }.start()
            icons.forEach { v ->
                v.visibility = View.VISIBLE
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start()
            }
        }
    }

    private val toastHandler = Handler(Looper.getMainLooper())

    /** Instagram-style "Reaction sent" pill in the middle of the story. */
    private fun showReactionToast(text: String) {
        val toast = binding.reactionToast
        toastHandler.removeCallbacksAndMessages(null)
        toast.text = text
        toast.visibility = View.VISIBLE
        toast.animate().cancel()
        toast.scaleX = 0.9f
        toast.scaleY = 0.9f
        toast.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
        toastHandler.postDelayed({
            toast.animate().alpha(0f).setDuration(250)
                .withEndAction { toast.visibility = View.GONE }.start()
        }, 1500)
    }

    /** An emoji reaction goes to the story owner as a chat message (no reaction API yet). */
    private fun sendStoryReaction(emoji: String, source: View? = null) {
        if (userStoryList.isEmpty()) return
        sendMessage(getCurrentStory(), emoji, kind = com.app.hihlo.utils.StoryChat.KIND_REACTION)
        StoryReactions.addRecent(this, emoji)
        // Old effect (big emoji in the middle + small ones rising), kept as Ajay asked.
        StoryReactions.fly(binding.reactionFxLayer, emoji)
        // Instagram: the emoji pops, flies into the owner's avatar, then "Reaction sent".
        val root = findViewById<android.widget.FrameLayout>(android.R.id.content)
        val avatar = binding.ivUserPic.parent as? View ?: binding.ivUserPic
        StoryReactions.sendToAvatar(root, emoji, source, avatar) {
            showReactionToast(getString(R.string.story_reaction_sent))
        }
    }

    /** "+": the full Reactions sheet (Recent + categories); tapping one sends it. */
    private fun showEmojiPicker() {
        pauseStory()
        reactionUiOpen = true
        StoryReactions.showSheet(
            this,
            onPick = { emoji -> sendStoryReaction(emoji) },
            onDismiss = {
                reactionUiOpen = false
                resumeStory()
            }
        )
    }

    /** Gift: same coins sheet and confirm dialog as the Home feed, sent to the story owner. */
    private fun openStoryGift() {
        if (userStoryList.isEmpty()) return
        pauseStory()
        val user = getCurrentUser()
        val recipientId = user.user_id
        val name = user.userDetail.name.ifBlank { user.userDetail.username }
        var confirming = false
        val sheet = com.app.hihlo.ui.chat.bottom_sheet.SendCoinsBottomSheetFragment(availableCoins).apply {
            setCreator(name, user.userDetail.profile_image, user.userDetail.is_creator == 2 || user.userDetail.is_verified == 1,
                user.userDetail.city, user.userDetail.country)
            onCoinsSelected = { data ->
                confirming = true
                val chosen = com.app.hihlo.ui.chat.SentGift(giftName, giftQuantity)
                dismiss()
                CommonUtils.showCustomDialogWithBinding(
                    this@PlayStatusActivity, "Do you want to send ${data.coins} coins to $name",
                    onYes = {
                        pendingGiftCoins = data.coins.toString()
                        pendingGift = chosen
                        giftViewModel.hitSendGiftApi(
                            authToken(),
                            com.app.hihlo.model.send_gift.SendGiftRequest(
                                coins = data.coins.toString(),
                                recipientId = recipientId.toString(),
                                recipient_id = recipientId.toString(),
                                // Stories have no gift type on the server yet: a story
                                // gift goes to the user like a chat gift.
                                type = "chat"
                            )
                        )
                        resumeStory()
                    },
                    onNo = { resumeStory() }
                )
            }
            onBottomSheetDismissed = { if (!confirming) resumeStory() }
        }
        sheet.show(supportFragmentManager, "story_gift")
    }

    /**
     * Story reply / reaction / coins go to the story owner's chat like Instagram
     * (same Firestore chat + save-recent-chat as the Chat screen), see [StoryChat].
     */
    private fun sendMessage(
        other: Story,
        message: String,
        coins: Boolean = false,
        kind: String = if (coins) com.app.hihlo.utils.StoryChat.KIND_COINS else com.app.hihlo.utils.StoryChat.KIND_REPLY,
        gift: com.app.hihlo.ui.chat.SentGift? = null
    ) {
        if (userStoryList.isEmpty()) return
        val rawStory = other.asset_url.trim()
        val storyRef = com.app.hihlo.utils.StoryChat.StoryRef(
            url = if (rawStory.isEmpty() || rawStory.startsWith("http")) rawStory else "https://$rawStory",
            isVideo = other.asset_type != "I",
            kind = kind
        )
        val user = getCurrentUser()
        val toId = user.user_id.toString()
        val toName = user.userDetail.name.ifBlank { user.userDetail.username }
        val toImage = user.userDetail.profile_image ?: ""
        val appContext = applicationContext
        lifecycleScope.launch {
            val result = com.app.hihlo.utils.StoryChat.send(
                appContext, toId, toName, toImage, message,
                messageType = if (coins) com.app.hihlo.enum.MediaType.COIN.name
                    else com.app.hihlo.enum.MediaType.REPLY.name,
                story = storyRef,
                gift = gift
            )
            if (result == com.app.hihlo.utils.StoryChat.Result.FAILED) {
                Toast.makeText(appContext, "Couldn't send. Try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setObserver() {
        viewModel.seenStoryLiveData().observe(this) { res ->
            when (res.status) {
                Status.SUCCESS -> {
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //ProcessDialog.showDialog(this, true)
                }

                Status.ERROR -> {
                    //Log.e("TAG", "Error: ${res.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        isActivityResumed = false
        wasMutedBeforeBackground = player?.volume == 0f
        // Pause everything (video, audio, photo timer, progress bar), not only the player:
        // a photo story's timer used to keep running in the background and start the next
        // video story there, so its sound played with the app closed.
        if (!isPaused) {
            pausedByLifecycle = true
            pauseStory()
            binding.blurBackground.isVisible = false
        }
        player?.pause()
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        com.app.hihlo.utils.VolumeUnmute.onKey(event)
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        super.onStop()
        // Some devices skip straight to stop (or resume a player in between); make sure.
        player?.pause()
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        if (resumeStoryOnReturn || pausedByLifecycle) {
            // Back from the background, or from the share sheet opened by an own-story action.
            resumeStoryOnReturn = false
            pausedByLifecycle = false
            resumeStory()
        }
    }

    override fun onDestroy() {
        captionSheet?.dismiss()
        super.onDestroy()
        releasePlayer()
        handler.removeCallbacksAndMessages(null)
        toastHandler.removeCallbacksAndMessages(null)
        progressHandler.removeCallbacksAndMessages(null)
    }

    override fun finish() {
        if (isClosing) return
        isClosing = true
        // Stop the photo timer, progress bar and video now so nothing fires during the close animation.
        isPaused = true
        handler.removeCallbacksAndMessages(null)
        progressHandler.removeCallbacksAndMessages(null)
        player?.pause()
        val root = binding.root
        if (RTVariable.IS_STATUS_PROFILE_CLICKED) {
            RTVariable.IS_STATUS_VIEWER_FINISHED = true
        }

        val centerX = intent.getIntExtra("start_x", 0).toFloat()
        val centerY = intent.getIntExtra("start_y", 0).toFloat()
        val bubbleW = intent.getIntExtra("start_width", 100).toFloat()
        val bubbleH = intent.getIntExtra("start_height", 100).toFloat()

        root.translationY = 0f
        root.scaleX = 1f
        root.scaleY = 1f
        root.alpha = 1f

        val bubbleLeft = centerX - bubbleW / 2f
        val bubbleTop = centerY - bubbleH / 2f

        val screenW = root.width.toFloat()
        val screenH = root.height.toFloat()
        val targetScaleX = bubbleW / screenW
        val targetScaleY = bubbleH / screenH

        val location = IntArray(2)
        root.getLocationOnScreen(location)
        val viewScreenX = location[0].toFloat()
        val viewScreenY = location[1].toFloat()

        val targetTransX = bubbleLeft - viewScreenX
        val targetTransY = bubbleTop - viewScreenY

        val maxRadius = maxOf(
            hypot(centerX - viewScreenX, centerY - viewScreenY),
            hypot(centerX - (viewScreenX + screenW), centerY - viewScreenY),
            hypot(centerX - viewScreenX, centerY - (viewScreenY + screenH)),
            hypot(centerX - (viewScreenX + screenW), centerY - (viewScreenY + screenH))
        )

        root.pivotX = 0f
        root.pivotY = 0f

        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 100L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { animation ->
                val fraction = animation.animatedFraction

                val currScaleX = 1f + (targetScaleX - 1f) * fraction
                val currScaleY = 1f + (targetScaleY - 1f) * fraction
                val currTransX = targetTransX * fraction
                val currTransY = targetTransY * fraction

                root.scaleX = currScaleX
                root.scaleY = currScaleY
                root.translationX = currTransX
                root.translationY = currTransY

                val localCenterX = (centerX - currTransX - viewScreenX) / currScaleX
                val localCenterY = (centerY - currTransY - viewScreenY) / currScaleY

                val currRadius = maxRadius * (1f - fraction)

                root.outlineProvider = CircleOutlineProvider(
                    localCenterX.toInt(), localCenterY.toInt(), currRadius
                )
                root.clipToOutline = true
                root.invalidateOutline()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    root.clipToOutline = false

                    root.scaleX = 0f
                    root.scaleY = 0f
                    root.translationX = 0f
                    root.translationY = 0f

                    // Now, not when the viewer opened: the screens reload the stories after they were watched.
                    RTVariable.IS_STATUS_VIEWER_ACTIVATED = true
                    super@PlayStatusActivity.finish()
                    overridePendingTransition(0, 0)
                }
            })
            start()
        }
    }
}