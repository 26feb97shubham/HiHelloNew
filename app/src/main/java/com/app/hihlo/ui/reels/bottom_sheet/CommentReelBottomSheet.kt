package com.app.hihlo.ui.reels.bottom_sheet

// Separate updated class for RoundedBottomSheet with pagination support.
// Assumes your AdapterComments has an additional function like:
// fun addItems(newItems: List<Comments>) {
//     val start = this.list.size // Assuming 'list' is the backing list in adapter
//     this.list.addAll(newItems)
//     notifyItemRangeInserted(start, newItems.size)
// }
// If not, add it to your adapter. Replace 'Comments' with the actual type if different.
import com.app.hihlo.utils.uiDensity
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import androidx.activity.OnBackPressedCallback
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.viewModels
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.utils.ProfileTapCover
import com.app.hihlo.databinding.BottomSheetLayoutBinding
import com.app.hihlo.model.delete_comment.DeleteToCommentRequest
import com.app.hihlo.model.get_reel_comments.response.Comment
import com.app.hihlo.model.get_reel_comments.response.Payload
import com.app.hihlo.model.get_reel_comments.response.User
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.post_comments.request.PostCommentsRequest
import com.app.hihlo.model.reply_to_comment.request.ReplyToCommentRequest
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.HomeNew.HomeNewFragmentDirections
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.home.fragment.UserPostListFragmentDirections
import com.app.hihlo.ui.home.view_model.UserPostListViewModel
import com.app.hihlo.ui.reels.adapter.AdapterComments
import com.app.hihlo.ui.reels.fragment.ReelsFragment
import com.app.hihlo.ui.reels.fragment.ReelsFragmentDirections
import com.app.hihlo.ui.reels.view_model.ReelsViewModel
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.showFollowState
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.gson.Gson
import kotlinx.coroutines.launch
import androidx.coordinatorlayout.widget.CoordinatorLayout
import android.util.AttributeSet

/**
 * Custom BottomSheetBehavior that provides seamless native dragging and nested scroll hand-off:
 * 1. The top handle/comments bar drags smoothly up and down with native physics.
 * 2. Swiping up on the comments list expands the sheet from Half to Full.
 * 3. Scrolling comments inside works freely.
 * 4. Swiping down at the first comment collapses/dismisses the sheet.
 */
class CustomBottomSheetBehavior<V : View>(context: Context, attrs: AttributeSet? = null) : BottomSheetBehavior<V>(context, attrs) {
    var allowNestedScroll: Boolean = false

    override fun onStartNestedScroll(
        coordinatorLayout: CoordinatorLayout,
        child: V,
        directTargetChild: View,
        target: View,
        axes: Int,
        type: Int
    ): Boolean {
        if (!allowNestedScroll) return false
        return super.onStartNestedScroll(coordinatorLayout, child, directTargetChild, target, axes, type)
    }

    override fun onNestedPreScroll(
        coordinatorLayout: CoordinatorLayout,
        child: V,
        target: View,
        dx: Int,
        dy: Int,
        consumed: IntArray,
        type: Int
    ) {
        if (!allowNestedScroll) return
        super.onNestedPreScroll(coordinatorLayout, child, target, dx, dy, consumed, type)
    }

    override fun onNestedScroll(
        coordinatorLayout: CoordinatorLayout,
        child: V,
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
        consumed: IntArray
    ) {
        if (!allowNestedScroll) return
        super.onNestedScroll(coordinatorLayout, child, target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, consumed)
    }

    override fun onNestedPreFling(
        coordinatorLayout: CoordinatorLayout,
        child: V,
        target: View,
        velocityX: Float,
        velocityY: Float
    ): Boolean {
        if (!allowNestedScroll) return false
        return super.onNestedPreFling(coordinatorLayout, child, target, velocityX, velocityY)
    }
}

class CommentReelBottomSheet : BottomSheetDialogFragment() {
    private var _binding: BottomSheetLayoutBinding? = null
    private val binding get() = _binding!!
    var onCommentAction: ((PostCommentsRequest) -> Unit)? = null
    var onReplyAction: ((ReplyToCommentRequest) -> Unit)? = null
    var onDeleteAction: ((DeleteToCommentRequest) -> Unit)? = null
    var onLoadMore: ((Int, Int) -> Unit)? = null
    var onDismissListener: (() -> Unit)? = null
    var onDismissCallback: (() -> Unit)? = null
    /** Follow / Following tapped; the screen answers with [showFollowing] once it is so. */
    var onFollowAction: (() -> Unit)? = null
    var onStateChangedCallback: ((state: Int) -> Unit)? = null
    var onSlideCallback: ((slideOffset: Float, sheetTop: Float, sheetHeight: Float) -> Unit)? = null
    var onHeightMeasuredCallback: ((heightPx: Int) -> Unit)? = null
    lateinit var adapter: AdapterComments
    var isReplySelected = false
    var commentId = ""
    private var currentPage = 1
    private val limit = 10
    private var isLoading = false
    private var hasMore = true

    var onBottomSheetDismissed: (() -> Unit)? = null

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onDismissCallback?.invoke()
        onDismissListener?.invoke()
        onBottomSheetDismissed?.invoke()
    }

    override fun getTheme(): Int = R.style.ReelCommentBottomSheetDialogTheme
    private val viewModel2: UserPostListViewModel by viewModels()
    private var behavior: BottomSheetBehavior<FrameLayout>? = null
    private var isExpanding = false
    private var heightChangeRunnable: Runnable? = null
    private var pendingPayload: Payload? = null

    private var currentKeyboardInset = 0
    private var currentNavInset = 0
    var isFullBox = false
    /** The sheet went full only because the keyboard opened: it goes back when it closes. */
    private var grewForKeyboard = false
    /** The keyboard has really been up since the last time it closed. */
    private var keyboardSeenOpen = false
    /** The keyboard is sliding in/out right now (WindowInsetsAnimation running). */
    private var imeAnimating = false
    /** Tapping the box again and again starts the next slide before the last one has ended. */
    private var imeAnimations = 0
    /** This phone gives keyboard animations: the global-layout fallback is then not needed. */
    private var sawImeAnimation = false
    /** The keyboard is sliding DOWN right now (a close animation is running). */
    private var closingIme = false
    /** During that close the sheet's full -> half move follows the keyboard frame by frame. */
    private var closeDrivesSheet = false
    private var closeSheetFrom = 0f
    /** Emoji row folding away with the keyboard: how far (px) it is folded now, and in total. */
    private var emojiCollapsePx = 0f
    private var emojiCollapseTotal = 0
    /** Nav bar room under the comment bar (0 with gesture navigation). */
    private var navOffsetPx = 0
    private fun keyboardOpenThresholdPx(): Int =
        (80f * (_binding?.root?.resources ?: return 0).displayMetrics.uiDensity).toInt()
    private var savedStatusBarHeight = 0
    private var savedHalfSheetHeight = 0
    private var savedFullSheetHeight = 0
    private var savedScreenHeight = 0

    private var sheetAnimator: ValueAnimator? = null
    private var sheetLayoutListener: View.OnLayoutChangeListener? = null

    private fun setSheetLayoutHeight(bs: FrameLayout, b: BottomSheetLayoutBinding, h: Int) {
        if (bs.layoutParams.height == h && b.mainContain.layoutParams.height == h) return
        bs.layoutParams.height = h
        b.mainContain.layoutParams.height = h
        bs.requestLayout()
        b.mainContain.requestLayout()
    }

    /** The finger holds the sheet: it stays laid out at full height and only slides. */
    private fun dragSheetTo(visible: Int) {
        val b = _binding ?: return
        val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet) ?: return
        setSheetLayoutHeight(bs, b, savedFullSheetHeight)
        bs.translationY = (savedFullSheetHeight - visible).toFloat()
        syncBarPosition()
        onSlideCallback?.invoke(0f, (savedScreenHeight - visible).toFloat(), visible.toFloat())
    }

    /** Height of the sheet on screen right now (laid-out height minus any slide). */
    private fun visibleSheetHeight(): Int {
        val laidOut = _binding?.mainContain?.height?.takeIf { it > 0 }
            ?: return if (isFullBox) savedFullSheetHeight else savedHalfSheetHeight
        val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        return (laidOut - (bs?.translationY ?: 0f)).toInt()
    }

    /**
     * Full <-> half (tap on the handle, keyboard open / close).
     * Smooth keyboard, Back press (Ajay 2026-12-12): this used to change the sheet's HEIGHT on
     * every frame for 240 ms (a full re-layout of the sheet and its list per frame) while the
     * keyboard slid at the same time, so closing the keyboard with Back stuttered. Now the
     * sheet is laid out ONCE at full height and only slides with translationY (no layout per
     * frame); going to half it is re-laid out once at the end, when it is already in place.
     * Looks the same: same sizes, same 240 ms, same curve.
     */
    fun toggleSheetSize(expandToFull: Boolean? = null) {
        if (arguments?.getBoolean("is_more_mode", false) == true) return
        val targetFull = expandToFull ?: !isFullBox
        if (targetFull == isFullBox) return
        slideSheet(targetFull)
    }

    /** From wherever the sheet is now to full or half. */
    private fun slideSheet(targetFull: Boolean) {
        isFullBox = targetFull

        val b = _binding ?: return
        val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet) ?: return
        val full = savedFullSheetHeight
        val half = savedHalfSheetHeight
        if (full <= 0 || half <= 0) return

        // What is on screen right now (laid-out height minus any slide in progress).
        val laidOut = b.mainContain.height.takeIf { it > 0 } ?: (if (targetFull) half else full)
        val visibleBefore = (laidOut - bs.translationY).toInt()
        sheetAnimator?.cancel()
        sheetAnimator = null
        val visibleNow = visibleBefore.coerceIn(1, full)
        val delta = (full - half).toFloat()

        setSheetLayoutHeight(bs, b, full)
        val from = (full - visibleNow).toFloat().coerceAtLeast(0f)
        val to = if (targetFull) 0f else delta
        bs.translationY = from
        syncBarPosition()
        if (from == to) {
            if (!targetFull) {
                setSheetLayoutHeight(bs, b, half)
                bs.translationY = 0f
                syncBarPosition()
            }
            return
        }

        var cancelled = false
        sheetAnimator = ValueAnimator.ofFloat(from, to).apply {
            duration = 240
            interpolator = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                bs.translationY = t
                syncBarPosition()
                val visible = full - t
                onSlideCallback?.invoke(0f, savedScreenHeight - visible, visible)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (cancelled) return
                    val bb = _binding ?: return
                    if (!isFullBox) {
                        // Now in place: one layout at half height, slide reset in the same frame.
                        setSheetLayoutHeight(bs, bb, half)
                    }
                    bs.translationY = 0f
                    syncBarPosition()
                }
            })
        }
        sheetAnimator?.start()
    }

    /**
     * Comment bar = keyboard top, always: it follows the keyboard and cancels the sheet's own
     * slide, so it never jumps while the sheet grows / shrinks. Cheap (translationY only).
     */
    private fun syncBarPosition() {
        val b = _binding ?: return
        if (arguments?.getBoolean("is_more_mode", false) == true) return
        val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        // The nav-bar spacer under the bar now stays put (it used to vanish when the keyboard
        // opened and come back on the very last frame of the close = a jump). The keyboard
        // height already includes the nav bar, so only the part above it moves the bar.
        val lift = (currentKeyboardInset - navOffsetPx).coerceAtLeast(0).toFloat()
        val ty = -lift - (bs?.translationY ?: 0f) + emojiCollapsePx
        if (b.bottomLayout.translationY != ty) b.bottomLayout.translationY = ty
        // Emoji row folding away on keyboard close: the bar's top (line + emojis) goes down by
        // emojiCollapsePx while the photo / pill / gift row stays on the keyboard; the part that
        // slides below the pill is clipped. Only translation, no layout per frame.
        val pillTy = -emojiCollapsePx
        if (b.llEditComment.translationY != pillTy) {
            b.llEditComment.translationY = pillTy
            b.userImageCardView.translationY = pillTy
            b.flRightAction.translationY = pillTy
        }
        if (emojiCollapsePx > 0f && b.bottomLayout.width > 0) {
            val keep = (b.bottomLayout.height - emojiCollapsePx.toInt()).coerceAtLeast(0)
            b.bottomLayout.clipBounds = android.graphics.Rect(0, 0, b.bottomLayout.width, keep)
        } else if (b.bottomLayout.clipBounds != null) {
            b.bottomLayout.clipBounds = null
        }
    }

    private fun isGestureNavigation(): Boolean {
        val act = activity
        if (act is HomeActivity) {
            return act.isGestureNavigation()
        }
        val resId = resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
        return resId > 0 && resources.getInteger(resId) == 2
    }

    override fun onStart() {
        super.onStart()
        // Ajay 2026-12-11: never a grey dim behind the comment sheet (posts included).
        val isPost = false
        dialog?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (isPost) {
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0.55f)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0f)
            }
            window.statusBarColor = android.graphics.Color.BLACK
            window.navigationBarColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.nav_bar_glass)
            androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
            window.setBackgroundDrawableResource(android.R.color.transparent)
            val params = window.attributes
            if (isPost) {
                params.dimAmount = 0.55f
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            } else {
                params.dimAmount = 0f
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            }
            window.attributes = params
            blurBehind(window)
        }
        if (!isPost) {
            dialog?.findViewById<View>(com.google.android.material.R.id.touch_outside)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            dialog?.findViewById<View>(com.google.android.material.R.id.coordinator)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            dialog?.findViewById<View>(com.google.android.material.R.id.container)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }

        val isMoreMode = arguments?.getBoolean("is_more_mode", false) ?: false
        val displayMetrics = resources.displayMetrics
        val screenHeight = displayMetrics.heightPixels

        val bottomSheet = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.let { bs ->
            val layoutParams = bs.layoutParams as? CoordinatorLayout.LayoutParams
            val customBeh = CustomBottomSheetBehavior<FrameLayout>(requireContext(), null)
            layoutParams?.behavior = customBeh
            behavior = customBeh
            val beh = customBeh

            // Get status bar height so full-screen sheet never goes beyond the top status/network bar
            val statusBarHeight = ViewCompat.getRootWindowInsets(
                dialog?.window?.decorView ?: bs
            )?.getInsets(WindowInsetsCompat.Type.statusBars())?.top
                ?: run {
                    var sbHeight = 0
                    val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
                    if (resourceId > 0) sbHeight = resources.getDimensionPixelSize(resourceId)
                    sbHeight
                }

            val safeStatusBarHeight = if (statusBarHeight > 0) statusBarHeight else (32f * resources.displayMetrics.uiDensity).toInt()
            val defaultRatio = 0.65f
            val halfSheetHeight = (screenHeight * defaultRatio).toInt()
            val fullSheetHeight = screenHeight - safeStatusBarHeight

            savedScreenHeight = screenHeight
            savedHalfSheetHeight = halfSheetHeight
            savedFullSheetHeight = fullSheetHeight
            savedStatusBarHeight = safeStatusBarHeight

            if (isMoreMode) {
                // In More mode: Wrap content to text length only, never expand to full screen.
                customBeh.allowNestedScroll = true
                bs.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                binding.mainContain.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                binding.nsvCaptionScroll.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                beh.isFitToContents = true
                beh.skipCollapsed = true
                beh.isHideable = true
                beh.isDraggable = false
                beh.state = BottomSheetBehavior.STATE_EXPANDED
            } else {
                // In Comments mode: Set initial height to compact height.
                // allowNestedScroll is false so RecyclerView has 100% full uninhibited scrolling to bottom and top.
                customBeh.allowNestedScroll = false
                isFullBox = arguments?.getBoolean("start_expanded", false) ?: false

                sheetAnimator?.cancel()
                sheetAnimator = null
                bs.translationY = 0f
                val initialHeight = if (isFullBox) fullSheetHeight else halfSheetHeight
                bs.layoutParams.height = initialHeight
                binding.mainContain.layoutParams.height = initialHeight
                beh.maxHeight = fullSheetHeight
                beh.isFitToContents = true
                beh.expandedOffset = safeStatusBarHeight
                beh.skipCollapsed = true
                beh.isHideable = true
                beh.isDraggable = false
                beh.state = BottomSheetBehavior.STATE_EXPANDED
                // Posts: the post's media on top, comments below (Instagram, Ajay 2026-12-09).
                dialog?.let { CommentMediaHeader.attach(it, arguments, halfSheetHeight) }
            }

            bs.background = ColorDrawable(Color.TRANSPARENT)
            bs.setBackgroundColor(Color.TRANSPARENT)
            bs.elevation = 0f
            androidx.core.view.ViewCompat.setElevation(bs, 0f)
            bs.outlineProvider = null
            bs.clipToOutline = false
            binding.mainContain.setBackgroundResource(
                // Same Instagram-like round corners on every comment sheet (Ajay 2026-12-11).
                R.drawable.bg_comment_sheet
            )

            // onStart also runs on every return to the app: one listener only.
            sheetLayoutListener?.let { bs.removeOnLayoutChangeListener(it) }
            sheetLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                updateBottomLayoutPosition()
                if (isMoreMode && v.height > 0) {
                    beh.maxHeight = v.height
                    onHeightMeasuredCallback?.invoke(v.height)
                }
            }
            bs.addOnLayoutChangeListener(sheetLayoutListener)

            bs.post {
                updateBottomLayoutPosition(0f)
                if (isMoreMode && bs.height > 0) {
                    onHeightMeasuredCallback?.invoke(bs.height)
                }
            }

            beh.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onStateChanged(bottomSheet: View, newState: Int) {
                    if (newState == BottomSheetBehavior.STATE_HIDDEN) {
                        dismissAllowingStateLoss()
                    } else {
                        updateBottomLayoutPosition()
                    }
                    if (newState == BottomSheetBehavior.STATE_EXPANDED) {
                        isFullBox = true
                    } else if (newState == BottomSheetBehavior.STATE_HALF_EXPANDED) {
                        isFullBox = false
                    }
                    onStateChangedCallback?.invoke(newState)
                }

                override fun onSlide(bottomSheet: View, slideOffset: Float) {
                    val sheetTop = bottomSheet.top.toFloat()
                    val sheetHeight = (screenHeight - sheetTop).coerceAtLeast(0f)
                    onSlideCallback?.invoke(slideOffset, sheetTop, sheetHeight)
                }
            })
        }
    }

    private fun getSystemNavigationBarHeight(): Int {
        if (isGestureNavigation()) {
            return 0
        }
        val act = activity
        if (act != null) {
            val actInsets = ViewCompat.getRootWindowInsets(act.window.decorView)
            val nav = actInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            if (nav > 0) return nav
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val windowInsets = activity?.window?.decorView?.rootWindowInsets ?: dialog?.window?.decorView?.rootWindowInsets
            val nav = windowInsets?.getInsets(android.view.WindowInsets.Type.navigationBars())?.bottom ?: 0
            if (nav > 0) return nav
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val windowInsets = activity?.window?.decorView?.rootWindowInsets ?: dialog?.window?.decorView?.rootWindowInsets
            val nav = windowInsets?.stableInsetBottom ?: 0
            if (nav > 0) return nav
        }

        val ctx = context ?: return (48f * resources.displayMetrics.uiDensity).toInt()
        val resourceId = ctx.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        if (resourceId > 0) {
            val h = ctx.resources.getDimensionPixelSize(resourceId)
            if (h > 0) return h
        }
        return (48f * resources.displayMetrics.uiDensity).toInt()
    }

    fun updateBottomLayoutPosition(slideOffset: Float? = null) {
        val isMoreMode = arguments?.getBoolean("is_more_mode", false) ?: false
        val b = _binding ?: return
        val navOffset = if (isGestureNavigation()) 0 else {
            if (currentNavInset > 0) currentNavInset else getSystemNavigationBarHeight()
        }

        // Smooth keyboard (Ajay 2026-12-12): this runs on every keyboard frame and on every
        // layout of the sheet. It used to call requestLayout() each time, even with nothing to
        // change, so the sheet's layout listener called it again: a full re-layout of the sheet
        // on every frame while it was open, and many per frame while the keyboard moved. Now it
        // only touches the layout when a value really changes; the bar follows the keyboard with
        // translationY alone (no layout).
        if (isMoreMode) {
            b.bottomLayout.visibility = View.GONE
            setNavSpacer(b, navOffset)
            return
        }
        if (b.bottomLayout.visibility != View.VISIBLE) b.bottomLayout.visibility = View.VISIBLE

        val density = resources.displayMetrics.uiDensity
        val baseVerticalPadding = (6f * density).toInt()
        if (b.bottomLayout.paddingTop != baseVerticalPadding || b.bottomLayout.paddingBottom != baseVerticalPadding) {
            b.bottomLayout.setPadding(
                b.bottomLayout.paddingLeft,
                baseVerticalPadding,
                b.bottomLayout.paddingRight,
                baseVerticalPadding
            )
        }

        navOffsetPx = navOffset
        syncBarPosition()
        setNavSpacer(b, navOffset)
        // The list runs on behind the comment bar (Ajay 2026-12-13), so the bar growing or
        // shrinking (emoji row) never re-sizes the list; its bottom padding keeps the last
        // comment above the bar and the keyboard. That padding is a layout change: set it once
        // the keyboard has settled, not on each frame of its slide.
        if (!imeAnimating) {
            val lift = (currentKeyboardInset - navOffset).coerceAtLeast(0)
            val listPad = b.bottomLayout.height + lift
            if (b.commentsRecycler.paddingBottom != listPad) b.commentsRecycler.setPadding(0, 0, 0, listPad)
        }
    }

    private fun setNavSpacer(b: BottomSheetLayoutBinding, height: Int) {
        val spacer = b.navBarSpacer
        val vis = if (height > 0) View.VISIBLE else View.GONE
        val lp = spacer.layoutParams
        if (lp.height == height && spacer.minimumHeight == height && spacer.visibility == vis) return
        lp.height = height
        spacer.minimumHeight = height
        spacer.visibility = vis
        spacer.layoutParams = lp
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetLayoutBinding.inflate(inflater, container, false)
        return binding.root
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if(RTVariable.IS_FROM_RESUME){
            isLoading = false
        }
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        reopenStillAfterProfile(dialog)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    dismissAllowingStateLoss()
                }
                true
            } else {
                false
            }
        }
        dialog.onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                dismissAllowingStateLoss()
            }
        })
        // Ajay 2026-12-11: never a grey dim behind the comment sheet (posts included).
        val isPost = false
        dialog.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (isPost) {
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0.55f)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0f)
            }
            window.statusBarColor = android.graphics.Color.BLACK
            window.navigationBarColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.nav_bar_glass)
            androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
            window.setBackgroundDrawableResource(android.R.color.transparent)
            val params = window.attributes
            if (isPost) {
                params.dimAmount = 0.55f
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            } else {
                params.dimAmount = 0f
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            }
            window.attributes = params
            blurBehind(window)
        }
        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Comments turned off by the owner (Ajay 2026-12-16 screenshots): DP + a locked
        // "Comments are turned off" pill + gift; nothing can be typed. Set after the normal setup.
        if (commentsOff) view.post { showCommentsTurnedOff() }
        activity?.onBackPressedDispatcher?.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                dismissAllowingStateLoss()
            }
        })
        val payload = arguments?.getParcelable<Payload>("comments")
        val myStory = arguments?.getParcelable<MyStory>("myStory")
        val stories = arguments?.getParcelableArrayList<Story>("stories")

        // Creator & Caption data
        val creatorName = arguments?.getString("creator_name")
        val creatorHandle = arguments?.getString("creator_handle")
        val creatorImage = arguments?.getString("creator_image")
        val creatorLocation = arguments?.getString("creator_location")
        val isVerified = arguments?.getInt("is_verified", 0) ?: 0
        val captionText = arguments?.getString("caption_text")
        val timeAgo = arguments?.getString("time_ago")
        val isFollowing = arguments?.getInt("is_following", 0) ?: 0
        val isMyReel = arguments?.getBoolean("is_my_reel", false) ?: false

        val isMoreMode = arguments?.getBoolean("is_more_mode", false) ?: false

        if (isMoreMode) {
            // Mode: ...More (Creator & Caption only, scrollable, no comments and no comment input bar)
            binding.mainContain.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            binding.nsvCaptionScroll.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            binding.nsvCaptionScroll.visibility = View.VISIBLE
            binding.llCaptionHeader.visibility = View.VISIBLE
            binding.llOwner.visibility = View.GONE
            binding.headerDivider.visibility = View.GONE
            binding.commentsRecycler.visibility = View.GONE
            binding.bottomLayout.visibility = View.GONE
            binding.nsvCaptionScroll.isNestedScrollingEnabled = true
            binding.commentsRecycler.isNestedScrollingEnabled = false

            binding.tvCreatorName.text = creatorName ?: "Creator"
            binding.ivVerifiedBadge.visibility = if (isVerified == 1) View.VISIBLE else View.GONE

            val hasLocation = !creatorLocation.isNullOrBlank()
            val hasTime = !timeAgo.isNullOrBlank()

            if (hasLocation || hasTime) {
                binding.llCreatorLocationTime.visibility = View.VISIBLE
                if (hasLocation) {
                    binding.ivLocationIcon.visibility = View.VISIBLE
                    binding.tvCreatorLocation.visibility = View.VISIBLE
                    binding.tvCreatorLocation.text = creatorLocation
                } else {
                    binding.ivLocationIcon.visibility = View.GONE
                    binding.tvCreatorLocation.visibility = View.GONE
                }

                if (hasTime) {
                    binding.ivTimeIcon.visibility = View.VISIBLE
                    binding.tvCreatorTime.visibility = View.VISIBLE
                    val formattedTime = com.app.hihlo.utils.TimeUtils.getRelativeTime(timeAgo!!)
                    binding.tvCreatorTime.text = formattedTime.ifEmpty { timeAgo }
                } else {
                    binding.ivTimeIcon.visibility = View.GONE
                    binding.tvCreatorTime.visibility = View.GONE
                }
            } else {
                binding.llCreatorLocationTime.visibility = View.GONE
            }

            if (!creatorHandle.isNullOrBlank() && !hasLocation && !hasTime) {
                binding.tvCreatorHandle.visibility = View.VISIBLE
                val cleanHandle = creatorHandle.trim()
                binding.tvCreatorHandle.text = if (cleanHandle.startsWith("@")) cleanHandle else "@$cleanHandle"
            } else {
                binding.tvCreatorHandle.visibility = View.GONE
            }
            binding.tvFullCaption.text = captionText ?: ""
            binding.tvCaptionTimeAgo.visibility = View.GONE
            Glide.with(this)
                .load(creatorImage)
                .placeholder(R.drawable.sample_profile)
                .error(R.drawable.sample_profile)
                .into(binding.ivCreatorAvatar)

            // Ajay (2026-12-09): Follow everywhere: after Follow the button goes away.
            if (!isMyReel && isFollowing != 1) {
                binding.btnFollowCaption.visibility = View.VISIBLE
                binding.btnFollowCaption.text = "Follow"
                binding.btnFollowCaption.strokeColor = ColorStateList.valueOf(Color.WHITE)
                binding.btnFollowCaption.setOnClickListener {
                    onFollowAction?.invoke()
                    binding.btnFollowCaption.visibility = View.GONE
                }
            } else {
                binding.btnFollowCaption.visibility = View.GONE
            }
        } else {
            // Mode: Comments (who posted it, comment list, and add comment bar)
            binding.nsvCaptionScroll.visibility = View.GONE
            binding.llCaptionHeader.visibility = View.GONE
            showOwner()
            binding.commentsRecycler.visibility = View.VISIBLE
            binding.nsvCaptionScroll.isNestedScrollingEnabled = false
            binding.commentsRecycler.isNestedScrollingEnabled = false
        }

        // Tap or swipe on top header bar to toggle/expand/collapse
        // ── Top Header Drag Handle (Comments bar & line) ──────────────────────────
        // Real-time live finger drag: expands and squeezes dynamically with the finger,
        // and smoothly snaps to Full Screen, Half Screen, or Dismiss upon release.
        var dragStartY = 0f
        var dragStartHeight = 0
        var isDragging = false
        var velocityTracker: android.view.VelocityTracker? = null

        val tapSlop = android.view.ViewConfiguration.get(requireContext()).scaledTouchSlop.toFloat()
        // Also on the photo, the name and Follow: a drag there moves the sheet, a tap is theirs.
        val headerTouchListener = View.OnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartY = event.rawY
                    isDragging = false
                    binding.root.parent?.requestDisallowInterceptTouchEvent(true)
                    velocityTracker = android.view.VelocityTracker.obtain()
                    velocityTracker?.addMovement(event)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    val deltaY = dragStartY - event.rawY // positive when dragging UP, negative when dragging DOWN
                    if (!isDragging && Math.abs(deltaY) > if (v.hasOnClickListeners()) tapSlop else 5f) {
                        isDragging = true
                        dragStartY = event.rawY
                        // Taken over where it is, also in the middle of a slide.
                        dragStartHeight = visibleSheetHeight()
                        sheetAnimator?.cancel()
                        sheetAnimator = null
                        binding.root.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (isDragging) {
                        val newHeight = (dragStartHeight + dragStartY - event.rawY).toInt()
                            .coerceIn((savedHalfSheetHeight * 0.35f).toInt(), savedFullSheetHeight)

                        dragSheetTo(newHeight)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    binding.root.parent?.requestDisallowInterceptTouchEvent(false)
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vY = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null

                    if (!isDragging && v.hasOnClickListeners()) {
                        if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                    } else if (!isDragging) {
                        // Simple tap -> Toggle size!
                        toggleSheetSize()
                    } else {
                        val currentHeight = visibleSheetHeight()
                        val midpoint = (savedHalfSheetHeight + savedFullSheetHeight) / 2
                        val dismissThreshold = (savedHalfSheetHeight * 0.70f).toInt()

                        if (currentHeight < dismissThreshold || (vY > 1200f && !isFullBox)) {
                            // Squeezed down or fast fling down -> Dismiss!
                            dismissAllowingStateLoss()
                        } else if (vY < -800f || currentHeight > midpoint) {
                            // Fast fling up or dragged past midpoint -> Expand to Full Screen!
                            slideSheet(true)
                        } else {
                            // Dragged down near half height -> Snap to Half Box!
                            slideSheet(false)
                        }
                    }
                    isDragging = false
                    true
                }
                else -> false
            }
        }
        
        var moreDragStartY = 0f
        var moreIsDragging = false
        var moreVelocityTracker: android.view.VelocityTracker? = null

        val moreHeaderTouchListener = View.OnTouchListener { _, event ->
            val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    moreDragStartY = event.rawY
                    moreIsDragging = false
                    binding.root.parent?.requestDisallowInterceptTouchEvent(true)
                    moreVelocityTracker = android.view.VelocityTracker.obtain()
                    moreVelocityTracker?.addMovement(event)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    moreVelocityTracker?.addMovement(event)
                    val deltaY = event.rawY - moreDragStartY // positive when dragging DOWN, negative when dragging UP
                    if (Math.abs(deltaY) > 8f) {
                        moreIsDragging = true
                        binding.root.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (moreIsDragging) {
                        if (deltaY > 0f) {
                            // Allow dragging DOWN only
                            bs?.translationY = deltaY
                            val baseHeight = _binding?.mainContain?.height ?: (savedScreenHeight * 0.35f).toInt()
                            val currentVisibleHeight = (baseHeight - deltaY).coerceAtLeast(0f)
                            val currentSheetTop = savedScreenHeight - currentVisibleHeight
                            onSlideCallback?.invoke(0f, currentSheetTop, currentVisibleHeight)
                        } else {
                            // Dragging UP is strictly locked at 0
                            bs?.translationY = 0f
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    binding.root.parent?.requestDisallowInterceptTouchEvent(false)
                    moreVelocityTracker?.addMovement(event)
                    moreVelocityTracker?.computeCurrentVelocity(1000)
                    val vY = moreVelocityTracker?.yVelocity ?: 0f
                    val deltaY = event.rawY - moreDragStartY
                    moreVelocityTracker?.recycle()
                    moreVelocityTracker = null

                    if (!moreIsDragging) {
                        // Pure tap on drag line without dragging -> dismiss!
                        dismissAllowingStateLoss()
                    } else {
                        val dismissThreshold = 60f * resources.displayMetrics.uiDensity
                        if (deltaY > dismissThreshold || vY > 700f) {
                            // Dragged down or flung down -> Dismiss!
                            val targetY = (bs?.height?.toFloat() ?: (savedScreenHeight * 0.5f))
                            bs?.animate()
                                ?.translationY(targetY)
                                ?.setDuration(160)
                                ?.withEndAction {
                                    dismissAllowingStateLoss()
                                }
                                ?.start()
                        } else {
                            // Released after dragging UP or minor drag down -> Snap back smoothly to resting position
                            bs?.animate()
                                ?.translationY(0f)
                                ?.setDuration(150)
                                ?.setUpdateListener {
                                    val currentTransY = bs.translationY
                                    val baseHeight = _binding?.mainContain?.height ?: (savedScreenHeight * 0.35f).toInt()
                                    val currentVisibleHeight = (baseHeight - currentTransY).coerceAtLeast(0f)
                                    val currentSheetTop = savedScreenHeight - currentVisibleHeight
                                    onSlideCallback?.invoke(0f, currentSheetTop, currentVisibleHeight)
                                }
                                ?.start()
                        }
                    }
                    moreIsDragging = false
                    true
                }
                else -> false
            }
        }

        if (!isMoreMode) {
            binding.topHeaderContainer.setOnTouchListener(headerTouchListener)
            binding.closeLine.setOnTouchListener(headerTouchListener)
            listOf(binding.ivOwnerPhoto, binding.llOwnerWho, binding.tvOwnerFollow)
                .forEach { it.setOnTouchListener(headerTouchListener) }
        } else {
            binding.topHeaderContainer.setOnTouchListener(moreHeaderTouchListener)
            binding.closeLine.setOnTouchListener(moreHeaderTouchListener)
            binding.closeLine.setOnClickListener {
                dismissAllowingStateLoss()
            }
        }

        // ── Comments Recycler Boundary Gesture Detection ──────────────────────────
        // When user scrolls to the last comment and swipes UP -> Expand to Full Screen!
        // When user scrolls to the first comment and swipes DOWN -> Collapse / Dismiss!
        var rvTouchStartY = 0f
        var rvTouchStartX = 0f

        binding.commentsRecycler.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        rvTouchStartY = e.rawY
                        rvTouchStartX = e.rawX
                    }
                    MotionEvent.ACTION_UP -> {
                        val dy = e.rawY - rvTouchStartY
                        val dx = e.rawX - rvTouchStartX
                        if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > 40f) {
                            if (dy < -40f && !rv.canScrollVertically(1) && !isFullBox) {
                                // Reached last comment & swiped UP -> Expand to Full Screen!
                                toggleSheetSize(true)
                            } else if (dy > 40f && !rv.canScrollVertically(-1)) {
                                // Reached first comment & swiped DOWN -> Collapse or Dismiss!
                                if (isFullBox) {
                                    toggleSheetSize(false)
                                } else {
                                    dismissAllowingStateLoss()
                                }
                            }
                        }
                    }
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {}
            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
        })

        Log.i("TAG", "onViewCreated: " + stories)
        Log.i("TAG", "onViewCreated: " + payload)
        Log.i("TAG", "onViewCreated: BRS " + UserDataManager.get_postCommentShow(requireContext()))
        Log.i("TAG", "onViewCreated: BRPID " + UserDataManager.get_postCommentPid(requireContext()))
        Log.i("TAG", "onViewCreated: BRP " + UserDataManager.get_postCommentPosition(requireContext()))
        val initialComments = pendingPayload?.comments ?: payload?.comments ?: listOf()
        pendingPayload = null
        adapter = AdapterComments(
            initialComments.toMutableList(),
            stories,
            onReplyClick = { replyText, parentCommentId ->
                val request = ReplyToCommentRequest(
                    reply = replyText,
                    commentId = parentCommentId.toString()
                )
                onReplyAction?.invoke(request)
            },
            onDeleteClick = { isReply, parentCommentId, itemId ->
                com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding(
                    requireContext(),
                    "Are you sure you want to delete this comment?",
                    btnYes = "Delete",
                    btnNo = "Cancel",
                    onYes = {
                        if (isReply) {
                            adapter.removeItems(
                                mode = 2,
                                commentPosition = RTVariable.INNER_COMMENT_POSITION,
                                replyPosition = RTVariable.REPLY_POSITION
                            )
                            if (RTVariable.COMMENT_FROM) {
                                getSendDeleteReelsComment(
                                    itemId.toString(),
                                    2,
                                    RTVariable.COMMENT_POSITION,
                                    RTVariable.POST_ID
                                )
                            } else {
                                getSendDeleteComment(
                                    itemId.toString(),
                                    2,
                                    RTVariable.COMMENT_POSITION,
                                    RTVariable.POST_ID
                                )
                            }
                        } else {
                            if (RTVariable.COMMENT_FROM) {
                                getSendDeleteReelsComment(
                                    parentCommentId.toString(),
                                    1,
                                    RTVariable.COMMENT_POSITION,
                                    RTVariable.POST_ID
                                )
                            } else {
                                getSendDeleteComment(
                                    parentCommentId.toString(),
                                    1,
                                    RTVariable.COMMENT_POSITION,
                                    RTVariable.POST_ID
                                )
                            }
                        }
                    },
                    onNo = {
                        adapter.cancelSection()
                    }
                )
            },
            onReplySelected = { commentId ->
                if (commentsOff) {
                    android.widget.Toast.makeText(requireContext(), "Comments are turned off", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    isReplySelected = true
                    this.commentId = commentId.toString()
                    binding.commentReplyEdittext.setHint("Reply to comment...")
                    CommonUtils.openKeyboard(binding.commentReplyEdittext)
                }
            },
            onProfileSelected = { user_id ->
                openUserProfile(user_id)
            },
            onProfileImageSelected = { user_id, view ->
//                val storyPosition = stories?.indexOfFirst { it.user_id == user_id }
//                val bundle = Bundle().apply {
//                    putParcelableArrayList("storyList", ArrayList(stories ?: emptyList()))
//                    putParcelable("myStoryData", myStory)
//                    putInt("position", storyPosition!!)
//                }
//                try {
//                    dismiss()
//                    findNavController().navigate(R.id.secondStoryFragment, bundle)
//                } catch (e: Exception) {
//                    Log.e("HomeFragment", "Navigation failed: ${e.message}", e)
//                    Toast.makeText(requireContext(), "Failed to open story", Toast.LENGTH_SHORT).show()
//                }
                if (RTVariable.statusListGlobal.isEmpty()) {

                }else{
                    //val storyPosition = stories?.indexOfFirst { it.user_id == user_id }
                    val targetUserId = user_id.toString()
                    val location = IntArray(2)
                    view.getLocationOnScreen(location)

                    val intent = Intent(requireContext(), PlayStatusActivity::class.java)

                    // normal data
                    //intent.putExtra("play_position", storyPosition)

                    val json = Gson().toJson(RTVariable.statusListGlobal)
                    intent.putExtra("story_list", json)
                    intent.putExtra("is_play_single", true)
                    intent.putExtra("user_id", targetUserId)

                    // instagram style animation data
                    intent.putExtra("start_x", location[0])
                    intent.putExtra("start_y", location[1])
                    intent.putExtra("start_width", view.width)
                    intent.putExtra("start_height", view.height)

                    startActivity(intent)
                    requireActivity().overridePendingTransition(0, 0)
                }
                // clicked view ki position lo
                //dismiss()
                //findNavController().navigate(HomeNewFragmentDirections.actionHomeNewFragmentToProfileFragment("0", user_id.toString()))
            },
            onMentionClick = { user_name ->
                Log.e("onMentionClick", "onMentionClick>>> "+user_name)
                getUserId(user_name)
            },
            binding.commentsRecycler,
            viewModel2
        )
        hasMore = initialComments.size >= limit
        Glide.with(requireContext()).load(Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.profileImage).placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(binding.userImage)
        binding.commentsRecycler.adapter = adapter
        // Instagram empty state (Ajay, 2026-12-09): "No comments yet / Start the conversation."
        fun syncNoComments() {
            val b = _binding ?: return
            val more = arguments?.getBoolean("is_more_mode", false) == true
            val empty = !more && adapter.itemCount == 0
            // Comments off (Ajay 2026-12-16): none yet = crossed bubble message; some = they stay
            // listed with a small lock pill under the title.
            setVis(b.llNoComments, empty && !commentsOff)
            setVis(b.llCommentsOff, empty && commentsOff)
            setVis(b.llCommentsOffPill, !more && !empty && commentsOff)
        }
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = syncNoComments()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = syncNoComments()
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = syncNoComments()
        })
        syncNoComments()
        // Send sits inside the pill: dim until there is text (like Instagram's Post).
        binding.commentReplyEdittext.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                _binding?.sendButton?.alpha = if (s.isNullOrBlank()) 0.4f else 1f
                // Like the story reply bar (Ajay 2026-12-12): text -> emojis hide and the gift
                // becomes Send; text deleted -> emojis + gift come back. Only on a change, so
                // typing more letters does not touch the views.
                val hasText = !s.isNullOrBlank()
                if (hasText && !typingMode) typingMode = true
                if (hasText != barHasText) syncPlainBar()
            }
        })
        binding.commentsRecycler.isNestedScrollingEnabled = true
        binding.commentsRecycler.clipToPadding = false
        updateBottomLayoutPosition()

        //binding.commentsRecycler.setHasFixedSize(true)
        setupPagination()
        binding.sendButton.setOnClickListener { sendTypedComment(it) }
        binding.ivCommentSend.setOnClickListener { sendTypedComment(it) }
        binding.ivCommentGift.setOnClickListener {
            // You can't gift yourself: on your own post the gift stays visible but only says so.
            if (arguments?.getBoolean("is_my_reel", false) == true) {
                android.widget.Toast.makeText(requireContext(), "You can't send a gift to yourself", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                onGiftAction?.invoke()
            }
        }
        Log.i("TAG", "onViewCreated: PBS " + UserDataManager.get_CommentPosition(binding.root.context))
        if (UserDataManager.isCommentToScroll(binding.root.context)) {
            val position = UserDataManager.get_CommentPosition(binding.root.context)
            UserDataManager.setCommentToScroll(binding.root.context, false)
            val pos = UserDataManager.get_CommentNewPosition(binding.root.context)
            val offSet = UserDataManager.get_CommentNewOffSetPosition(binding.root.context)
            binding.commentsRecycler.post {
                val b = _binding ?: return@post
                val lm = b.commentsRecycler.layoutManager as LinearLayoutManager
                lm.scrollToPositionWithOffset(pos, offSet)
                UserDataManager.postCommentNewPosition(b.root.context, -1)
                UserDataManager.postCommentNewOffSetPosition(b.root.context, 0)
            }
        }
        binding.commentsRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val layoutManager = recyclerView.layoutManager as LinearLayoutManager
                val position = layoutManager.findFirstVisibleItemPosition()
                // Written to the phone once, when the sheet goes (saveListPlace): this used to
                // be two waiting disk writes on every frame of a scroll (Ajay 2026-12-27).
                listPlace = position to (layoutManager.findViewByPosition(position)?.top ?: 0)
            }
        })
        binding.commentReplyEdittext.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) typingMode = true
            syncPlainBar()
            if (hasFocus && !isFullBox) {
                grewForKeyboard = true
                toggleSheetSize(true)
            }
        }

        // Instagram-style comment box: quick emoji row, "Add a comment for <user>..." hint,
        // and when opened from the "Add comment..." bar under a clip, the box is focused
        // with the keyboard up straight away.
        if (arguments?.getBoolean("is_more_mode", false) != true) {
            // Emoji row only while typing (syncPlainBar), on every comment sheet incl. Clips.
            binding.llQuickEmojis.visibility = View.GONE
            // Tap on the box (even when it already has focus but the keyboard was closed):
            // keyboard + Send circle + emoji row straight away.
            binding.commentReplyEdittext.setOnClickListener {
                typingMode = true
                syncPlainBar()
                CommonUtils.openKeyboard(binding.commentReplyEdittext)
            }
            // "+": the app's full emoji sheet (same one as story reactions); a pick goes in the box.
            binding.flEmojiPlus.setOnClickListener { openFullEmojiSheet() }
            for (i in 0 until binding.llQuickEmojis.childCount) {
                val emojiView = binding.llQuickEmojis.getChildAt(i) as? android.widget.TextView ?: continue
                // Emojis in full colour (Ajay 2026-12-12): the theme's grey, semi-transparent
                // text colour was washing them out. Opaque white = normal emoji.
                emojiView.setTextColor(android.graphics.Color.WHITE)
                emojiView.alpha = 1f
                emojiView.setOnClickListener {
                    val edit = binding.commentReplyEdittext
                    val start = edit.selectionStart.coerceAtLeast(0)
                    edit.text?.insert(start, emojiView.text)
                    CommonUtils.openKeyboard(edit)
                }
            }
            val handle = arguments?.getString("creator_handle")?.trim()?.removePrefix("@")
            val isMine = arguments?.getBoolean("is_my_reel", false) == true
            // Own clip / post (Ajay's Instagram screenshot): "Comment as <your username>...".
            val myHandle = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
                ?.payload?.username?.trim()?.removePrefix("@")
            binding.commentReplyEdittext.hint = when {
                // Ajay reference 2026-12-11 (posts and Clips): always "Comment as <your username>...".
                !myHandle.isNullOrBlank() -> "Comment as $myHandle\u2026"
                !isMine && !handle.isNullOrBlank() -> "Add a comment for $handle\u2026"
                isMine && !myHandle.isNullOrBlank() -> "Comment as $myHandle\u2026"
                else -> "Add a comment\u2026"
            }
            keepHintOneLine(binding.commentReplyEdittext)
            syncPlainBar()
            // Before the first frame, so the normal box is never seen first (no jump).
            if (commentsOff) showCommentsTurnedOff()
            if (arguments?.getBoolean("focus_input", false) == true && !commentsOff) {
                binding.commentReplyEdittext.postDelayed({
                    _binding?.let { CommonUtils.openKeyboard(it.commentReplyEdittext) }
                }, 250)
            }
        }

        val applyKeyboardInsets: (Int, Int) -> Unit = applyInsets@{ keyboardOffset, navHeight ->
            // Some of the views below report ime = 0 while the keyboard is still up (their insets
            // were already used). Taking that 0 dropped the bar (and the emoji row) behind the
            // keyboard and left typing mode (Ajay 2026-12-11), so ignore it then.
            if (keyboardOffset == 0 && currentKeyboardInset > 0 && imeVisibleNow()) return@applyInsets
            currentKeyboardInset = keyboardOffset
            if (navHeight > 0) {
                currentNavInset = navHeight
            }
            updateBottomLayoutPosition()
            // The keyboard counts as open only once it is really up (not the first frames of
            // its slide-in, which report 0 and used to send the sheet straight back down).
            if (keyboardOffset > keyboardOpenThresholdPx()) keyboardSeenOpen = true
            // Only while the keyboard is coming UP. Ajay 2026-12-13 (laggy close): the close
            // animation also reports keyboard > 0 on every frame until the end, and right after
            // the sheet started going back to half this line grew it to full again; then at the
            // end it went to half a second time. That up-down fight was the lag.
            if (keyboardOffset > 0 && !isFullBox && !closingIme) {
                grewForKeyboard = true
                toggleSheetSize(true)
            } else if (keyboardOffset == 0 && keyboardSeenOpen && !emojiSheetOpen) {
                // Keyboard closed (Ajay, 2026-12-09 / 2026-12-10, every comment screen: Home
                // posts, carousels, videos, Thoughts, profile posts, Clips): back to where the
                // sheet was before, so the post / clip on top shows again.
                // A single 0 reading also comes while the keyboard is still up (another view's
                // insets, or the sheet resizing), which used to hide the Send circle and the
                // emoji row a moment after they showed (Ajay 2026-12-11). So check again shortly
                // and only close typing mode if the keyboard is really gone.
                confirmKeyboardClosed()
            }
        }

        val targetViews = listOfNotNull(
            dialog?.window?.decorView,
            dialog?.findViewById(com.google.android.material.R.id.container),
            dialog?.findViewById(com.google.android.material.R.id.coordinator),
            dialog?.findViewById(com.google.android.material.R.id.design_bottom_sheet),
            binding.root
        )

        // Smooth keyboard (Ajay 2026-12-12): before, five views each had an insets listener
        // and a global-layout listener also measured the keyboard. Each one moved the bar and
        // re-laid out the sheet, and at the start of the slide they all reported the keyboard's
        // FINAL height, so the bar jumped up, then fell back and climbed with the animation
        // (and the reverse on close). Now only the window's keyboard animation moves the bar,
        // frame by frame; the other sources are ignored while it runs.
        // The other views keep a pass-through listener so their inset handling stays as before.
        val decorView = dialog?.window?.decorView
        for (targetView in targetViews) {
            if (targetView === decorView) continue
            ViewCompat.setOnApplyWindowInsetsListener(targetView) { _, insets -> insets }
        }
        decorView?.let { decor ->
            ViewCompat.setOnApplyWindowInsetsListener(decor) { _, insets ->
                if (!imeAnimating) {
                    val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                    val navHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                    applyKeyboardInsets(imeHeight, navHeight)
                }
                insets
            }

            ViewCompat.setWindowInsetsAnimationCallback(
                decor,
                object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
                    private fun isIme(a: WindowInsetsAnimationCompat) =
                        (a.typeMask and WindowInsetsCompat.Type.ime()) != 0

                    override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                        if (isIme(animation)) {
                            imeAnimations++
                            imeAnimating = true
                            sawImeAnimation = true
                        }
                    }

                    override fun onStart(
                        animation: WindowInsetsAnimationCompat,
                        bounds: WindowInsetsAnimationCompat.BoundsCompat
                    ): WindowInsetsAnimationCompat.BoundsCompat {
                        if (!isIme(animation) || _binding == null) return bounds
                        // Grow / shrink the sheet together with the keyboard, not after it.
                        if (imeVisibleNow()) {
                            if (!isFullBox) {
                                grewForKeyboard = true
                                toggleSheetSize(true)
                            }
                        } else if (keyboardSeenOpen && !emojiSheetOpen) {
                            beginKeyboardClose()
                        }
                        return bounds
                    }

                    override fun onProgress(
                        insets: WindowInsetsCompat,
                        runningAnimations: MutableList<WindowInsetsAnimationCompat>
                    ): WindowInsetsCompat {
                        val ime = runningAnimations.firstOrNull { isIme(it) } ?: return insets
                        val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        val navHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                        // Close: sheet half move + emoji row fold use the keyboard's own
                        // progress and curve, so everything moves as one piece.
                        if (closingIme) stepKeyboardClose(ime.interpolatedFraction)
                        applyKeyboardInsets(imeHeight, navHeight)
                        return insets
                    }

                    override fun onEnd(animation: WindowInsetsAnimationCompat) {
                        if (!isIme(animation)) return
                        imeAnimations = (imeAnimations - 1).coerceAtLeast(0)
                        imeAnimating = imeAnimations > 0
                        if (_binding == null) return
                        // The next slide already runs: it moves the bar from here on.
                        if (imeAnimating) {
                            if (closingIme && imeVisibleNow()) {
                                closingIme = false
                                endKeyboardClose(false)
                            }
                            return
                        }
                        val root = ViewCompat.getRootWindowInsets(decor)
                        val imeHeight = root?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                        val navHeight = root?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
                        if (imeHeight > keyboardOpenThresholdPx()) keyboardSeenOpen = true
                        val wasOpen = keyboardSeenOpen
                        val wasClosing = closingIme
                        closingIme = false
                        applyKeyboardInsets(imeHeight, navHeight)
                        val closed = imeHeight == 0 && !imeVisibleNow()
                        if (wasClosing) {
                            endKeyboardClose(closed && !emojiSheetOpen)
                        } else if (closed && wasOpen && !emojiSheetOpen) {
                            // Closed: leave typing mode now (the 220 ms wait was for the old
                            // multi-listener readings, not needed once the slide has ended).
                            confirmKeyboardClosed(0L)
                        }
                    }
                }
            )
        }

        // Fallback for phones that give no keyboard animation: only when nothing is animating,
        // and only when the reading really changed.
        binding.root.viewTreeObserver.addOnGlobalLayoutListener {
            // Runs on every layout of the window; skip it on phones with keyboard animations
            // (they report everything through the callback above).
            if (imeAnimating || sawImeAnimation || _binding == null) return@addOnGlobalLayoutListener
            val r = android.graphics.Rect()
            binding.root.getWindowVisibleDisplayFrame(r)
            val screenHeight = binding.root.rootView.height
            val keypadHeight = screenHeight - r.bottom
            if (keypadHeight > screenHeight * 0.15) {
                if (currentKeyboardInset != keypadHeight) {
                    applyKeyboardInsets(keypadHeight, currentNavInset)
                }
            } else {
                val ime = ViewCompat.getRootWindowInsets(binding.root)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                if (ime == 0 && currentKeyboardInset > 0) {
                    applyKeyboardInsets(0, currentNavInset)
                }
            }
        }
    }

    /** Comments turned off on this post / clip (owner's switch; read once when the sheet opens). */
    private val commentsOff: Boolean
        get() = arguments?.getBoolean("comments_off") == true

    /**
     * Comments turned off (Ajay screenshots 2026-12-16): the bar keeps the DP and the gift, the
     * input becomes a filled pill with a lock and "Comments are turned off" (no typing, no emoji
     * row, no Send). The empty state names the owner: "<Name> has turned off comments for this
     * post." (Clips say "clip").
     */
    private fun showCommentsTurnedOff() {
        val b = _binding ?: return
        val owner = arguments?.getString("comments_off_owner")?.takeIf { it.isNotBlank() }
            ?: arguments?.getString("creator_name")?.takeIf { it.isNotBlank() }
        val what = arguments?.getString("comments_off_kind") ?: "post"
        b.tvCommentsOffSub.text =
            if (owner != null) "$owner has turned off comments for this $what."
            else "Comments have been turned off for this $what."
        b.commentReplyEdittext.clearFocus()
        b.commentReplyEdittext.isEnabled = false
        setVis(b.commentReplyEdittext, false)
        setVis(b.sendButton, false)
        setVis(b.llQuickEmojis, false)
        setVis(b.ivCommentSend, false)
        setVis(b.flRightAction, true)
        setVis(b.ivCommentGift, true)
        setVis(b.userImageCardView, true)
        setVis(b.ivCommentsOffLock, true)
        setVis(b.tvCommentsOffInput, true)
        b.llEditComment.setBackgroundResource(R.drawable.bg_comments_off_input)
        b.llEditComment.setOnClickListener(null)
        b.llEditComment.isClickable = false
    }

    var onGiftAction: (() -> Unit)? = null

    /** The box is in typing mode: Send circle instead of gift, emoji row above. */
    private var typingMode = false
    /** Last text state the bar was drawn for (gift vs Send, emojis on/off). */
    private var barHasText = false
    /** The full emoji sheet is up (it hides the keyboard on purpose). */
    private var emojiSheetOpen = false
    private var closeCheck: Runnable? = null

    private fun imeVisibleNow(): Boolean {
        val decor = dialog?.window?.decorView ?: return false
        val insets = ViewCompat.getRootWindowInsets(decor) ?: return false
        return insets.isVisible(WindowInsetsCompat.Type.ime()) ||
            insets.getInsets(WindowInsetsCompat.Type.ime()).bottom > keyboardOpenThresholdPx()
    }

    private fun confirmKeyboardClosed(delayMs: Long = 220L) {
        val root = _binding?.root ?: return
        closeCheck?.let { root.removeCallbacks(it) }
        val check = Runnable {
            closeCheck = null
            if (_binding == null || emojiSheetOpen || imeVisibleNow()) return@Runnable
            keyboardSeenOpen = false
            typingMode = false
            _binding?.commentReplyEdittext?.clearFocus()
            syncPlainBar()
            if (grewForKeyboard) {
                grewForKeyboard = false
                if (isFullBox) toggleSheetSize(false)
            }
        }
        closeCheck = check
        root.postDelayed(check, delayMs)
    }

    /**
     * Keyboard starts sliding down (Ajay 2026-12-13: "lag karke band hota hai"). Before, the
     * sheet's half move ran on its own 240 ms timer, was then undone by the next keyboard frame
     * (see applyKeyboardInsets), and the emoji row, nav spacer and list padding all changed on
     * the last frame or 1 message later. Now everything is set up here and then follows the
     * keyboard's own progress in stepKeyboardClose(); layout changes wait for endKeyboardClose().
     */
    private fun beginKeyboardClose() {
        val b = _binding ?: return
        closingIme = true
        closeCheck?.let { b.root.removeCallbacks(it) }
        closeCheck = null
        // Sheet back to half together with the keyboard (only if it grew for the keyboard).
        val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        closeDrivesSheet = false
        if (grewForKeyboard && isFullBox && bs != null && savedFullSheetHeight > 0 && savedHalfSheetHeight > 0) {
            sheetAnimator?.cancel()
            sheetAnimator = null
            setSheetLayoutHeight(bs, b, savedFullSheetHeight)
            closeSheetFrom = bs.translationY
            grewForKeyboard = false
            isFullBox = false
            closeDrivesSheet = true
        }
        // The emoji row goes away when the box is empty: fold it with the keyboard.
        val row = b.llQuickEmojis
        emojiCollapseTotal = if (row.visibility == View.VISIBLE && b.commentReplyEdittext.text.isNullOrBlank()) {
            val lp = row.layoutParams as? ViewGroup.MarginLayoutParams
            row.height + (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
        } else 0
        emojiCollapsePx = 0f
    }

    private fun stepKeyboardClose(fraction: Float) {
        val b = _binding ?: return
        val f = fraction.coerceIn(0f, 1f)
        if (closeDrivesSheet) {
            val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            if (bs != null) {
                val delta = (savedFullSheetHeight - savedHalfSheetHeight).toFloat()
                val t = closeSheetFrom + (delta - closeSheetFrom) * f
                bs.translationY = t
                val visible = savedFullSheetHeight - t
                onSlideCallback?.invoke(0f, savedScreenHeight - visible, visible)
            }
        }
        if (emojiCollapseTotal > 0) {
            emojiCollapsePx = emojiCollapseTotal * f
            // Fade out in the first part of the slide so it is gone before it reaches the pill.
            b.llQuickEmojis.alpha = (1f - f * 1.8f).coerceIn(0f, 1f)
        }
        syncBarPosition()
    }

    /** Keyboard slide over: one layout pass at the final state, in the same frame. */
    private fun endKeyboardClose(closed: Boolean) {
        val b = _binding ?: return
        val bs = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        closeCheck?.let { b.root.removeCallbacks(it) }
        closeCheck = null
        emojiCollapsePx = 0f
        emojiCollapseTotal = 0
        b.llQuickEmojis.alpha = 1f
        if (closed) {
            keyboardSeenOpen = false
            typingMode = false
            b.commentReplyEdittext.clearFocus()
            syncPlainBar()
            if (closeDrivesSheet && bs != null) {
                setSheetLayoutHeight(bs, b, savedHalfSheetHeight)
                bs.translationY = 0f
                onSlideCallback?.invoke(0f, (savedScreenHeight - savedHalfSheetHeight).toFloat(), savedHalfSheetHeight.toFloat())
            }
        } else if (closeDrivesSheet && bs != null) {
            // The keyboard came back up before it finished closing: full again, from here.
            grewForKeyboard = true
            slideSheet(true)
        }
        closeDrivesSheet = false
        updateBottomLayoutPosition()
    }

    private fun openFullEmojiSheet() {
        val act = activity ?: return
        val edit = _binding?.commentReplyEdittext ?: return
        emojiSheetOpen = true
        typingMode = true
        syncPlainBar()
        com.app.hihlo.ui.HomeNew.activity.StoryReactions.showSheet(
            act,
            onPick = { emoji ->
                val e = _binding?.commentReplyEdittext
                if (e != null) {
                    val start = e.selectionStart.coerceAtLeast(0)
                    e.text?.insert(start, emoji)
                }
            },
            onDismiss = {
                emojiSheetOpen = false
                _binding?.commentReplyEdittext?.let { e ->
                    e.requestFocus()
                    CommonUtils.openKeyboard(e)
                }
            }
        )
        (act.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.hideSoftInputFromWindow(edit.windowToken, 0)
    }

    /** Home / Thought / profile / search posts: the plain sheet (not Clips, not the "more" caption). */
    private fun isPlainSheet(): Boolean =
        arguments?.getBoolean("is_post", false) == true &&
            arguments?.getBoolean("is_more_mode", false) != true

    /**
     * Comment box, same three states as the story reply bar (Ajay 2026-12-12):
     *  - idle (box not tapped): gift on the right of the pill, no emoji row;
     *  - box tapped, still empty: emoji row above + gift still there;
     *  - any text: emoji row hides and the gift becomes the white round Send.
     * Deleting all the text goes back to the second state (emojis + gift).
     */
    private fun syncPlainBar() {
        val b = _binding ?: return
        if (arguments?.getBoolean("is_more_mode", false) == true) return
        if (commentsOff) return
        // Same bar on posts and Clips (Ajay 2026-12-11).
        val hasText = !b.commentReplyEdittext.text.isNullOrBlank()
        barHasText = hasText
        val active = typingMode || b.commentReplyEdittext.hasFocus() || hasText
        b.sendButton.visibility = View.GONE
        // Ajay 2026-12-13: gift always shows with an empty box on EVERY comment sheet (Thought,
        // Clip, Post, own posts too); it only turns into Send while there is text.
        setVis(b.flRightAction, true)
        setVis(b.ivCommentGift, !hasText)
        setVis(b.ivCommentSend, hasText)
        // Ajay 2026-12-13 (his typing screenshot): with text the photo hides and the box runs
        // from the left edge (goneMarginStart 11sdp); clearing the text brings the photo back.
        setVis(b.userImageCardView, !hasText)
        setVis(b.llQuickEmojis, active && !hasText)
    }

    /** Only touch a view when its visibility really changes (no extra layout passes). */
    private fun setVis(v: View, show: Boolean) {
        val want = if (show) View.VISIBLE else View.GONE
        if (v.visibility != want) v.visibility = want
    }

    private fun sendTypedComment(button: View) {
        val b = _binding ?: return
        val message = b.commentReplyEdittext.text.toString()
        if (message.isBlank()) return
        button.isEnabled = false
        if (isReplySelected) {
            isReplySelected = false
            val fullComment = RTVariable.REPLY_COMBINED_IMAGE_USERNAME + message
            b.commentReplyEdittext.setText("")
            val request = ReplyToCommentRequest(reply = fullComment, commentId)
            onReplyAction?.invoke(request)
        } else {
            b.commentReplyEdittext.setText("")
            hitPostCommentApi(message)
        }
        CommonUtils.hideEdittextKeyboard(b.commentReplyEdittext)
        button.postDelayed({ button.isEnabled = true }, 1000)
    }

    private fun isRecyclerViewAtTop(recyclerView: RecyclerView): Boolean {
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return false
        val firstVisiblePosition = layoutManager.findFirstVisibleItemPosition()
        val firstVisibleView = layoutManager.findViewByPosition(firstVisiblePosition)
        return firstVisiblePosition == 0 && (firstVisibleView?.top ?: 0) >= 0
    }

    private fun isRecyclerViewAtBottom(recyclerView: RecyclerView): Boolean {
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return false
        val lastVisiblePosition = layoutManager.findLastVisibleItemPosition()
        val lastVisibleView = layoutManager.findViewByPosition(lastVisiblePosition)
        val itemCount = layoutManager.itemCount
        return lastVisiblePosition == itemCount - 1 &&
            (lastVisibleView?.bottom ?: 0) <= recyclerView.height
    }

    private fun setupPagination() {
        binding.commentsRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return

                val visibleItemCount = layoutManager.childCount
                val totalItemCount = layoutManager.itemCount
                val firstVisibleItemPosition = layoutManager.findFirstVisibleItemPosition()
                if (!isLoading && hasMore &&
                    (firstVisibleItemPosition + visibleItemCount) >= totalItemCount - 2) {
                    loadMore()
                }
            }
        })
    }

    private fun hitPostReplyApi(commentId: Int, replyText: String) {
        if (replyText.isNotEmpty()) {
            val request = ReplyToCommentRequest(
                reply = replyText,
                commentId = commentId.toString()
            )
            onReplyAction?.invoke(request)
        } else {
            Toast.makeText(requireContext(), "Please enter something!", Toast.LENGTH_SHORT).show()
        }
    }

    fun saveScroll() {
        val lm = binding.commentsRecycler.layoutManager as LinearLayoutManager
        var scrollPosition = lm.findFirstVisibleItemPosition()
        var scrollOffset = lm.findViewByPosition(scrollPosition)?.top ?: 0
        UserDataManager.postCommentYPosition(requireContext(), scrollOffset)
    }

    private fun loadMore() {
        if (isLoading) return  // ✅ prevent duplicate calls
        isLoading = true
        currentPage++
        onLoadMore?.invoke(currentPage, limit)
    }

    private fun getSelectedReply(replyText: String, commentId: Int) {
        if (replyText.isEmpty()) {
            Toast.makeText(requireContext(), "Please enter something!", Toast.LENGTH_SHORT).show()
        } else {
            var request = ReplyToCommentRequest(reply = replyText, commentId.toString())
            onReplyAction?.invoke(request)
        }
    }

    private fun getSelectedDelete(replyText: String, commentId: Int) {
        if (replyText.isEmpty()) {
            Toast.makeText(requireContext(), "Please enter something!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(requireContext(), "Please enter something!", Toast.LENGTH_SHORT).show()
            //var request = ReplyToCommentRequest(reply = replyText, commentId.toString())
            //onReplyAction?.invoke(request)
        }
    }

    private fun hitPostCommentApi(message: String) {
        var request = PostCommentsRequest(comment = message)
        onCommentAction?.invoke(request)
    }

    /** Photo, name, full upload date and time, and Follow / Following (Ajay 2026-12-28). */
    private fun showOwner() {
        val owner = arguments ?: return
        val id = owner.getInt("creator_id")
        Glide.with(this).load(owner.getString("creator_image"))
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .into(binding.ivOwnerPhoto)
        binding.tvOwnerName.text = owner.getString("creator_name")
        binding.ivOwnerTick.isVisible = owner.getInt("is_verified") == 1
        val date = com.app.hihlo.utils.TimeUtils.fullDateTime(owner.getString("time_ago"))
        binding.tvOwnerDate.text = date
        binding.llOwnerDate.isVisible = date.isNotEmpty()
        if (id > 0) {
            val open = View.OnClickListener { openUserProfile(id) }
            binding.ivOwnerPhoto.setOnClickListener(open)
            binding.llOwnerWho.setOnClickListener(open)
        }

        binding.tvOwnerFollow.setOnClickListener { onFollowAction?.invoke() }
        when {
            onFollowAction == null || id <= 0 || owner.getBoolean("is_my_reel") -> binding.tvOwnerFollow.isVisible = false
            owner.getBoolean("follow_unknown") -> {
                // Keeps its place, so nothing moves when the answer comes.
                binding.tvOwnerFollow.isInvisible = true
                askFollowing(id)
            }
            else -> showFollowing(owner.getInt("is_following") == 1)
        }
    }

    fun showFollowing(following: Boolean) {
        arguments?.putInt("is_following", if (following) 1 else 0)
        arguments?.putBoolean("follow_unknown", false)
        val pill = _binding?.tvOwnerFollow ?: return
        pill.showFollowState(following)
        pill.setBackgroundResource(if (following) R.drawable.bg_comment_following_pill else R.drawable.bg_follow_pill)
        pill.isVisible = true
    }

    /** Some lists don't say whether I follow the owner: no pill until the server has told it. */
    private fun askFollowing(userId: Int) {
        val token = com.app.hihlo.utils.PrivateAccount.token(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val user = com.app.hihlo.network_call.RetrofitBuilder.apiService
                    .getOtherUserProfile(token, userId.toString(), page = "1", limit = "1").payload.userDetails
                showFollowing(user.is_following == 1)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("TAG", "follow state not loaded: ${e.message}")
            }
        }
    }

    fun updateComments(payload: Payload) {
        val isMoreMode = arguments?.getBoolean("is_more_mode", false) ?: false
        if (isMoreMode) return
        val b = _binding
        if (::adapter.isInitialized && b != null) {
            // Only the list (Ajay 2026-12-27): this answer comes while the next comment is
            // already being typed, and it used to empty the box and pull the keyboard down.
            // The keyboard now goes when Send is pressed (sendTypedComment).
            adapter.updateList(payload.comments)
            currentPage = 1
            hasMore = payload.comments.size >= limit
            if (payload.comments.isNotEmpty()) {
                b.commentsRecycler.scrollToPosition(0)
            }
        } else {
            pendingPayload = payload
        }
    }

    fun appendComments(newComments: List<Comment>) {
        val b = _binding
        if (b == null || !::adapter.isInitialized) return
        if (newComments.size < limit) {
            hasMore = false
        }

        adapter.addItems(newComments)

        // ✅ IMPORTANT FIX
        isLoading = false

        // ✅ Also trigger next load if still not filled screen
        b.commentsRecycler.post {
            checkPaginationAfterExpand()
            updateBottomLayoutPosition()
        }
    }

    private fun checkPaginationAfterExpand() {
        val recyclerView = _binding?.commentsRecycler ?: return
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return

        val visibleItemCount = layoutManager.childCount
        val totalItemCount = layoutManager.itemCount
        val firstVisibleItemPosition = layoutManager.findFirstVisibleItemPosition()

        val isAtBottom = (firstVisibleItemPosition + visibleItemCount) >= totalItemCount
        val isListShort = totalItemCount <= visibleItemCount

        if (!isLoading && hasMore && (isAtBottom || isListShort)) {
            loadMore()
        }
    }

    /** First comment on screen and its top; null until the list has moved. */
    private var listPlace: Pair<Int, Int>? = null

    private fun saveListPlace() {
        val (position, top) = listPlace ?: return
        val ctx = context ?: return
        listPlace = null
        UserDataManager.postCommentNewPosition(ctx, position)
        UserDataManager.postCommentNewOffSetPosition(ctx, top)
    }

    override fun onStop() {
        saveListPlace()
        super.onStop()
    }

    override fun onDestroyView() {
        saveListPlace()
        sheetAnimator?.cancel()
        sheetAnimator = null
        _binding?.root?.let { r -> closeCheck?.let { r.removeCallbacks(it) } }
        closeCheck = null
        super.onDestroyView()
        _binding = null
    }

    fun Context.dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.uiDensity).toInt()

    private fun Float.toPx(context: Context): Float {
        return this * context.resources.displayMetrics.uiDensity
    }

    /**
     * Opens a user's profile from the sheet, the same way on every screen (Home, Clips,
     * profile/search post list). Used by name/avatar taps and by blue @mention taps.
     */
    private fun openUserProfile(userId: Int) {
        if (userId <= 0) return
        val nav = try { findNavController() } catch (e: Exception) {
            Log.e("onMentionClick", "no NavController", e); return
        }
        // Ajay 2026-12-12: after Back from the profile the sheet must be there, still, exactly
        // as it was (no slide-up). The screen re-opens it on resume (postCommentIsShow); mark
        // that re-open as "still" and keep the list position and the full/half size.
        context?.let { ctx ->
            UserDataManager.postCommentIsShow(ctx, true)
            UserDataManager.setCommentToScroll(ctx, true)
        }
        if (leavingForProfile) return
        leavingForProfile = true
        RTVariable.COMMENT_REOPEN_STILL = true
        RTVariable.COMMENT_REOPEN_FULL = isFullBox && !grewForKeyboard
        RTVariable.COMMENT_LEAVING_FOR_PROFILE = true
        // Leave without the slide-down too: the profile simply replaces the screen.
        //
        // Ajay 2026-12-13 (bug #8, screen recording): the sheet vanished first and the bare,
        // dimmed page showed for ~170 ms while the profile was built (2nd time the sheet even
        // slid away over the profile), and on Back the profile stayed ~200 ms with the bar on
        // Home, then the bare page, then the sheet without blur. Now a still picture of the
        // screen as it is covers every window change (utils/ProfileTapCover): picture up ->
        // sheet window emptied (no dim / blur / animation) -> profile opens -> picture goes in
        // the frame the profile is drawn. Back shows the same picture until the sheet is back.
        val dlg = dialog
        val act = activity
        val originId = nav.currentDestination?.id ?: 0
        var done = false
        val go = Runnable {
            if (done) return@Runnable
            done = true
            navigateToProfile(nav, userId)
            if (ProfileTapCover.hasPicture) ProfileTapCover.onProfileOpening(nav, originId)
        }
        val decor = dlg?.window?.decorView
        if (act == null || dlg == null || decor == null || !decor.isAttachedToWindow) {
            go.run()
            return
        }
        ProfileTapCover.captureAndShow(act, dlg.window, arguments?.getBoolean("is_post", false) == true) { ok ->
            if (done) {
                // The safety net already opened the profile: drop the late picture.
                ProfileTapCover.clearAll()
            } else if (!ok) {
                // No picture possible: old way (no window animation, wait one sheet frame, open).
                dlg.window?.setWindowAnimations(R.style.Animation_NoAnimation)
                decor.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnPreDrawListener(this)
                        decor.post(go)
                        return true
                    }
                })
                decor.invalidate()
            } else {
                ProfileTapCover.emptySheetWindow(dlg, R.style.Animation_NoAnimation) { go.run() }
            }
        }
        // Safety net: never leave the tap doing nothing.
        decor.postDelayed(go, 450)
    }

    /** Set once a profile is opening from this sheet, so a double tap opens it once. */
    private var leavingForProfile = false

    private fun navigateToProfile(nav: androidx.navigation.NavController, userId: Int) {
        // Open the profile first and take the sheet away right after (the navigation's own
        // fragment change runs first), so the sheet does not vanish before the profile is there.
        try {
            when (RTVariable.bottom_page) {
                0 -> nav.navigate(HomeNewFragmentDirections.actionHomeNewFragmentToProfileFragment("0", userId.toString()))
                2 -> nav.navigate(R.id.profileFragment, android.os.Bundle().apply {
                    putString("isMyProfile", "0")
                    putString("userId", userId.toString())
                    putString("from", "reels")
                })
                else -> nav.navigate(UserPostListFragmentDirections.actionUserPostListFragmentToProfileFragment("0", userId.toString()))
            }
        } catch (e: Exception) {
            // The screen-specific action is not on the current destination: open the profile directly.
            Log.e("onMentionClick", "action failed, fallback", e)
            try {
                nav.navigate(R.id.profileFragment, android.os.Bundle().apply {
                    putString("isMyProfile", "0")
                    putString("userId", userId.toString())
                })
            } catch (e2: Exception) {
                Log.e("onMentionClick", "profile navigation failed", e2)
            }
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (isAdded) dismissAllowingStateLoss()
        }
    }

    /**
     * Back from a profile opened from this sheet: show the sheet again with no enter slide, at
     * the size it had (list position is restored by the CommentToScroll logic). The normal
     * slide animation is put back right after, so closing the sheet still slides down.
     */
    private fun reopenStillAfterProfile(dialog: Dialog) {
        RTVariable.COMMENT_LEAVING_FOR_PROFILE = false
        if (!RTVariable.COMMENT_REOPEN_STILL) return
        RTVariable.COMMENT_REOPEN_STILL = false
        if (RTVariable.COMMENT_REOPEN_FULL) arguments?.putBoolean("start_expanded", true)
        RTVariable.COMMENT_REOPEN_FULL = false
        val window = dialog.window ?: return
        window.setWindowAnimations(R.style.Animation_NoAnimation)
        // The still picture shown since Back goes away once this sheet is drawn (bug #8).
        ProfileTapCover.releaseWhenSheetDrawn(dialog)
        window.decorView.postDelayed({
            if (dialog.isShowing) {
                window.setWindowAnimations(com.google.android.material.R.style.Animation_MaterialComponents_BottomSheetDialog)
            }
        }, 600)
    }

    /** The id of a user already shown in this sheet (comment or reply author), by username. */
    private fun findLoadedUserId(userName: String): Int? {
        if (!::adapter.isInitialized) return null
        for (c in adapter.comments) {
            if (c.user?.username?.removePrefix("@").equals(userName, ignoreCase = true)) return c.user?.id
            c.replies?.forEach { r ->
                if (r.user?.username?.removePrefix("@").equals(userName, ignoreCase = true)) return r.user?.id
            }
        }
        return null
    }

    // Blue @mention tap (reply mention or a typed @handle): open that user's profile.
    // Before: always used the Home-only nav action (silently failed on Clips / profile posts)
    // and swallowed every error, so the tap did nothing.
    private fun getUserId(user_name: String){
        val name = user_name.trim().removePrefix("@")
        if (name.isEmpty()) return
        findLoadedUserId(name)?.let { openUserProfile(it); return }
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getUserIdByUserName(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        ctx,
                        LOGIN_DATA
                    )?.payload?.authToken,
                    user_name = name
                )
                if (response.status == 1 && response.code == 200) {
                    openUserProfile(response.payload.user_id)
                } else {
                    Toast.makeText(ctx, response.message ?: "User not found", Toast.LENGTH_SHORT).show()
                }
            }catch (e: Exception) {
                Log.e("onMentionClick", "get-userid-by-username failed", e)
                Toast.makeText(ctx, "Couldn't open profile", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun getSendDeleteComment(comment_id: String, mode: Int, position: Int, post_id: String){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.deletePostComment(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    commentId = comment_id,
                    mode = mode.toString(),
                    post_id = post_id
                )
                if (response.status == 1 && response.code == 200) {
                    Toast.makeText(
                        requireContext(),
                        "Comment deleted successfully",
                        Toast.LENGTH_SHORT
                    ).show()
                    val comment_count = response.payload.comment_count
                    RTVariable.COMMENT_COUNT = comment_count
                    Log.e("COMMENT_COUNT", "COMMENT_COUNT ${comment_count}")
                    viewModel2.hitGetReelCommentsApi("Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, RTVariable.POST_ID, "1", "10")
                    adapter.removeItems(mode, position)
//                    if (mode == 2) {
//                        adapter.adapter.removeItems(position)
//                        adapter.adapter.notifyDataSetChanged()
//                    }
                    RTVariable.COMMENT_DELETED = true
                } else {
                    Toast.makeText(requireContext(), response.message ?: "Failed", Toast.LENGTH_SHORT).show()
                }
            }catch (e: Exception) {
            }
        }
    }

    private fun getSendDeleteReelsComment(comment_id: String, mode: Int, position: Int, post_id: String){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.deleteReelsComment(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    commentId = comment_id,
                    mode = mode.toString(),
                    post_id = post_id
                )
                if (response.status == 1 && response.code == 200) {
                    Toast.makeText(
                        requireContext(),
                        "Comment deleted successfully",
                        Toast.LENGTH_SHORT
                    ).show()
                    val comment_count = response.payload.comment_count
                    RTVariable.COMMENT_COUNT = comment_count
                    Log.e("COMMENT_COUNT", "COMMENT_COUNT ${comment_count} POS: ${position}")

                    adapter.removeItems(mode, position)
                    RTVariable.COMMENT_DELETED = true
                    //viewModel3.hitGetReelsApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, RTVariable.REELS_CURRENT_PAGE.toString(), "6")
//                    if (mode == 2) {
//                        adapter.adapter.removeItems(position)
//                        adapter.adapter.notifyDataSetChanged()
//                    }

                } else {
                    Toast.makeText(requireContext(), response.message ?: "Failed", Toast.LENGTH_SHORT).show()
                }
            }catch (e: Exception) {
            }
        }
    }

    /**
     * Hint always on ONE line (Ajay 2026-12-11): while the box is empty it does not wrap.
     * Ajay 2026-12-13: the box must keep its one-line height when tapped / focused / typed in,
     * and grow only once the text really wraps to a 2nd line (Instagram). While the text is one
     * line the EditText has a fixed height = the pill's one-line height, so nothing (focus,
     * cursor, hint, an emoji's taller font) can make it taller. From 2 lines it wraps (max 4).
     */
    private fun keepHintOneLine(et: android.widget.EditText) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            // An emoji must not make the line taller than plain text.
            et.isFallbackLineSpacing = false
        }
        val pill = et.parent as? View
        fun lockHeight() {
            val oneLine = (pill?.minimumHeight ?: 0)
            if (oneLine <= 0) return
            val lines = if (et.layout != null) et.lineCount else 1
            val want = if (et.text.isNullOrEmpty() || lines <= 1) oneLine else ViewGroup.LayoutParams.WRAP_CONTENT
            val lp = et.layoutParams ?: return
            if (lp.height != want) {
                lp.height = want
                et.layoutParams = lp
            }
        }
        fun apply() {
            val empty = et.text.isNullOrEmpty()
            et.setHorizontallyScrolling(empty)
            et.maxLines = if (empty) 1 else 4
        }
        apply()
        lockHeight()
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val wasEmpty = et.maxLines == 1
                if (wasEmpty != s.isNullOrEmpty()) apply()
                lockHeight()
                // Line count is final after the next layout (wrap on width).
                et.post { lockHeight() }
            }
        })
        et.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> lockHeight() }
    }

    /** Light blur of the screen behind the sheet (Ajay 2026-12-11). Android 12+ only. */
    private fun blurBehind(window: android.view.Window) {
        // Dark overlay behind the sheet on every phone (Ajay 2026-12-12), plus a real blur
        // on Android 12+.
        // Clips keep the live video above the sheet clear, so only posts get it.
        if (arguments?.getBoolean("is_post", false) != true) return
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.45f)
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val p = window.attributes
            p.blurBehindRadius = (10 * resources.displayMetrics.density).toInt()
            window.attributes = p
        } catch (_: Exception) { }
    }
}