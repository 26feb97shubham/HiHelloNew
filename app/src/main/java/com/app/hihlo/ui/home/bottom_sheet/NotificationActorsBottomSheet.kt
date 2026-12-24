package com.app.hihlo.ui.home.bottom_sheet

import com.app.hihlo.utils.uiDensity
import android.app.Dialog
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Actor
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class NotificationActorsBottomSheet : BottomSheetDialogFragment() {

    private var actorsList: MutableList<Actor> = mutableListOf()
    private var titleText: String = "Liked by"
    private var groupKey: String? = null
    private var hasMoreFlag: Boolean = false

    private var onFollowClick: ((Actor, Int) -> Unit)? = null
    private var onProfileClick: ((Actor) -> Unit)? = null
    private var onLoadMore: ((NotificationActorsBottomSheet) -> Unit)? = null
    private var onDismissCb: ((NotificationActorsBottomSheet) -> Unit)? = null

    private lateinit var root: LinearLayout
    private lateinit var recycler: RecyclerView
    private lateinit var initialProgress: ProgressBar
    private lateinit var emptyView: TextView
    private lateinit var loadMoreRow: LinearLayout
    private lateinit var loadMoreProgress: ProgressBar
    private lateinit var adapter: ActorRowAdapter

    companion object {
        private const val ARG_TITLE = "title"
        private const val ARG_ACTORS = "actors"
        private const val ARG_GROUP_KEY = "group_key"
        private const val ARG_HAS_MORE = "has_more"

        private const val COLOR_BG = "#141414"
        private const val COLOR_HANDLE = "#4DFFFFFF"
        private const val COLOR_MUTED = "#8E8E93"
        private const val COLOR_ACCENT = "#3D6BFF"

        fun newInstance(
            title: String,
            actors: ArrayList<Actor>,
            groupKey: String?,
            hasMore: Boolean,
            onFollowClick: (Actor, Int) -> Unit,
            onProfileClick: (Actor) -> Unit,
            onLoadMore: (NotificationActorsBottomSheet) -> Unit,
            onDismiss: (NotificationActorsBottomSheet) -> Unit
        ): NotificationActorsBottomSheet = NotificationActorsBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_TITLE, title)
                putParcelableArrayList(ARG_ACTORS, actors)
                putString(ARG_GROUP_KEY, groupKey)
                putBoolean(ARG_HAS_MORE, hasMore)
            }
            this.onFollowClick = onFollowClick
            this.onProfileClick = onProfileClick
            this.onLoadMore = onLoadMore
            this.onDismissCb = onDismiss
        }
    }

    override fun getTheme(): Int = R.style.BottomSheetDialogTheme

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = arguments ?: return
        titleText = args.getString(ARG_TITLE) ?: "Liked by"
        @Suppress("DEPRECATION")
        actorsList = (args.getParcelableArrayList<Actor>(ARG_ACTORS) ?: arrayListOf()).toMutableList()
        groupKey = args.getString(ARG_GROUP_KEY)
        hasMoreFlag = args.getBoolean(ARG_HAS_MORE, false)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.let { configureBottomSheet(it) }
        }
        return dialog
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        (dialog as? BottomSheetDialog)
            ?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.let { configureBottomSheet(it) }
    }

    private fun configureBottomSheet(bottomSheet: View) {
        bottomSheet.setBackgroundColor(Color.TRANSPARENT)
        bottomSheet.background = null
        val maxHeight = (resources.displayMetrics.heightPixels * 0.75).toInt()
        bottomSheet.layoutParams.height = maxHeight
        val behavior = BottomSheetBehavior.from(bottomSheet)
        behavior.peekHeight = maxHeight
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        behavior.skipCollapsed = true
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(16), dp(12), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(
                    dp(20).toFloat(), dp(20).toFloat(),
                    dp(20).toFloat(), dp(20).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setColor(Color.parseColor(COLOR_BG))
            }
        }

        val handle = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(16)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(2).toFloat()
                setColor(Color.parseColor(COLOR_HANDLE))
            }
        }
        root.addView(handle)

        val titleView = TextView(ctx).apply {
            text = titleText
            setTextColor(Color.WHITE)
            textSize = 21f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(titleView)

        val contentFrame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        recycler = RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            clipToPadding = false
            setPadding(0, 0, 0, dp(8))
            isVisible = false
        }
        adapter = ActorRowAdapter(
            onFollow = { actor, action -> onFollowClick?.invoke(actor, action) },
            onProfile = { actor -> onProfileClick?.invoke(actor) }
        )
        recycler.adapter = adapter
        contentFrame.addView(
            recycler,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        initialProgress = ProgressBar(ctx).apply {
            isVisible = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        contentFrame.addView(initialProgress)

        emptyView = TextView(ctx).apply {
            setTextColor(Color.parseColor(COLOR_MUTED))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isVisible = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        contentFrame.addView(emptyView)

        root.addView(contentFrame)

        loadMoreRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
            visibility = View.GONE
        }
        loadMoreProgress = ProgressBar(ctx).apply {
            isVisible = false
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
        }
        loadMoreRow.addView(loadMoreProgress)
        val loadMoreBtn = TextView(ctx).apply {
            text = "Load more"
            setTextColor(Color.parseColor(COLOR_ACCENT))
            textSize = 15.5f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                loadMoreProgress.isVisible = true
                onLoadMore?.invoke(this@NotificationActorsBottomSheet)
            }
        }
        loadMoreRow.addView(loadMoreBtn)
        root.addView(loadMoreRow)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val navBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = dp(16) + navBar)
            insets
        }

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (actorsList.isNotEmpty()) {
            appendActors(actorsList, hasMoreFlag)
        }
    }

    fun showInitialLoading() {
        if (!::initialProgress.isInitialized) return
        initialProgress.isVisible = true
        recycler.isVisible = false
        emptyView.isVisible = false
        loadMoreRow.visibility = View.GONE
    }

    fun showError(message: String) {
        if (!::initialProgress.isInitialized) return
        initialProgress.isVisible = false
        recycler.isVisible = false
        emptyView.text = message
        emptyView.isVisible = true
        setHasMore(false)
    }

    fun appendActors(newActors: List<Actor>, hasMore: Boolean) {
        if (!::adapter.isInitialized) return

        val byId = actorsList.associateBy { it.id }.toMutableMap()
        newActors.forEach { byId[it.id] = it }
        actorsList = byId.values.toMutableList()

        initialProgress.isVisible = false

        if (actorsList.isEmpty()) {
            recycler.isVisible = false
            emptyView.text = "No users yet"
            emptyView.isVisible = true
            setHasMore(false)
        } else {
            emptyView.isVisible = false
            recycler.isVisible = true
            adapter.submit(actorsList)
            setHasMore(hasMore)
        }
    }

    fun setHasMore(more: Boolean) {
        hasMoreFlag = more
        if (::loadMoreProgress.isInitialized) loadMoreProgress.isVisible = false
        if (::loadMoreRow.isInitialized) loadMoreRow.visibility = if (more) View.VISIBLE else View.GONE
    }

    /** A follow that only became a request (private account): the icon goes back to follow. */
    fun showNotFollowing(actorId: Int?) {
        if (::adapter.isInitialized) adapter.showNotFollowing(actorId)
    }

    fun currentActors(): List<Actor> = actorsList.toList()

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onDismissCb?.invoke(this)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.uiDensity).toInt()
}

class ActorRowAdapter(
    private val onFollow: (Actor, Int) -> Unit,
    private val onProfile: (Actor) -> Unit
) : RecyclerView.Adapter<ActorRowAdapter.VH>() {

    private val items = mutableListOf<Actor>()
    private val followedState = HashMap<Int?, Boolean>()

    fun submit(newList: List<Actor>) {
        items.clear()
        items.addAll(newList)
        notifyDataSetChanged()
    }

    fun showNotFollowing(actorId: Int?) {
        followedState[actorId] = false
        val i = items.indexOfFirst { it.id == actorId }
        if (i >= 0) notifyItemChanged(i)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(ctx, 10), 0, dp(ctx, 10))
        }
        val avatar = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 44))
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(ctx, 12), 0, dp(ctx, 8), 0)
        }
        val name = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            textSize = 15.5f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val username = TextView(ctx).apply {
            setTextColor(Color.parseColor("#8E8E93"))
            textSize = 16f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(ctx, 2), 0, 0)
        }
        textCol.addView(name)
        textCol.addView(username)

        val btn = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 32), dp(ctx, 32))
            setImageResource(R.drawable.ic_follow_user)
            setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4))
        }

        row.addView(avatar)
        row.addView(textCol)
        row.addView(btn)
        return VH(row, avatar, name, username, btn)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val actor = items[position]
        Glide.with(holder.itemView).load(actor.profile_image)
            .circleCrop()
            .placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder)
            .into(holder.avatar)

        holder.name.text = actor.name ?: actor.username ?: "User"
        val uname = actor.username?.trim().orEmpty()
        holder.username.text = when {
            uname.isBlank() -> ""
            uname.startsWith("@") -> uname
            else -> "@$uname"
        }

        val following = followedState[actor.id] ?: (actor.is_follow == 1)
        holder.btn.setImageResource(
            if (following) R.drawable.ic_following_user else R.drawable.ic_follow_user
        )
        holder.btn.setOnClickListener {
            val nowFollowing = followedState[actor.id] ?: (actor.is_follow == 1)
            onFollow(actor, if (nowFollowing) 0 else 1)
            followedState[actor.id] = !nowFollowing
            notifyItemChanged(position)
        }
        holder.itemView.setOnClickListener { onProfile(actor) }
        holder.avatar.setOnClickListener { onProfile(actor) }
    }

    override fun getItemCount() = items.size

    class VH(
        view: View,
        val avatar: ImageView,
        val name: TextView,
        val username: TextView,
        val btn: ImageView
    ) : RecyclerView.ViewHolder(view)

    private fun dp(ctx: android.content.Context, v: Int) =
        (v * ctx.resources.displayMetrics.uiDensity).toInt()
}