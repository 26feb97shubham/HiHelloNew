package com.app.hihlo.ui.home.adapter

import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterNotificationBinding
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Payload
import com.app.hihlo.utils.GiftCatalog
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.TimeUtils
import com.bumptech.glide.Glide
import java.util.Calendar

/**
 * One Notifications tab (Ajay screenshots 2026-12-16): Today / Yesterday / Earlier sections,
 * rows straight on the black page (no card), DP with the type badge cut into its corner (two stacked DPs for
 * "X and N others"), Following pill / post picture / gift tile on the right, yellow coins line
 * on gift rows. Long-press starts select mode ([SelectHost]); then a tap selects.
 */
class AdapterNotification(
    private val onRowClick: (Payload) -> Unit,
    private val onFollowClick: (Payload, Int) -> Unit,
    /** Accept (true) / Delete (false) on a waiting follow request. */
    private val onRequestAnswer: (Payload, Boolean) -> Unit,
    private val onProfileClick: (Int?) -> Unit,
    private val onOthersClick: (Payload) -> Unit,
    private val host: SelectHost
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    /** Select mode lives in the fragment (shared by all tabs). */
    interface SelectHost {
        val selectMode: Boolean
        fun isSelected(item: Payload): Boolean
        fun onLongPress(item: Payload)
        fun onToggle(item: Payload)
        /** "Select all" on this tab: selects every row of [items], or clears them if all are. */
        fun onSelectAll(items: List<Payload>)
    }

    private sealed class Row {
        abstract val key: String
        data class Header(val title: String, val first: Boolean) : Row() { override val key get() = "h_$title" }
        data class Item(val item: Payload) : Row() { override val key get() = item.rowKey }
    }

    private val rows = mutableListOf<Row>()
    private val items = mutableListOf<Payload>()

    fun setItems(newItems: List<Payload>) {
        items.clear()
        items.addAll(newItems)
        val newRows = buildRows(newItems)
        val old = rows.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = newRows.size
            override fun areItemsTheSame(o: Int, n: Int) = old[o].key == newRows[n].key
            override fun areContentsTheSame(o: Int, n: Int) = old[o] == newRows[n]
        })
        rows.clear()
        rows.addAll(newRows)
        diff.dispatchUpdatesTo(this)
    }

    fun itemsShown(): List<Payload> = items.toList()

    /** The notification shown at [position], or null for a section title. */
    fun itemKeyAt(position: Int): String? = (rows.getOrNull(position) as? Row.Item)?.key

    fun positionOf(key: String): Int = rows.indexOfFirst { it is Row.Item && it.key == key }

    /** Select mode or selection changed: redraw only the checks / outlines / Select all pill. */
    fun refreshSelection() = notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)

    private fun buildRows(list: List<Payload>): List<Row> {
        val today = Calendar.getInstance()
        val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        fun sameDay(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        val groups = linkedMapOf("Today" to mutableListOf<Payload>(), "Yesterday" to mutableListOf(), "Earlier" to mutableListOf())
        // Newest first inside every batch (pages can arrive in any order).
        val sorted = list.withIndex().sortedWith(compareByDescending<IndexedValue<Payload>> {
            TimeUtils.parseDate(it.value.last_activity_at ?: it.value.created_at)?.time ?: Long.MIN_VALUE
        }.thenBy { it.index }).map { it.value }
        sorted.forEach { n ->
            val date = TimeUtils.parseDate(n.last_activity_at ?: n.created_at)
            val c = date?.let { d -> Calendar.getInstance().apply { time = d } }
            val bucket = when {
                c == null -> "Earlier"
                sameDay(c, today) -> "Today"
                sameDay(c, yesterday) -> "Yesterday"
                else -> "Earlier"
            }
            groups.getValue(bucket).add(n)
        }
        val out = mutableListOf<Row>()
        groups.forEach { (title, group) ->
            if (group.isEmpty()) return@forEach
            out.add(Row.Header(title, out.isEmpty()))
            group.forEach { out.add(Row.Item(it)) }
        }
        return out
    }

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) TYPE_HEADER else TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderViewHolder(inflater.inflate(R.layout.item_notification_section, parent, false))
        } else {
            ItemViewHolder(AdapterNotificationBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_SELECTION }) {
            when (val row = rows[position]) {
                is Row.Header -> bindHeader(holder as HeaderViewHolder, row)
                is Row.Item -> bindSelection(holder as ItemViewHolder, row.item)
            }
            return
        }
        onBindViewHolder(holder, position)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> bindHeader(holder as HeaderViewHolder, row)
            is Row.Item -> bindItem(holder as ItemViewHolder, row.item)
        }
    }

    private fun bindHeader(h: HeaderViewHolder, row: Row.Header) {
        h.title.text = row.title
        val show = row.first && host.selectMode
        h.selectAll.isVisible = show
        if (show) {
            val all = items.isNotEmpty() && items.all { host.isSelected(it) }
            h.selectAllIcon.setImageResource(if (all) R.drawable.ic_nf_check_on else R.drawable.ic_nf_ring_blue)
            h.selectAll.setOnClickListener { host.onSelectAll(items.toList()) }
        }
    }

    private fun bindSelection(h: ItemViewHolder, item: Payload) {
        val b = h.binding
        val mode = host.selectMode
        val selected = mode && host.isSelected(item)
        b.ivSelect.isVisible = mode
        b.ivSelect.setImageResource(if (selected) R.drawable.ic_nf_check_on else R.drawable.ic_nf_check_off)
        b.notificationItemLayout.setBackgroundResource(if (selected) R.drawable.bg_nf_card_selected else 0)
    }

    private fun bindItem(h: ItemViewHolder, item: Payload) {
        val b = h.binding
        val ctx = h.itemView.context
        val type = item.notification_type.orEmpty().uppercase()
        val kind = kindOf(type)

        // ---- text: actor name bold, "N others" bold + opens the list, gift name bold, grey time
        val gift = if (kind == Kind.GIFT) giftOf(item) else null
        b.description.text = buildText(item, kind, gift)
        h.longPressed = false
        b.description.setOnTouchListener { v, event ->
            val tv = v as TextView
            if (event.action == MotionEvent.ACTION_UP) {
                if (h.longPressed) { h.longPressed = false; return@setOnTouchListener false }
                val spanned = tv.text as? Spanned
                val layout = tv.layout
                if (!host.selectMode && spanned != null && layout != null) {
                    val x = event.x.toInt() - tv.totalPaddingLeft + tv.scrollX
                    val y = event.y.toInt() - tv.totalPaddingTop + tv.scrollY
                    val line = layout.getLineForVertical(y)
                    val off = layout.getOffsetForHorizontal(line, x.toFloat())
                    val spans = spanned.getSpans(off, off, ClickableSpan::class.java)
                    if (!spans.isNullOrEmpty()) { spans[0].onClick(tv); return@setOnTouchListener true }
                }
                tap(item)
                return@setOnTouchListener true
            }
            false
        }

        // ---- coins line (gift rows)
        val coins = coinsOf(item) ?: gift?.price
        b.coinsRow.isVisible = kind == Kind.GIFT && coins != null
        b.coinsText.text = if (coins == 1) "1 coin received" else "$coins coins received"

        // ---- DP(s) + badge
        val actors = item.actors.orEmpty()
        val a1Url = actors.getOrNull(0)?.profile_image ?: item.profile_image
        val a2Url = actors.getOrNull(1)?.profile_image
        val a1Id = actors.getOrNull(0)?.id ?: item.sender_id
        fun load(url: String?, into: android.widget.ImageView) =
            Glide.with(ctx).load(url).circleCrop()
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder).into(into)
        val two = actors.size >= 2
        b.notificationIcon.isVisible = !two
        b.layoutDualAvatar.isVisible = two
        if (two) {
            load(a1Url, b.ivDualAvatar1)
            load(a2Url, b.ivDualAvatar2)
        } else {
            load(a1Url, b.notificationIcon)
        }
        b.notificationTypeIcon.setImageResource(badgeFor(kind, type))
        b.avatarContainer.setOnClickListener { if (host.selectMode) host.onToggle(item) else onProfileClick(a1Id) }

        // ---- right side
        b.btnFollow.isVisible = false
        b.requestButtons.isVisible = false
        b.cardPostThumbnail.isVisible = false
        b.giftTile.isVisible = false
        when (kind) {
            Kind.FOLLOW -> {
                val pending = isPendingRequest(item)
                b.requestButtons.isVisible = pending
                b.btnAcceptRequest.setOnClickListener {
                    if (host.selectMode) host.onToggle(item) else onRequestAnswer(item, true)
                }
                b.btnDeleteRequest.setOnClickListener {
                    if (host.selectMode) host.onToggle(item) else onRequestAnswer(item, false)
                }
                b.btnFollow.isVisible = item.sender_id != null && !pending
                val following = item.isFollow == 1
                val requested = !following && PrivateAccount.isRequested(item.follow_status)
                b.btnFollow.text = if (requested) "Requested" else if (following) "Following" else "Follow"
                styleFollowPill(b.btnFollow, outlined = !following && !requested)
                b.btnFollow.setOnClickListener {
                    if (host.selectMode) host.onToggle(item) else onFollowClick(item, if (following || requested) 0 else 1)
                }
            }
            Kind.GIFT -> {
                b.giftTile.isVisible = gift != null
                b.giftTile.text = gift?.emoji.orEmpty()
            }
            else -> {
                val thumb = thumbnailOf(item)
                b.cardPostThumbnail.isVisible = thumb != null
                if (thumb != null) {
                    Glide.with(ctx).load(thumb)
                        .placeholder(R.drawable.placeholder_image)
                        .error(R.drawable.placeholder_image).into(b.ivPostThumbnail)
                }
            }
        }
        b.cardPostThumbnail.setOnClickListener { tap(item) }
        b.giftTile.setOnClickListener { tap(item) }

        // ---- tap / long press
        b.notificationItemLayout.setOnClickListener { tap(item) }
        val long = View.OnLongClickListener { h.longPressed = true; host.onLongPress(item); true }
        b.notificationItemLayout.setOnLongClickListener(long)
        b.description.setOnLongClickListener(long)
        b.avatarContainer.setOnLongClickListener(long)
        b.cardPostThumbnail.setOnLongClickListener(long)
        b.btnFollow.setOnLongClickListener(long)
        b.btnAcceptRequest.setOnLongClickListener(long)
        b.btnDeleteRequest.setOnLongClickListener(long)
        b.giftTile.setOnLongClickListener(long)

        bindSelection(h, item)
    }

    /** "Follow" = white outline, bigger text (Ajay 2026-12-24); "Following" / "Requested" = grey pill. */
    private fun styleFollowPill(pill: TextView, outlined: Boolean) {
        val d = pill.resources.displayMetrics.density
        pill.setBackgroundResource(if (outlined) R.drawable.bg_nf_follow_outline else R.drawable.bg_nf_following)
        pill.textSize = if (outlined) 15f else 11f
        pill.minWidth = ((if (outlined) 70f else 73f) * d).toInt()
        pill.layoutParams = (pill.layoutParams as ViewGroup.MarginLayoutParams).apply {
            height = ((if (outlined) 26.5f else 25f) * d).toInt()
            marginEnd = ((if (outlined) 3.5f else 1f) * d).toInt()
        }
    }

    private fun tap(item: Payload) {
        if (host.selectMode) host.onToggle(item) else onRowClick(item)
    }

    private fun buildText(item: Payload, kind: Kind, gift: GiftCatalog.Gift?): CharSequence {
        var raw = (item.message?.takeIf { it.isNotBlank() } ?: item.title).orEmpty().trim()
        if (kind == Kind.GIFT) {
            // "X sent you 10 coins" -> "X sent you a Chocolate" (the coins go on the yellow line).
            if (gift != null && !raw.contains(gift.name, ignoreCase = true)) {
                raw = raw.replace(Regex("sent you[^.]*?\\d+\\s*coins?[^.]*", RegexOption.IGNORE_CASE), "sent you a ${gift.name}")
            }
            if (gift != null) {
                raw = raw.replace(Regex("[(\\[]?\\s*\\d+\\s*coins?\\s*(received)?\\s*[)\\]]?\\.?$", RegexOption.IGNORE_CASE), "").trim()
            }
        }
        // An accepted request reads like any new follower.
        if (item.request_status.equals("ACCEPTED", ignoreCase = true)) {
            raw = raw.replace(Regex("(has )?requested to follow you", RegexOption.IGNORE_CASE), "started following you")
        }
        val sb = SpannableStringBuilder(com.app.hihlo.utils.ClipWording.of(raw))
        val text = sb.toString()
        fun bold(s: Int, e: Int) {
            if (s in 0 until e && e <= sb.length) sb.setSpan(StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        // Actor name(s): everything before the action words.
        val verb = VERBS.mapNotNull { v -> Regex(v, RegexOption.IGNORE_CASE).find(text)?.range?.first }.minOrNull()
        val others = Regex("\\band\\s+(\\d+\\s+others?)", RegexOption.IGNORE_CASE).find(text)
        val nameEnd = listOfNotNull(verb, others?.range?.first).minOrNull()
        if (nameEnd != null && nameEnd > 0) bold(0, text.substring(0, nameEnd).trimEnd().length)
        others?.groups?.get(1)?.let { g ->
            bold(g.range.first, g.range.last + 1)
            sb.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) = onOthersClick(item)
                override fun updateDrawState(ds: TextPaint) { ds.isUnderlineText = false }
            }, g.range.first, g.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (gift != null) {
            Regex("\\b${gift.name}\\b", RegexOption.IGNORE_CASE).find(text)?.let { bold(it.range.first, it.range.last + 1) }
        }
        val time = if (item.acceptedNow) "1m" else TimeUtils.getRelativeTime(item.last_activity_at ?: item.created_at ?: "")
        if (time.isNotBlank()) {
            sb.append(" ")
            val st = sb.length
            sb.append(time)
            sb.setSpan(ForegroundColorSpan(Color.parseColor("#8E8E93")), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    private fun giftOf(item: Payload): GiftCatalog.Gift? =
        GiftCatalog.namedIn(item.message) ?: GiftCatalog.namedIn(item.title) ?: GiftCatalog.byPrice(coinsOf(item))

    private fun coinsOf(item: Payload): Int? {
        val r = Regex("(\\d+)\\s*coins?", RegexOption.IGNORE_CASE)
        return (r.find(item.message.orEmpty()) ?: r.find(item.title.orEmpty()))?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun thumbnailOf(item: Payload): String? {
        val m = item.target_media
        m?.thumbnail?.takeIf { it.isNotBlank() }?.let { return it }
        item.thumbnail?.takeIf { it.isNotBlank() }?.let { return it }
        if (m == null || m.asset_type == "V") return null
        return m.asset_url?.substringBefore(",")?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun badgeFor(kind: Kind, type: String) = when (kind) {
        Kind.FOLLOW -> R.drawable.ic_nb_follow
        Kind.LIKE -> R.drawable.ic_nb_like
        Kind.COMMENT -> R.drawable.ic_nb_comment
        Kind.GIFT -> R.drawable.ic_nb_gift
        Kind.REPOST -> R.drawable.ic_nb_repost
        Kind.OTHER -> if (type.contains("CALL")) R.drawable.call_icon_white else R.drawable.ic_nb_like
    }

    class ItemViewHolder(val binding: AdapterNotificationBinding) : RecyclerView.ViewHolder(binding.root) {
        /** A long press just happened: the finger lift after it is not a tap. */
        var longPressed = false
    }

    class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.sectionTitle)
        val selectAll: View = view.findViewById(R.id.selectAll)
        val selectAllIcon: android.widget.ImageView = view.findViewById(R.id.selectAllIcon)
    }

    enum class Kind { FOLLOW, LIKE, COMMENT, GIFT, REPOST, OTHER }

    companion object {
        val FOLLOW_TYPES = setOf("FOLLOW", "FOLLOWING", "FOLLOW_REQUEST")
        private const val TYPE_HEADER = 0
        private const val TYPE_ITEM = 1
        private const val PAYLOAD_SELECTION = "selection"

        /** Tabs: 0 All, 1 Following (Requests when private), 2 Likes, 3 Comments, 4 Gifts, 5 Reposts. */
        const val TAB_COUNT = 6

        private val VERBS = listOf(
            "\\bstarted following", "\\bfollowed you", "\\bliked\\b", "\\bcommented\\b", "\\breplied\\b",
            "\\bmentioned you", "\\bsent you", "\\breposted\\b", "\\bshared your", "\\btagged you",
            "\\brequested to"
        )

        /** Someone asked to follow my private account and I haven't answered yet. */
        fun isPendingRequest(item: Payload): Boolean =
            item.sender_id != null && item.notification_type.equals("FOLLOW_REQUEST", ignoreCase = true) &&
                item.request_status.equals("PENDING", ignoreCase = true)

        fun kindOf(type: String): Kind {
            val t = type.uppercase()
            return when {
                t in FOLLOW_TYPES || t.contains("FOLLOW") -> Kind.FOLLOW
                t.contains("REPOST") -> Kind.REPOST
                t.contains("GIFT") -> Kind.GIFT
                t.contains("LIKE") -> Kind.LIKE
                t.contains("COMMENT") || t.contains("REPLY") || t.contains("MENTION") -> Kind.COMMENT
                else -> Kind.OTHER
            }
        }

        /**
         * Does a notification belong on tab [tab]? With a private account tab 1 is Requests: only
         * the waiting ones, plus those accepted during this visit; other follow rows are in All.
         */
        fun inTab(item: Payload, tab: Int, privateAccount: Boolean): Boolean {
            val kind = kindOf(item.notification_type.orEmpty())
            return when (tab) {
                0 -> true
                1 -> if (privateAccount) isPendingRequest(item) || item.acceptedNow else kind == Kind.FOLLOW
                2 -> kind == Kind.LIKE
                3 -> kind == Kind.COMMENT
                4 -> kind == Kind.GIFT
                5 -> kind == Kind.REPOST
                else -> false
            }
        }
    }
}

/*
package com.app.hihlo.ui.home.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterNotificationBinding
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.model.notification.response.GetNotificationListResponse
import com.app.hihlo.utils.TimeUtils
import com.bumptech.glide.Glide
import androidx.recyclerview.widget.DiffUtil

class CustomClickableSpan(
    private val isBold: Boolean = true,
    private val color: Int = Color.WHITE,
    private val onClickAction: () -> Unit
) : ClickableSpan() {
    override fun onClick(widget: View) {
        onClickAction()
    }

    override fun updateDrawState(ds: TextPaint) {
        super.updateDrawState(ds)
        ds.isUnderlineText = false
        ds.color = color
        if (isBold) {
            ds.typeface = Typeface.create(ds.typeface, Typeface.BOLD)
        }
    }
}

sealed class NotificationListItem {
    data class Item(
        val payload: GetNotificationListResponse.Payload,
        val clubbedItems: List<GetNotificationListResponse.Payload> = listOf(payload),
        val distinctUsers: List<GetNotificationListResponse.Payload> = listOf(payload),
        val groupCount: Int = clubbedItems.size,
        val formattedHtml: String? = null,
        val othersCount: Int = 0,
        val groupKey: String = ""
    ) : NotificationListItem()
}

class AdapterNotification(
    val list: MutableList<GetNotificationListResponse.Payload>,
    val onItemClick: (GetNotificationListResponse.Payload) -> Unit,
    val onFollowClick: ((GetNotificationListResponse.Payload, Int) -> Unit)? = null,
    val onProfileClick: ((GetNotificationListResponse.Payload) -> Unit)? = null,
    val onOthersClick: ((List<GetNotificationListResponse.Payload>, String, String) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_ITEM = 0
    }

    private val displayList: MutableList<NotificationListItem> = mutableListOf()
    private var myPosts: Posts? = null
    private var myReels: Posts? = null
    private val knownAvatarsByUsername: MutableMap<String, String> = mutableMapOf()
    private val postById: MutableMap<Int, Data> = mutableMapOf()
    private val knownUserIdsByUsername: MutableMap<String, Int> = mutableMapOf()
    private val knownAvatarsByUserId: MutableMap<Int, String> = mutableMapOf()
    private val knownLocationsByUsername: MutableMap<String, String> = mutableMapOf()
    private val knownLocationsByUserId: MutableMap<Int, String> = mutableMapOf()
    private val knownIsCreatorByUsername: MutableMap<String, Boolean> = mutableMapOf()
    private val knownIsCreatorByUserId: MutableMap<Int, Boolean> = mutableMapOf()

    private val displayPositionByGroupKey: MutableMap<String, Int> = mutableMapOf()

    private val notificationGroupKeyCache: MutableMap<String, String> = mutableMapOf()

    init {
        rebuildDisplayList()
    }

//    fun setMediaData(posts: Posts?, reels: Posts?) {
//        this.myPosts = posts
//        this.myReels = reels
//        rebuildDisplayList()
//        notifyDataSetChanged()
//    }

    fun setMediaData(posts: Posts?, reels: Posts?) {
        this.myPosts = posts
        this.myReels = reels

        // Build post ID lookup once instead of searching the entire list
        postById.clear()
        posts?.data?.forEach { post ->
            post.id?.let { id ->
                postById[id] = post
            }
        }

        rebuildDisplayList()
        notifyDataSetChanged()
    }

    private fun getNotificationCacheKey(item: GetNotificationListResponse.Payload): String {
        return if (item.id != null && item.id != 0) {
            "ID_${item.id}"
        } else {
            "RAW_${item.notification_type}_${item.getEffectiveSenderId()}_${item.getEffectiveUsername()}_${item.created_at}"
        }
    }

//    private fun getCachedMediaGroupKey(item: GetNotificationListResponse.Payload): String {
//        val cacheKey = getNotificationCacheKey(item)
//        return notificationGroupKeyCache.getOrPut(cacheKey) {
//            getMediaGroupKey(item)
//        }
//    }

    private fun getCachedMediaGroupKey(item: GetNotificationListResponse.Payload): String {
        val cacheKey = getNotificationCacheKey(item)
        val cachedKey = notificationGroupKeyCache[cacheKey]
        if (cachedKey != null) {
            return cachedKey
        }
        val startTime = System.currentTimeMillis()
        val groupKey = getMediaGroupKey(item)
        val elapsedTime = System.currentTimeMillis() - startTime
        if (elapsedTime > 10) {
            Log.d(
                "NotificationPerf",
                "GROUP_KEY_SLOW | " +
                        "time=${elapsedTime}ms | " +
                        "type=${item.notification_type} | " +
                        "id=${item.id}"
            )
        }
        notificationGroupKeyCache[cacheKey] = groupKey
        return groupKey
    }

    private fun getMediaGroupKey(item: GetNotificationListResponse.Payload): String {
        val nType = (item.notification_type ?: "").uppercase()
        val msg = item.message
        val isFollow = nType in listOf("FOLLOW", "FOLLOWING", "FOLLOW_REQUEST") || msg.contains("follow", ignoreCase = true)
        if (isFollow) {
            val userKey = item.getEffectiveSenderId()?.toString()?.takeIf { it.isNotBlank() }
                ?: normalizeUserKey(item.getEffectiveUsername())
                ?: item.id.toString()
            return "FOLLOW_$userKey"
        }

        val isLike = nType in listOf("POST_LIKE", "REEL_LIKE", "LIKE", "STORY_LIKE") || msg.contains("liked", ignoreCase = true)
        val isComment = nType in listOf("COMMENT", "COMMENT_REPLY", "POST_COMMENT", "REEL_COMMENT") || msg.contains("comment", ignoreCase = true) || msg.contains("replied", ignoreCase = true)
        val isReel = nType in listOf("REEL_LIKE", "REEL_COMMENT") || msg.contains("reel", ignoreCase = true)
        val isStory = nType.contains("STORY") || msg.contains("story", ignoreCase = true)

        if (!isLike && !isComment) {
            val userKey = item.getEffectiveSenderId()?.toString()?.takeIf { it.isNotBlank() }
                ?: normalizeUserKey(item.getEffectiveUsername())
                ?: item.id.toString()
            return "GENERAL_${nType}_$userKey"
        }

        val actionPrefix = if (isLike) "LIKE" else "COMMENT"
        val typePrefix = when {
            isReel -> "REEL"
            isStory -> "STORY"
            else -> "POST"
        }

        // Priority 1: Direct reel_id or post_id on payload
        val directMediaId = (if (isReel) item.reel_id else item.post_id)
            ?.takeIf { it != 0 }
            ?: item.reel_or_post_id?.takeIf { it != 0 }
        if (directMediaId != null && directMediaId != 0) {
            return "${actionPrefix}_${typePrefix}_ID_$directMediaId"
        }

        // Priority 2: Direct media image or asset URL on payload
        val mediaUrl = (if (isReel) item.reel_image else item.post_image)?.takeIf { it.isNotBlank() }
            ?: item.asset_url?.takeIf { it.isNotBlank() }
            ?: item.thumbnail?.takeIf { it.isNotBlank() }
        if (!mediaUrl.isNullOrBlank()) {
            val cleanUrl = mediaUrl.substringBefore("?").trim()
            return "${actionPrefix}_${typePrefix}_IMG_${cleanUrl.hashCode()}"
        }

        // Priority 3: Match with myPosts / myReels if available
//        val matchedMediaId = if (isReel) {
//            findMatchingReel(item)?.id
//        } else {
//            findMatchingPost(item)?.id
//        }

        // Priority 3: Match with myPosts / myReels if available
//        val matchStartTime = System.currentTimeMillis()
//        val matchedMediaId = if (isReel) {
//            findMatchingReel(item)?.id
//        } else {
//            findMatchingPost(item)?.id
//        }
//        val matchTime = System.currentTimeMillis() - matchStartTime
//        if (matchTime > 2) {
//            Log.d(
//                "NotificationPerf",
//                "MEDIA_MATCH | " +
//                        "time=${matchTime}ms | " +
//                        "type=${item.notification_type} | " +
//                        "isReel=$isReel | " +
//                        "id=${item.id}"
//            )
//        }
//
//        if (matchedMediaId != null && matchedMediaId != 0) {
//            return "${actionPrefix}_${typePrefix}_ID_$matchedMediaId"
//        }



        // Without a media identity, clubbing can combine notifications from unrelated media.
        return "${actionPrefix}_${typePrefix}_NOTIFICATION_${item.id}"
    }

    fun parseIsoTime(isoString: String?): Long? {
        if (isoString.isNullOrBlank()) return null
        return try {
            val format = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val clean = if (isoString.contains(".")) isoString.substringBefore(".") else isoString.trimEnd('Z')
            format.parse(clean)?.time
        } catch (e: Exception) {
            null
        }
    }

    fun findMatchingPost(payload: GetNotificationListResponse.Payload): Data? {
        val posts = myPosts?.data?.takeIf { it.isNotEmpty() } ?: return null
        val postId = payload.post_id?.takeIf { it != 0 } ?: payload.reel_or_post_id?.takeIf { it != 0 }

//        if (postId != null) {
//            val byId = posts.find { it.id == postId }
//            if (byId != null) return byId
//        }

        if (postId != null) {
            val byId = postById[postId]
            if (byId != null) return byId
        }

        val mediaUrl = payload.post_image?.takeIf { it.isNotBlank() }
            ?: payload.asset_url?.takeIf { it.isNotBlank() }
            ?: payload.thumbnail?.takeIf { it.isNotBlank() }
        if (!mediaUrl.isNullOrBlank()) {
            val cleanUrl = mediaUrl.substringBefore("?").trim()
            val byUrl = posts.find { post ->
                val pUrls = post.asset_url?.split(",")?.map { it.substringBefore("?").trim() } ?: emptyList()
                val pThumb = post.thumbnail?.substringBefore("?")?.trim()
                cleanUrl.isNotEmpty() && (pUrls.any { it.isNotEmpty() && (it.contains(cleanUrl) || cleanUrl.contains(it)) } ||
                        pThumb?.contains(cleanUrl) == true || cleanUrl.contains(pThumb ?: "___"))
            }
            if (byUrl != null) return byUrl
        }

        if (posts.size == 1) return posts.first()

        val notifTime = parseIsoTime(payload.created_at) ?: return posts.firstOrNull()

        // Match with the post whose creation time is closest and at or before the notification time
        return posts.minByOrNull { post ->
            val createTime = parseIsoTime(post.created_at) ?: 0L
            if (notifTime >= createTime) {
                notifTime - createTime
            } else {
                (createTime - notifTime) + 1_000_000_000L
            }
        }
    }

    fun findMatchingPostIndex(payload: GetNotificationListResponse.Payload): Int {
        val posts = myPosts?.data?.takeIf { it.isNotEmpty() } ?: return 0
        val matched = findMatchingPost(payload) ?: return 0
        val idx = posts.indexOfFirst { it.id == matched.id }
        return if (idx >= 0) idx else 0
    }

    fun findMatchingPostImageIndex(payload: GetNotificationListResponse.Payload, post: Data? = null): Int {
        if (payload.image_index != null) return payload.image_index
        val p = post ?: findMatchingPost(payload) ?: return 0
        val urls = p.asset_url?.split(",")?.map { it.substringBefore("?").trim() } ?: return 0
        if (urls.size <= 1) return 0

        val mediaUrl = (payload.post_image ?: payload.asset_url ?: payload.thumbnail)?.substringBefore("?")?.trim()
        if (!mediaUrl.isNullOrBlank()) {
            val idx = urls.indexOfFirst { it.isNotEmpty() && (it.contains(mediaUrl) || mediaUrl.contains(it)) }
            if (idx >= 0) return idx
        }
        return 0
    }

    fun findMatchingReel(payload: GetNotificationListResponse.Payload): Data? {
        val reels = myReels?.data?.takeIf { it.isNotEmpty() } ?: return null
        val reelId = payload.reel_id?.takeIf { it != 0 } ?: payload.reel_or_post_id?.takeIf { it != 0 }
        if (reelId != null) {
            val byId = reels.find { it.id == reelId }
            if (byId != null) return byId
        }

        val mediaUrl = payload.reel_image?.takeIf { it.isNotBlank() }
            ?: payload.asset_url?.takeIf { it.isNotBlank() }
            ?: payload.thumbnail?.takeIf { it.isNotBlank() }
        if (!mediaUrl.isNullOrBlank()) {
            val cleanUrl = mediaUrl.substringBefore("?").trim()
            val byUrl = reels.find { reel ->
                val rUrls = reel.asset_url?.split(",")?.map { it.substringBefore("?").trim() } ?: emptyList()
                val rThumb = reel.thumbnail?.substringBefore("?")?.trim()
                cleanUrl.isNotEmpty() && (rUrls.any { it.isNotEmpty() && (it.contains(cleanUrl) || cleanUrl.contains(it)) } ||
                        rThumb?.contains(cleanUrl) == true || cleanUrl.contains(rThumb ?: "___"))
            }
            if (byUrl != null) return byUrl
        }

        if (reels.size == 1) return reels.first()

        val notifTime = parseIsoTime(payload.created_at) ?: return reels.firstOrNull()

        // Match with the reel whose creation time is closest and at or before the notification time
        return reels.minByOrNull { reel ->
            val createTime = parseIsoTime(reel.created_at) ?: 0L
            if (notifTime >= createTime) {
                notifTime - createTime
            } else {
                (createTime - notifTime) + 1_000_000_000L
            }
        }
    }

    fun findMatchingReelIndex(payload: GetNotificationListResponse.Payload): Int {
        val reels = myReels?.data?.takeIf { it.isNotEmpty() } ?: return 0
        val matched = findMatchingReel(payload) ?: return 0
        val idx = reels.indexOfFirst { it.id == matched.id }
        return if (idx >= 0) idx else 0
    }

    fun normalizeUserKey(name: String?): String? {
        if (name.isNullOrBlank()) return null
        return name.lowercase().trim().trimStart('@').replace(Regex("[^a-z0-9]"), "")
    }

    fun getKnownUserId(cleanKey: String): Int? = knownUserIdsByUsername[cleanKey]

    fun registerResolvedUser(
        cleanKey: String,
        userId: Int,
        profileImage: String?,
        isFollow: Int = 0,
        location: String? = null,
        isCreator: Boolean = false
    ) {
        knownUserIdsByUsername[cleanKey] = userId
        if (!profileImage.isNullOrBlank()) {
            knownAvatarsByUsername[cleanKey] = profileImage
            knownAvatarsByUserId[userId] = profileImage
        }
        if (!location.isNullOrBlank()) {
            knownLocationsByUsername[cleanKey] = location
            knownLocationsByUserId[userId] = location
        }
        if (isCreator) {
            knownIsCreatorByUsername[cleanKey] = true
            knownIsCreatorByUserId[userId] = true
        }
    }

    fun getKnownAvatar(payload: GetNotificationListResponse.Payload): String? {
        val cleanKey = normalizeUserKey(payload.getEffectiveUsername())
        val senderId = payload.getEffectiveSenderId()
        return payload.getEffectiveProfileImage()
            ?: cleanKey?.let { knownAvatarsByUsername[it] }
            ?: senderId?.let { knownAvatarsByUserId[it] }
    }

    fun getKnownLocation(payload: GetNotificationListResponse.Payload): String? {
        val cleanKey = normalizeUserKey(payload.getEffectiveUsername())
        val senderId = payload.getEffectiveSenderId()
        return payload.getEffectiveLocation()
            ?: cleanKey?.let { knownLocationsByUsername[it] }
            ?: senderId?.let { knownLocationsByUserId[it] }
    }

    fun getKnownIsCreator(payload: GetNotificationListResponse.Payload): Boolean {
        val cleanKey = normalizeUserKey(payload.getEffectiveUsername())
        val senderId = payload.getEffectiveSenderId()
        return payload.getEffectiveIsCreator()
            || (cleanKey?.let { knownIsCreatorByUsername[it] } == true)
            || (senderId?.let { knownIsCreatorByUserId[it] } == true)
    }

    private fun getDistinctUsers(groupItems: List<GetNotificationListResponse.Payload>): List<GetNotificationListResponse.Payload> {
        val distinctList = mutableListOf<GetNotificationListResponse.Payload>()
        val seenKeys = mutableSetOf<String>()

        for (item in groupItems) {
            val senderId = item.getEffectiveSenderId()?.toString()
            val username = item.getEffectiveUsername()
            val cleanKey = normalizeUserKey(username)
            val key = when {
                !senderId.isNullOrBlank() -> "ID_$senderId"
                !cleanKey.isNullOrBlank() -> "USER_$cleanKey"
                !username.isNullOrBlank() -> "NAME_${username.lowercase().trim()}"
                else -> "ITEM_${item.id}"
            }
            if (seenKeys.add(key)) {
                distinctList.add(item)
            }
        }
        return distinctList
    }

    fun getMediaGroupKeyPublic(item: GetNotificationListResponse.Payload): String = getMediaGroupKey(item)
    fun getDistinctUsersPublic(groupItems: List<GetNotificationListResponse.Payload>): List<GetNotificationListResponse.Payload> = getDistinctUsers(groupItems)

    private fun extractActionPart(rawMsg: String, username: String): String {
        val cleanMsg = rawMsg.trim()
        val lowerMsg = cleanMsg.lowercase()
        val lowerUser = username.lowercase()
        val idx = lowerMsg.indexOf(lowerUser)
        return if (idx >= 0) {
            cleanMsg.substring(idx + username.length).trim()
        } else {
            val parts = cleanMsg.split(" ", limit = 2)
            if (parts.size == 2) parts[1].trim() else cleanMsg
        }
    }

    private fun getOthersCount(
        payload: GetNotificationListResponse.Payload,
        distinctUsers: List<GetNotificationListResponse.Payload>
    ): Int {
        val nType = (payload.notification_type ?: "").uppercase()
        val message = payload.message
        val isLike = nType in listOf("POST_LIKE", "REEL_LIKE", "LIKE", "STORY_LIKE") ||
            message.contains("liked", ignoreCase = true)

//        val isReel = nType in listOf("REEL_LIKE", "REEL_COMMENT") ||
//            message.contains("reel", ignoreCase = true)

//        val mediaLikesCount = if (isLike) {
//            if (isReel) {
//                findMatchingReel(payload)?.likesCount
//            } else {
//                findMatchingPost(payload)?.likesCount
//            }
//        } else null
        val mediaLikesCount = if (isLike) {
            payload.likes_count
        } else {
            null
        }

        val totalUsers = maxOf(mediaLikesCount ?: distinctUsers.size, distinctUsers.size)
        val shownNames = if (
            distinctUsers.size > 1 &&
            !distinctUsers[1].getEffectiveUsername().isNullOrBlank()
        ) 2 else minOf(distinctUsers.size, 1)

        Log.d(
            "NotificationLikesDebug",
            """
    COUNT_CALC
    notificationId=${payload.id}
    type=${payload.notification_type}
    mediaId=${payload.reel_or_post_id}
    message=${payload.message}
    likes_count=${payload.likes_count}
    distinctUsers=${distinctUsers.size}
    distinctNames=${distinctUsers.map { it.getEffectiveUsername() }}
    totalUsers=$totalUsers
    shownNames=$shownNames
    othersCount=${(totalUsers - shownNames).coerceAtLeast(0)}
    """.trimIndent()
        )

        return (totalUsers - shownNames).coerceAtLeast(0)
    }

    private fun buildClubbedMessageHtml(
        primaryItem: GetNotificationListResponse.Payload,
        groupItems: List<GetNotificationListResponse.Payload>,
        distinctUsers: List<GetNotificationListResponse.Payload>,
        timeText: String,
        othersCount: Int
    ): String {
        val nType = (primaryItem.notification_type ?: "").uppercase()
        val rawMsg = primaryItem.message.trim().trimEnd('.', '!')

        val isFollow = nType in listOf("FOLLOW", "FOLLOWING", "FOLLOW_REQUEST") || rawMsg.contains("follow", ignoreCase = true)

//        val othersCount = getOthersCount(primaryItem, distinctUsers)

        if (isFollow || (groupItems.size <= 1 && othersCount == 0)) {
            val username = primaryItem.getEffectiveUsername()
            return if (!username.isNullOrBlank()) {
                val actionPart = extractActionPart(rawMsg, username)
                "<b>$username</b> $actionPart <font color=\"#8E8E93\">$timeText</font>"
            } else {
                val parts = rawMsg.split(" ", limit = 2)
                if (parts.size == 2 && (parts[0].startsWith("@") || parts[0].isNotEmpty())) {
                    "<b>${parts[0]}</b> ${parts[1]} <font color=\"#8E8E93\">$timeText</font>"
                } else {
                    "$rawMsg <font color=\"#8E8E93\">$timeText</font>"
                }
            }
        }

        // Clubbed message for 2+ items
        val isLike = nType in listOf("POST_LIKE", "REEL_LIKE", "LIKE", "STORY_LIKE") || rawMsg.contains("liked", ignoreCase = true)
        val isComment = nType in listOf("COMMENT", "COMMENT_REPLY", "POST_COMMENT", "REEL_COMMENT") || rawMsg.contains("comment", ignoreCase = true) || rawMsg.contains("replied", ignoreCase = true)
        val isReel = nType in listOf("REEL_LIKE", "REEL_COMMENT") || rawMsg.contains("reel", ignoreCase = true)
        val isStory = nType.contains("STORY") || rawMsg.contains("story", ignoreCase = true)

        val u1Name = distinctUsers.getOrNull(0)?.getEffectiveUsername()?.takeIf { it.isNotBlank() } ?: "Someone"
        val u2Name = distinctUsers.getOrNull(1)?.getEffectiveUsername()?.takeIf { it.isNotBlank() }

        val targetType = when {
            isReel -> "reel"
            isStory -> "story"
            else -> "post"
        }

        val actionVerb = if (isLike) "liked" else "commented on"

        val usersPart = if (othersCount > 0) {
            val secondUser = u2Name?.let { ", <b>$it</b>" }.orEmpty()
            val othersText = if (othersCount == 1) "1 other" else "$othersCount others"
            "<b>$u1Name</b>$secondUser and $othersText"
        } else if (u2Name != null) {
            "<b>$u1Name</b> and <b>$u2Name</b>"
        } else {
            "<b>$u1Name</b>"
        }

        return "$usersPart $actionVerb your $targetType <font color=\"#8E8E93\">$timeText</font>"
    }

    fun buildMessageSpannable(
        item: NotificationListItem.Item,
        timeText: String,
        context: Context
    ): SpannableStringBuilder {
        val payload = item.payload
        val groupItems = item.clubbedItems
        val distinctUsers = item.distinctUsers
        val nType = (payload.notification_type ?: "").uppercase()
        val rawMsg = payload.message.trim().trimEnd('.', '!')

        val isFollow = nType in listOf("FOLLOW", "FOLLOWING", "FOLLOW_REQUEST") || rawMsg.contains("follow", ignoreCase = true)

//        val othersCount = getOthersCount(payload, distinctUsers)
        val othersCount = item.othersCount

        val sb = SpannableStringBuilder()

        if (isFollow || (groupItems.size <= 1 && othersCount == 0)) {
            val username = payload.getEffectiveUsername()
            if (!username.isNullOrBlank()) {
                val start = sb.length
                sb.append(username)
                sb.setSpan(
                    CustomClickableSpan(isBold = true, color = Color.WHITE) {
                        onProfileClick?.invoke(payload)
                    },
                    start, sb.length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )

                val actionPart = extractActionPart(rawMsg, username)
                sb.append(" ").append(actionPart)
            } else {
                val parts = rawMsg.split(" ", limit = 2)
                if (parts.size == 2 && (parts[0].startsWith("@") || parts[0].isNotEmpty())) {
                    val start = sb.length
                    sb.append(parts[0])
                    sb.setSpan(
                        CustomClickableSpan(isBold = true, color = Color.WHITE) {
                            onProfileClick?.invoke(payload)
                        },
                        start, sb.length,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    sb.append(" ").append(parts[1])
                } else {
                    sb.append(rawMsg)
                }
            }

            sb.append(" ")
            val timeStart = sb.length
            sb.append(timeText)
            sb.setSpan(
                ForegroundColorSpan(Color.parseColor("#8E8E93")),
                timeStart, sb.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            return sb
        }

        // Clubbed message for 2+ items
        val isLike = nType in listOf("POST_LIKE", "REEL_LIKE", "LIKE", "STORY_LIKE") || rawMsg.contains("liked", ignoreCase = true)
        val isComment = nType in listOf("COMMENT", "COMMENT_REPLY", "POST_COMMENT", "REEL_COMMENT") || rawMsg.contains("comment", ignoreCase = true) || rawMsg.contains("replied", ignoreCase = true)
        val isReel = nType in listOf("REEL_LIKE", "REEL_COMMENT") || rawMsg.contains("reel", ignoreCase = true)
        val isStory = nType.contains("STORY") || rawMsg.contains("story", ignoreCase = true)

        val u1 = distinctUsers.getOrNull(0) ?: payload
        val u2 = distinctUsers.getOrNull(1)
        val u1Name = u1.getEffectiveUsername()?.takeIf { it.isNotBlank() } ?: "Someone"
        val u2Name = u2?.getEffectiveUsername()?.takeIf { it.isNotBlank() }

        val targetType = when {
            isReel -> "reel"
            isStory -> "story"
            else -> "post"
        }

        val actionVerb = if (isLike) "liked" else "commented on"
        val sheetTitle = if (isLike) "Likes" else "Comments"

        // User 1
        val u1Start = sb.length
        sb.append(u1Name)
        sb.setSpan(
            CustomClickableSpan(isBold = true, color = Color.WHITE) {
                onProfileClick?.invoke(u1)
            },
            u1Start, sb.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        if (othersCount > 0) {
            if (u2Name != null) {
                sb.append(", ")
                val u2Start = sb.length
                sb.append(u2Name)
                sb.setSpan(
                    CustomClickableSpan(isBold = true, color = Color.WHITE) {
                        onProfileClick?.invoke(u2 ?: payload)
                    },
                    u2Start, sb.length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            val othersText = if (othersCount == 1) "other" else "others"
            sb.append(" and ")
            sb.append("$othersCount ")
            sb.append(" ")
            val othersStart = sb.length
            sb.append(othersText)
            val othersEnd = sb.length

            sb.setSpan(
                PlainClickableSpan {
                    Log.d(
                        "NotificationLikesDebug",
                        """
        OTHERS_CLICK
        notificationId=${payload.id}
        mediaId=${payload.reel_or_post_id}
        likes_count=${payload.likes_count}
        sheetTitle=$sheetTitle
        groupKey=${getMediaGroupKey(payload)}
        usersCount=${distinctUsers.size}
        users=${distinctUsers.map {
                            "${it.getEffectiveUsername()}(id=${it.getEffectiveSenderId()})"
                        }}
        """.trimIndent()
                    )

                    onOthersClick?.invoke(distinctUsers, sheetTitle, getMediaGroupKey(payload))
                },
                othersStart, othersEnd,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            sb.setSpan(
                GradientPillSpan(context),
                othersStart, othersEnd,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        } else if (u2Name != null) {
            sb.append(" and ")
            val u2Start = sb.length
            sb.append(u2Name)
            sb.setSpan(
                CustomClickableSpan(isBold = true, color = Color.WHITE) {
                    onProfileClick?.invoke(u2 ?: payload)
                },
                u2Start, sb.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        sb.append(" ").append(actionVerb).append(" your ").append(targetType)

        sb.append(" ")
        val timeStart = sb.length
        sb.append(timeText)
        sb.setSpan(
            ForegroundColorSpan(Color.parseColor("#8E8E93")),
            timeStart, sb.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        return sb
    }

//    fun rebuildDisplayList() {
//        displayList.clear()
//        if (list.isEmpty()) return
//
//        // 1st pass: build resolution cache from all items having avatars and userIds
//        for (item in list) {
//            val img = item.getEffectiveProfileImage()
//            val senderId = item.getEffectiveSenderId()
//            val username = item.getEffectiveUsername()
//            val cleanKey = normalizeUserKey(username)
//            val loc = item.getEffectiveLocation()
//            val isCreator = item.getEffectiveIsCreator()
//
//            if (!img.isNullOrBlank()) {
//                if (cleanKey != null) knownAvatarsByUsername[cleanKey] = img
//                if (senderId != null) knownAvatarsByUserId[senderId] = img
//            }
//            if (senderId != null && cleanKey != null) {
//                knownUserIdsByUsername[cleanKey] = senderId
//            }
//            if (!loc.isNullOrBlank()) {
//                if (cleanKey != null) knownLocationsByUsername[cleanKey] = loc
//                if (senderId != null) knownLocationsByUserId[senderId] = loc
//            }
//            if (isCreator) {
//                if (cleanKey != null) knownIsCreatorByUsername[cleanKey] = true
//                if (senderId != null) knownIsCreatorByUserId[senderId] = true
//            }
//        }
//
//        // Sort items by created_at descending (newest first)
//        val sortedList = list.sortedByDescending { TimeUtils.parseDate(it.created_at)?.time ?: 0L }
//
//        // Group items by their media group key, preserving order of newest notification
//        val groupedByMedia = LinkedHashMap<String, MutableList<GetNotificationListResponse.Payload>>()
//        for (item in sortedList) {
//            val key = getMediaGroupKey(item)
//            groupedByMedia.getOrPut(key) { mutableListOf() }.add(item)
//        }
//
//        // Create clubbed items
//        val processedItems = mutableListOf<NotificationListItem.Item>()
//        for ((_, groupItems) in groupedByMedia) {
//            val primaryItem = groupItems.first()
//            val distinctUsers = getDistinctUsers(groupItems)
//            val timeText = TimeUtils.getRelativeTime(primaryItem.created_at)
//            val formattedHtml = buildClubbedMessageHtml(primaryItem, groupItems, distinctUsers, timeText)
//
//            processedItems.add(
//                NotificationListItem.Item(
//                    payload = primaryItem,
//                    clubbedItems = groupItems,
//                    distinctUsers = distinctUsers,
//                    groupCount = groupItems.size,
//                    formattedHtml = formattedHtml
//                )
//            )
//        }
//
//        displayList.addAll(processedItems)
//    }

    fun rebuildDisplayList() {
        displayList.clear()
        if (list.isEmpty()) return

        // 1st pass: build resolution cache from all items having avatars and userIds
//        for (item in list) {
//            val img = item.getEffectiveProfileImage()
//            val senderId = item.getEffectiveSenderId()
//            val username = item.getEffectiveUsername()
//            val cleanKey = normalizeUserKey(username)
//            val loc = item.getEffectiveLocation()
//            val isCreator = item.getEffectiveIsCreator()
//
//            if (!img.isNullOrBlank()) {
//                if (cleanKey != null) knownAvatarsByUsername[cleanKey] = img
//                if (senderId != null) knownAvatarsByUserId[senderId] = img
//            }
//            if (senderId != null && cleanKey != null) {
//                knownUserIdsByUsername[cleanKey] = senderId
//            }
//            if (!loc.isNullOrBlank()) {
//                if (cleanKey != null) knownLocationsByUsername[cleanKey] = loc
//                if (senderId != null) knownLocationsByUserId[senderId] = loc
//            }
//            if (isCreator) {
//                if (cleanKey != null) knownIsCreatorByUsername[cleanKey] = true
//                if (senderId != null) knownIsCreatorByUserId[senderId] = true
//            }
//        }
//
//        // Sort items by created_at descending (newest first)
//        val sortedList = list.sortedByDescending { TimeUtils.parseDate(it.created_at)?.time ?: 0L }
//
//        // Group items by their media group key, preserving order of newest notification
//        val groupedByMedia = LinkedHashMap<String, MutableList<GetNotificationListResponse.Payload>>()
//        for (item in sortedList) {
//            val key = getMediaGroupKey(item)
//            groupedByMedia.getOrPut(key) { mutableListOf() }.add(item)
//        }

        // Sort items by created_at descending (newest first)
        val sortedList = list.sortedByDescending {
            TimeUtils.parseDate(it.created_at)?.time ?: 0L
        }

        // Group items by their media group key, preserving order of newest notification
        val groupedByMedia = LinkedHashMap<String, MutableList<GetNotificationListResponse.Payload>>()

        for (item in sortedList) {

            // Build resolution cache while processing the item
            val img = item.getEffectiveProfileImage()
            val senderId = item.getEffectiveSenderId()
            val username = item.getEffectiveUsername()
            val cleanKey = normalizeUserKey(username)
            val loc = item.getEffectiveLocation()
            val isCreator = item.getEffectiveIsCreator()

            if (!img.isNullOrBlank()) {
                if (cleanKey != null) knownAvatarsByUsername[cleanKey] = img
                if (senderId != null) knownAvatarsByUserId[senderId] = img
            }

            if (senderId != null && cleanKey != null) {
                knownUserIdsByUsername[cleanKey] = senderId
            }

            if (!loc.isNullOrBlank()) {
                if (cleanKey != null) knownLocationsByUsername[cleanKey] = loc
                if (senderId != null) knownLocationsByUserId[senderId] = loc
            }

            if (isCreator) {
                if (cleanKey != null) knownIsCreatorByUsername[cleanKey] = true
                if (senderId != null) knownIsCreatorByUserId[senderId] = true
            }

//            val key = getMediaGroupKey(item)
//            groupedByMedia.getOrPut(key) { mutableListOf() }.add(item)

            val key = getCachedMediaGroupKey(item)
            groupedByMedia.getOrPut(key) { mutableListOf() }.add(item)
        }

        // Create clubbed items
        val processedItems = mutableListOf<NotificationListItem.Item>()
//        for ((_, groupItems) in groupedByMedia) {
//        for ((groupKey, groupItems) in groupedByMedia){
//            val primaryItem = groupItems.first()
////            val distinctUsers = getDistinctUsers(groupItems)
////            val timeText = TimeUtils.getRelativeTime(primaryItem.created_at)
////            val formattedHtml = buildClubbedMessageHtml(primaryItem, groupItems, distinctUsers, timeText)
//
//            val distinctUsers = getDistinctUsers(groupItems)
//            val othersCount = getOthersCount(primaryItem, distinctUsers)
//            val timeText = TimeUtils.getRelativeTime(primaryItem.created_at)
//
//            val formattedHtml = buildClubbedMessageHtml(
//                primaryItem,
//                groupItems,
//                distinctUsers,
//                timeText,
//                othersCount
//            )
//
////            processedItems.add(
//////                NotificationListItem.Item(
//////                    payload = primaryItem,
//////                    clubbedItems = groupItems,
//////                    distinctUsers = distinctUsers,
//////                    groupCount = groupItems.size,
//////                    formattedHtml = formattedHtml
//////                )
////                NotificationListItem.Item(
////                    payload = primaryItem,
////                    clubbedItems = groupItems,
////                    distinctUsers = distinctUsers,
////                    groupCount = groupItems.size,
////                    formattedHtml = formattedHtml,
////                    othersCount = othersCount
////                )
////            )
//
////            processedItems.add(createDisplayItem(groupItems))
//
//            processedItems.add(createDisplayItem(groupItems, groupKey))
//        }

        for ((groupKey, groupItems) in groupedByMedia){
            processedItems.add(createDisplayItem(groupItems, groupKey))
        }

        displayList.addAll(processedItems)

        // Build group-key → display position index
        displayPositionByGroupKey.clear()

//        displayList.forEachIndexed { index, displayItem ->
//            if (displayItem is NotificationListItem.Item) {
//                displayPositionByGroupKey[getMediaGroupKey(displayItem.payload)] = index
//            }
//        }
        displayList.forEachIndexed { index, displayItem ->
            if (displayItem is NotificationListItem.Item) {
                displayPositionByGroupKey[displayItem.groupKey] = index
            }
        }
    }

    override fun getItemViewType(position: Int): Int {
        return VIEW_TYPE_ITEM
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): RecyclerView.ViewHolder {
        return ItemViewHolder(
            AdapterNotificationBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int
    ) {
        when (val item = displayList[position]) {
            is NotificationListItem.Item -> {
                val payload = item.payload
                val distinctUsers = item.distinctUsers
                val u1 = distinctUsers.getOrNull(0) ?: payload
                val u2 = distinctUsers.getOrNull(1)

                (holder as ItemViewHolder).binding.apply {
                    val timeText = TimeUtils.getRelativeTime(payload.created_at)
                    val messageText = payload.message.trim().trimEnd('.', '!')

                    val spannableMsg = buildMessageSpannable(item, timeText, context = holder.itemView.context)
                    description.text = com.app.hihlo.utils.ClipWording.of(spannableMsg)
                    description.setOnTouchListener { v, event ->
                        val widget = v as TextView
                        val text = widget.text
                        if (text is Spanned && (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_DOWN)) {
                            var x = event.x.toInt() - widget.totalPaddingLeft + widget.scrollX
                            var y = event.y.toInt() - widget.totalPaddingTop + widget.scrollY
                            val layout = widget.layout
                            if (layout != null) {
                                val line = layout.getLineForVertical(y)
                                val off = layout.getOffsetForHorizontal(line, x.toFloat())
                                val spans = text.getSpans(off, off, ClickableSpan::class.java)
                                if (spans.isNotEmpty()) {
                                    if (event.action == MotionEvent.ACTION_UP) {
                                        spans[0].onClick(widget)
                                    }
                                    return@setOnTouchListener true
                                }
                            }
                            if (event.action == MotionEvent.ACTION_UP) {
                                onItemClick(payload)
                            }
                            return@setOnTouchListener true
                        }
                        false
                    }

                    title.text = com.app.hihlo.utils.ClipWording.of(payload.title)
                    time.text = timeText

                    val resolvedAvatar1 = getKnownAvatar(u1)
                    val resolvedAvatar2 = u2?.let { getKnownAvatar(it) }

                    // Avatar layout: Dual overlapping avatars when 2+ distinct users in the club, otherwise single circular avatar
                    if (distinctUsers.size >= 2) {
                        cardSingleAvatar.isVisible = false
                        layoutDualAvatar.isVisible = true

                        Glide.with(holder.itemView.context)
                            .load(resolvedAvatar1)
                            .circleCrop()
                            .placeholder(R.drawable.profile_placeholder)
                            .error(R.drawable.profile_placeholder)
                            .into(ivDualAvatar1)

                        Glide.with(holder.itemView.context)
                            .load(resolvedAvatar2)
                            .circleCrop()
                            .placeholder(R.drawable.profile_placeholder)
                            .error(R.drawable.profile_placeholder)
                            .into(ivDualAvatar2)

                        val badgeParams = notificationTypeIcon.layoutParams as android.widget.FrameLayout.LayoutParams
                        badgeParams.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.START
                        notificationTypeIcon.layoutParams = badgeParams

                        ivDualAvatar1.setOnClickListener {
                            onProfileClick?.invoke(u1)
                        }
                        ivDualAvatar2.setOnClickListener {
                            onProfileClick?.invoke(u2 ?: payload)
                        }
                    } else {
                        cardSingleAvatar.isVisible = true
                        layoutDualAvatar.isVisible = false

                        Glide.with(holder.itemView.context)
                            .load(resolvedAvatar1)
                            .circleCrop()
                            .placeholder(R.drawable.profile_placeholder)
                            .error(R.drawable.profile_placeholder)
                            .into(notificationIcon)

                        val badgeParams = notificationTypeIcon.layoutParams as android.widget.FrameLayout.LayoutParams
                        badgeParams.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.END
                        notificationTypeIcon.layoutParams = badgeParams

                        avatarContainer.setOnClickListener {
                            onProfileClick?.invoke(payload)
                        }
                        notificationIcon.setOnClickListener {
                            onProfileClick?.invoke(payload)
                        }
                    }

                    notificationTypeIcon.setImageResource(getNotificationIcon(payload))

                    // Trailing element: Follow button for FOLLOW notifications, or Post/Reel thumbnail for media notifications
                    val nType = (payload.notification_type ?: "").uppercase()
                    val isFollowType = nType in listOf("FOLLOW", "FOLLOWING", "FOLLOW_REQUEST") ||
                            messageText.contains("follow", ignoreCase = true)
                    val isMediaNotification = !isFollowType && (nType in listOf("REEL_LIKE", "POST_LIKE", "COMMENT", "COMMENT_REPLY", "GIFT_RECEIVED") ||
                            messageText.contains("reel", ignoreCase = true) ||
                            messageText.contains("post", ignoreCase = true))

                    if (isFollowType) {
                        btnFollow.isVisible = true
                        cardPostThumbnail.isVisible = false
                        val isFollowed = payload.is_follow == 1 || payload.is_following == 1
                        btnFollow.setImageResource(if (isFollowed) R.drawable.ic_following_user else R.drawable.ic_follow_user)
                        btnFollow.setOnClickListener {
                            val currentlyFollowed = payload.is_follow == 1 || payload.is_following == 1
                            if (currentlyFollowed) {
                                payload.is_follow = 0
                                payload.is_following = 0
                                btnFollow.setImageResource(R.drawable.ic_follow_user)
                            } else {
                                payload.is_follow = 1
                                payload.is_following = 1
                                btnFollow.setImageResource(R.drawable.ic_following_user)
                            }
                            onFollowClick?.invoke(payload, if (currentlyFollowed) 0 else 1)
                        }
                    } else if (isMediaNotification) {
                        btnFollow.isVisible = false
                        val isReel = nType in listOf("REEL_LIKE", "REEL_COMMENT") || messageText.contains("reel", ignoreCase = true)
                        val imageIdx = payload.image_index ?: 0

                        val directThumb = payload.post_image
                            ?: payload.reel_image
                            ?: payload.thumbnail
                            ?: payload.asset_url?.split(",")?.let { list ->
                                list.getOrNull(imageIdx)?.trim() ?: list.firstOrNull()?.trim()
                            }

                        val resolvedThumb: String? = when {
                            !directThumb.isNullOrBlank() -> directThumb
                            isReel -> {
                                val matchingReel = findMatchingReel(payload)
                                val list = matchingReel?.asset_url?.split(",")
                                list?.getOrNull(imageIdx)?.trim() ?: list?.firstOrNull()?.trim()
                            }
                            else -> {
                                val matchingPost = findMatchingPost(payload)
                                val list = matchingPost?.asset_url?.split(",")
                                val matchedIdx = findMatchingPostImageIndex(payload, matchingPost)
                                list?.getOrNull(matchedIdx)?.trim() ?: list?.firstOrNull()?.trim()
                            }
                        }

                        if (!resolvedThumb.isNullOrBlank()) {
                            cardPostThumbnail.isVisible = true
                            Glide.with(holder.itemView.context)
                                .load(resolvedThumb)
                                .placeholder(R.drawable.placeholder_image)
                                .error(R.drawable.placeholder_image)
                                .into(ivPostThumbnail)
                        } else {
                            cardPostThumbnail.isVisible = false
                        }
                    } else {
                        btnFollow.isVisible = false
                        cardPostThumbnail.isVisible = false
                    }

                    cardPostThumbnail.setOnClickListener {
                        onItemClick(payload)
                    }
                    ivPostThumbnail.setOnClickListener {
                        onItemClick(payload)
                    }

                    root.setOnClickListener {
                        onItemClick(payload)
                    }
                }
            }
        }
    }

    override fun getItemCount(): Int {
        return displayList.size
    }

    fun refreshVisibleItems(recyclerView: RecyclerView) {
        val layoutManager = recyclerView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager ?: return

        val firstVisible = layoutManager.findFirstVisibleItemPosition()
        val lastVisible = layoutManager.findLastVisibleItemPosition()

        if (firstVisible != RecyclerView.NO_POSITION && lastVisible != RecyclerView.NO_POSITION) {
            notifyItemRangeChanged(firstVisible, lastVisible - firstVisible + 1)
        }
    }

    fun refreshItemsForUsers(updatedUserKeys: Set<String>) {
        if (updatedUserKeys.isEmpty()) return

        for (position in displayList.indices) {
            val item = displayList[position] as? NotificationListItem.Item ?: continue

            val shouldRefresh = item.distinctUsers.any { user ->
                val key = normalizeUserKey(user.getEffectiveUsername())
                key != null && key in updatedUserKeys
            }

            if (shouldRefresh) {
                notifyItemChanged(position)
            }
        }
    }

//    fun updateList(newList: List<GetNotificationListResponse.Payload>) {
//        val existingKeys = this.list.map { p ->
//            if (p.id != null && p.id != 0) "ID_${p.id}"
//            else "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
//        }.toMutableSet()
//
//        val toAdd = newList.filter { p ->
//            val key = if (p.id != null && p.id != 0) "ID_${p.id}"
//            else "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
//            existingKeys.add(key)
//        }
//        this.list.addAll(toAdd)
//        rebuildDisplayList()
//        notifyDataSetChanged()
//    }

//    fun updateList(newList: List<GetNotificationListResponse.Payload>) {
//
//        val existingKeys = this.list.map { p ->
//            if (p.id != null && p.id != 0) "ID_${p.id}"
//            else "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
//        }.toMutableSet()
//
//        val toAdd = newList.filter { p ->
//            val key = if (p.id != null && p.id != 0) "ID_${p.id}"
//            else "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
//            existingKeys.add(key)
//        }
//
//        this.list.addAll(toAdd)
//
//        // TEMP DEBUG
//        val startTime = System.currentTimeMillis()
//
//        rebuildDisplayList()
//
//        val rebuildTime = System.currentTimeMillis() - startTime
//        Log.d("NotificationPerf", "rebuildDisplayList = ${rebuildTime}ms, totalItems = ${list.size}, displayItems = ${displayList.size}")
//
//        notifyDataSetChanged()
//    }

    fun updateList(newList: List<GetNotificationListResponse.Payload>) {

        val t0 = System.currentTimeMillis()

        // ---------------------------------------------------------
        // Existing keys + find new notifications
        // ---------------------------------------------------------
        val existingKeys = this.list.map { p ->
            if (p.id != null && p.id != 0) {
                "ID_${p.id}"
            } else {
                "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
            }
        }.toMutableSet()

        val toAdd = newList.filter { p ->

            val key = if (p.id != null && p.id != 0) {
                "ID_${p.id}"
            } else {
                "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
            }

            existingKeys.add(key)
        }

        val t1 = System.currentTimeMillis()

        if (toAdd.isEmpty()) return

        // ---------------------------------------------------------
        // Add new raw notifications
        // ---------------------------------------------------------
        this.list.addAll(toAdd)

        val t2 = System.currentTimeMillis()

        // ---------------------------------------------------------
        // Build existing groups
        // ---------------------------------------------------------
        val groupMap = mutableMapOf<String, MutableList<GetNotificationListResponse.Payload>>()

        for (displayItem in displayList) {
            if (displayItem is NotificationListItem.Item) {
//                val key = getMediaGroupKey(displayItem.payload)
                val key = displayItem.groupKey
                groupMap[key] = displayItem.clubbedItems.toMutableList()
            }
        }

        val t3 = System.currentTimeMillis()

        // ---------------------------------------------------------
        // Add new notifications to their groups
        // ---------------------------------------------------------
        val affectedKeys = mutableSetOf<String>()

        for (item in toAdd) {
//            val key = getMediaGroupKey(item)
            val key = getCachedMediaGroupKey(item)
            val group = groupMap.getOrPut(key) {
                mutableListOf()
            }
            group.add(item)
            affectedKeys.add(key)
        }

        val t4 = System.currentTimeMillis()

        // ---------------------------------------------------------
        // Create a NEW display list
        // Do NOT modify displayList yet
        // ---------------------------------------------------------
        val newDisplayList = displayList.toMutableList()

        for (key in affectedKeys) {

            val groupItems = groupMap[key] ?: continue

            val existingPosition =
                displayPositionByGroupKey[key]

//            val newDisplayItem = createDisplayItem(groupItems)
            val newDisplayItem = createDisplayItem(groupItems, key)

            if (existingPosition != null) {
                newDisplayList[existingPosition] = newDisplayItem
            } else {
                newDisplayList.add(newDisplayItem)
            }
        }

        val t5 = System.currentTimeMillis()

        // ---------------------------------------------------------
        // Keep newest notification groups first
        // ---------------------------------------------------------
//        newDisplayList.sortByDescending { displayItem ->
//            TimeUtils.parseDate(
//                (displayItem as NotificationListItem.Item)
//                    .payload
//                    .created_at
//            )?.time ?: 0L
//        }

        val t6 = System.currentTimeMillis()

        // ---------------------------------------------------------
        // Diff old displayList vs new displayList
        // ---------------------------------------------------------
        updateDisplayListWithDiff(newDisplayList)

        val t7 = System.currentTimeMillis()

        // ---------------------------------------------------------
        // Detailed performance log
        // ---------------------------------------------------------
        Log.d(
            "NotificationPerf",
            "BREAKDOWN | " +
                    "dedupe=${t1 - t0}ms | " +
                    "add=${t2 - t1}ms | " +
                    "buildGroups=${t3 - t2}ms | " +
                    "addGroups=${t4 - t3}ms | " +
                    "createItems=${t5 - t4}ms | " +
                    "sort=${t6 - t5}ms | " +
                    "diff=${t7 - t6}ms | " +
                    "TOTAL=${t7 - t0}ms"
        )

        // ---------------------------------------------------------
        // Existing summary log
        // ---------------------------------------------------------
        Log.d(
            "NotificationPerf",
            "updateList = ${t7 - t0}ms, " +
                    "added=${toAdd.size}, " +
                    "totalItems=${list.size}, " +
                    "displayItems=${displayList.size}, " +
                    "affectedGroups=${affectedKeys.size}"
        )
    }

//    fun updateList(newList: List<GetNotificationListResponse.Payload>) {
//
//        val startTime = System.currentTimeMillis()
//
//        val existingKeys = this.list.map { p ->
//            if (p.id != null && p.id != 0) {
//                "ID_${p.id}"
//            } else {
//                "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
//            }
//        }.toMutableSet()
//
//        val toAdd = newList.filter { p ->
//            val key = if (p.id != null && p.id != 0) {
//                "ID_${p.id}"
//            } else {
//                "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
//            }
//
//            existingKeys.add(key)
//        }
//
//        if (toAdd.isEmpty()) return
//
//        // Add new raw notifications
//        this.list.addAll(toAdd)
//
//        // ---------------------------------------------------------
//        // Build a map of existing display groups
//        // ---------------------------------------------------------
//        val groupMap = mutableMapOf<String, MutableList<GetNotificationListResponse.Payload>>()
//
//        for (displayItem in displayList) {
//            if (displayItem is NotificationListItem.Item) {
//                val key = getMediaGroupKey(displayItem.payload)
//
//                groupMap[key] = displayItem.clubbedItems.toMutableList()
//            }
//        }
//
//        // ---------------------------------------------------------
//        // Add newly received notifications to their groups
//        // ---------------------------------------------------------
//        val affectedKeys = mutableSetOf<String>()
//
//        for (item in toAdd) {
//
//            val key = getMediaGroupKey(item)
//
//            val group = groupMap.getOrPut(key) {
//                mutableListOf()
//            }
//
//            group.add(item)
//            affectedKeys.add(key)
//        }
//
//        // ---------------------------------------------------------
//        // Update only affected display items
//        // ---------------------------------------------------------
//        val changedPositions = mutableListOf<Int>()
//
////        for (key in affectedKeys) {
////            val groupItems = groupMap[key] ?: continue
////            val existingPosition = displayList.indexOfFirst { displayItem ->
////                displayItem is NotificationListItem.Item &&
////                        getMediaGroupKey(displayItem.payload) == key
////            }
////
////            val newDisplayItem = createDisplayItem(groupItems)
////            if (existingPosition >= 0) {
////                displayList[existingPosition] = newDisplayItem
////                changedPositions.add(existingPosition)
////            } else {
////                displayList.add(newDisplayItem)
////            }
////        }
//
//        for (key in affectedKeys) {
//            val groupItems = groupMap[key] ?: continue
//            val existingPosition = displayPositionByGroupKey[key]
//            val newDisplayItem = createDisplayItem(groupItems)
//            if (existingPosition != null) {
//                displayList[existingPosition] = newDisplayItem
//                changedPositions.add(existingPosition)
//            } else {
//                displayList.add(newDisplayItem)
//            }
//        }
//
//        // ---------------------------------------------------------
//        // Keep newest notification groups first
//        // ---------------------------------------------------------
//        displayList.sortByDescending { displayItem ->
//            TimeUtils.parseDate(
//                (displayItem as NotificationListItem.Item).payload.created_at
//            )?.time ?: 0L
//        }
//
//        displayPositionByGroupKey.clear()
//
//        displayList.forEachIndexed { index, displayItem ->
//            if (displayItem is NotificationListItem.Item) {
//                displayPositionByGroupKey[getMediaGroupKey(displayItem.payload)] = index
//            }
//        }
//
//        // ---------------------------------------------------------
//        // Notify only changed/new rows
//        // ---------------------------------------------------------
////        for (position in changedPositions.distinct()) {
////            notifyItemChanged(position)
////        }
//
//        // New groups may have been inserted.
//        // For this first test, refresh the final structure without
//        // rebuilding the complete notification list.
////        notifyDataSetChanged()
//
//        val finalDisplayList = displayList.toList()
//
//        updateDisplayListWithDiff(finalDisplayList)
//
//        val updateTime = System.currentTimeMillis() - startTime
//
//        Log.d(
//            "NotificationPerf",
//            "updateList = ${updateTime}ms, " +
//                    "added=${toAdd.size}, " +
//                    "totalItems=${list.size}, " +
//                    "displayItems=${displayList.size}, " +
//                    "affectedGroups=${affectedKeys.size}"
//        )
//    }



    private fun updateDisplayListWithDiff(newDisplayList: List<NotificationListItem>) {
        val oldList = displayList.toList()

        val diffCallback = object : DiffUtil.Callback() {

            override fun getOldListSize(): Int = oldList.size

            override fun getNewListSize(): Int = newDisplayList.size

//            override fun areItemsTheSame(
//                oldItemPosition: Int,
//                newItemPosition: Int
//            ): Boolean {
//                val oldItem = oldList[oldItemPosition]
//                val newItem = newDisplayList[newItemPosition]
//
//                if (oldItem !is NotificationListItem.Item ||
//                    newItem !is NotificationListItem.Item
//                ) {
//                    return false
//                }
//
//                return getMediaGroupKey(oldItem.payload) ==
//                        getMediaGroupKey(newItem.payload)
//            }

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val oldItem = oldList[oldItemPosition]
                val newItem = newDisplayList[newItemPosition]

                if (oldItem !is NotificationListItem.Item ||
                    newItem !is NotificationListItem.Item
                ) {
                    return false
                }

                return oldItem.groupKey == newItem.groupKey
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return oldList[oldItemPosition] == newDisplayList[newItemPosition]
            }
        }

        val diffResult = DiffUtil.calculateDiff(diffCallback)

        displayList.clear()
        displayList.addAll(newDisplayList)

        displayPositionByGroupKey.clear()

//        displayList.forEachIndexed { index, displayItem ->
//            if (displayItem is NotificationListItem.Item) {
//                displayPositionByGroupKey[getMediaGroupKey(displayItem.payload)] = index
//            }
//        }

        displayList.forEachIndexed { index, displayItem ->
            if (displayItem is NotificationListItem.Item) {
                displayPositionByGroupKey[displayItem.groupKey] = index
            }
        }

        diffResult.dispatchUpdatesTo(this)
    }

    private fun createDisplayItem(groupItems: MutableList<GetNotificationListResponse.Payload>, groupKey: String): NotificationListItem.Item {
        val primaryItem = groupItems.first()
        val distinctUsers = getDistinctUsers(groupItems)
        val othersCount = getOthersCount(primaryItem, distinctUsers)
        val timeText = TimeUtils.getRelativeTime(primaryItem.created_at)

        val formattedHtml = buildClubbedMessageHtml(
            primaryItem,
            groupItems,
            distinctUsers,
            timeText,
            othersCount
        )

        return NotificationListItem.Item(
            payload = primaryItem,
            clubbedItems = groupItems,
            distinctUsers = distinctUsers,
            groupCount = groupItems.size,
            formattedHtml = formattedHtml,
            othersCount = othersCount,
//            groupKey = getMediaGroupKey(primaryItem)
            groupKey = groupKey
        )
    }

    fun clearList() {
        this.list.clear()
        this.displayList.clear()
        notifyDataSetChanged()
    }

    fun updateCompleteNewList(newList: List<GetNotificationListResponse.Payload>) {
        this.list.clear()
        val seenKeys = mutableSetOf<String>()
        val distinctList = newList.filter { p ->
            val key = if (p.id != null && p.id != 0) "ID_${p.id}"
            else "RAW_${p.notification_type}_${p.getEffectiveSenderId()}_${p.getEffectiveUsername()}_${p.created_at}"
            seenKeys.add(key)
        }
        this.list.addAll(distinctList)
        rebuildDisplayList()
        notifyDataSetChanged()
    }

    fun getPayloadAt(position: Int): GetNotificationListResponse.Payload? {
        if (position in 0 until displayList.size) {
            val item = displayList[position]
            if (item is NotificationListItem.Item) {
                return item.payload
            }
        }
        return null
    }

    fun getClubbedItemsAt(position: Int): List<GetNotificationListResponse.Payload> {
        if (position in 0 until displayList.size) {
            val item = displayList[position]
            if (item is NotificationListItem.Item) {
                return item.clubbedItems
            }
        }
        return emptyList()
    }

    fun removeItemAt(position: Int): List<GetNotificationListResponse.Payload> {
        if (position in 0 until displayList.size) {
            val item = displayList[position]
            if (item is NotificationListItem.Item) {
                val removed = item.clubbedItems.toList()
                list.removeAll(removed)
                rebuildDisplayList()
                notifyDataSetChanged()
                return removed
            }
        }
        return emptyList()
    }

    fun getRawItemCount(): Int = list.size

    inner class ItemViewHolder(val binding: AdapterNotificationBinding) :
        RecyclerView.ViewHolder(binding.root)

    fun getNotificationIcon(payload: GetNotificationListResponse.Payload): Int {
        val nType = (payload.notification_type ?: "").uppercase()
        val msg = payload.message.lowercase()
        val title = (payload.title ?: "").lowercase()

        return when {
            // Like (Post, Reel, Story, etc.)
            nType in listOf("LIKE", "REEL_LIKE", "POST_LIKE", "STORY_LIKE") ||
                    msg.contains("liked") || msg.contains("like") || title.contains("like") -> {
                R.drawable.ic_notif_badge_like
            }
            // Comment or Reply
            nType in listOf("COMMENT", "COMMENT_REPLY", "POST_COMMENT", "REEL_COMMENT") ||
                    msg.contains("comment") || msg.contains("replied") || msg.contains("reply") ||
                    title.contains("comment") || title.contains("reply") -> {
                R.drawable.ic_notif_badge_comment
            }
            // Follow or Following
            nType in listOf("FOLLOW", "FOLLOWING", "FOLLOW_REQUEST") ||
                    msg.contains("follow") || msg.contains("following") || title.contains("follow") -> {
                R.drawable.ic_notif_badge_follow
            }
            // Gift
            nType in listOf("GIFT_RECEIVED", "GIFT") || msg.contains("gift") -> {
                R.drawable.ic_notif_badge_gift
            }
            // Call
            nType in listOf("INCOMING_CALL", "CALL_ENDED", "CALL") || msg.contains("call") -> {
                R.drawable.call_icon_white
            }
            else -> R.drawable.ic_notif_badge_like
        }
    }
}

class DrawableBackgroundSpan(
    context: Context,
    @DrawableRes drawableRes: Int,
    private val paddingHorizontalPx: Float = dpToPx(context, 6f),
    private val paddingVerticalPx: Float = dpToPx(context, 2f)
) : ReplacementSpan() {

    private val drawable: Drawable? = ContextCompat.getDrawable(context, drawableRes)

    companion object {
        fun dpToPx(context: Context, dp: Float): Float =
            dp * context.resources.displayMetrics.uiDensity
    }

    override fun getSize(
        paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?
    ): Int {
        val textWidth = paint.measureText(text, start, end)

        fm?.let {
            val paintFm = paint.fontMetricsInt
            it.ascent = paintFm.ascent - paddingVerticalPx.toInt()
            it.descent = paintFm.descent + paddingVerticalPx.toInt()
            if (it.ascent < it.top) it.top = it.ascent
            if (it.descent > it.bottom) it.bottom = it.descent
        }

        return Math.ceil((textWidth + paddingHorizontalPx * 2).toDouble()).toInt()
    }

    override fun draw(
        canvas: Canvas, text: CharSequence?, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint
    ) {
        val textWidth = paint.measureText(text, start, end)

        drawable?.setBounds(
            x.toInt(), top,
            Math.ceil((x + textWidth + paddingHorizontalPx * 2).toDouble()).toInt(),
            bottom
        )
        drawable?.draw(canvas)

        canvas.drawText(text ?: "", start, end, x + paddingHorizontalPx, y.toFloat(), paint)
    }
}

class PlainClickableSpan(
    private val onClickAction: () -> Unit
) : ClickableSpan() {
    override fun onClick(widget: View) = onClickAction()

    override fun updateDrawState(ds: TextPaint) {
        // Intentionally leave the paint untouched (no color, bold, or underline changes),
        // so measure and draw use the same paint as the DrawableBackgroundSpan
    }
}



class GradientPillSpan(
    context: Context,
    private val paddingHorizontalPx: Float = dp(context, 4f),
    private val paddingVerticalPx: Float = dp(context, 2f),
//    private val borderPx: Float = dp(context, 2f),
    private val borderPx: Float = dp(context, 1f),
    private val cornerPx: Float = dp(context, 8f),
    private val rightSafetyPx: Float = dp(context, 0f)   // reserved space outside the border
) : ReplacementSpan() {

    private val startColor = Color.parseColor("#3D6BFF")
    private val endColor = ContextCompat.getColor(context, R.color.theme)
    private val fillColor = ContextCompat.getColor(context, R.color.screen_background_black)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = borderPx
    }
    private val rect = RectF()

    companion object {
        fun dp(context: Context, value: Float): Float =
            value * context.resources.displayMetrics.uiDensity
    }

    override fun getSize(
        paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?
    ): Int {
        val textWidth = paint.measureText(text, start, end)

        fm?.let {
            val paintFm = paint.fontMetricsInt
            it.ascent = paintFm.ascent - paddingVerticalPx.toInt()
            it.descent = paintFm.descent + paddingVerticalPx.toInt()
            if (it.ascent < it.top) it.top = it.ascent
            if (it.descent > it.bottom) it.bottom = it.descent
        }

        return Math.ceil((textWidth + paddingHorizontalPx * 2 + rightSafetyPx).toDouble()).toInt()
    }

    override fun draw(
        canvas: Canvas, text: CharSequence?, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint
    ) {
        val textWidth = paint.measureText(text, start, end)
        val pillWidth = Math.ceil((textWidth + paddingHorizontalPx * 2).toDouble()).toFloat()

        // Stroke is centered on the path, so inset by half its width to keep it fully inside
        val half = borderPx / 2f
        rect.set(x + half, top + half, x + pillWidth - half, bottom - half)
        val radius = Math.min(cornerPx, rect.height() / 2f)

        // Same look as the layer-list: blue at bottom-right to theme at top-left (angle 135)
        strokePaint.shader = LinearGradient(
            x + pillWidth, bottom.toFloat(), x, top.toFloat(),
            startColor, endColor, Shader.TileMode.CLAMP
        )

        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        canvas.drawText(text ?: "", start, end, x + paddingHorizontalPx, y.toFloat(), paint)
    }
}
*/
