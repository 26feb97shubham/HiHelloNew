package com.app.hihlo.ui.home.adapter

import com.app.hihlo.utils.uiDensity
import android.content.Context
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.base.BaseRecyclerAdapter
import com.app.hihlo.databinding.ListItemCreatorBinding
import com.app.hihlo.model.home.response.Creator
import com.app.hihlo.utils.createPinkProgressDrawable
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.load.engine.DiskCacheStrategy

class CreatorAdapter(
    private val onSelected: (Int) -> Unit,
) : BaseRecyclerAdapter<ListItemCreatorBinding>() {

    private var creatorList: ArrayList<Creator> = ArrayList()

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long {
        return creatorList.getOrNull(position)?.creator_id?.toLong() ?: position.toLong()
    }

    override fun getLayoutId(): Int = R.layout.list_item_creator

    override fun getItemCount(): Int {
        return creatorList.size
    }

    override fun bind(binding: ListItemCreatorBinding, position: Int) {
        binding.apply {
            val context = binding.root.context
            val creator = creatorList[position]

            // Ajay (2026-12-09): a user with a cover photo shows that cover, in a box of the
            // cover's own ratio (1:1, 3:4 or 5:7), instead of their latest post / clip.
            // Own cover: kept on this phone (CoverStore). Others: only once the backend
            // sends creatorDetail.cover_photo (Ajay 2026-12-15); without one they keep the latest post.
            val cover = coverFor(context, creator)
            val layoutParams = binding.root.layoutParams
            layoutParams.height = if (cover != null) {
                (tileWidthPx(context) * cover.second).toInt()
            } else {
                // Deterministic height pattern so grid layout never jumps or flickers on re-bind
                when (position % 4) {
                    0 -> 230
                    1 -> 270
                    2 -> 240
                    else -> 210
                }.dpToPx(context)
            }
            binding.root.layoutParams = layoutParams

            creator.creatorDetail?.let { creatorDetail ->
                // Ajay 2026-12-15 (decision card "Khaali dark tile"): the tile picture is the
                // user's cover ONLY (creatorDetail.cover_photo, the same field the profile page
                // shows). No cover = EMPTY dark tile (card #1A1A1A) with just the chips and the
                // name pill: never the latest post, never an old is_cover post (image_type
                // "cover_photo"), never the DP. So Search and Profile always agree.
                val mainImage: Any? = cover?.first

                val avatarImage = when {
                    !creatorDetail.profile_image.isNullOrBlank() -> creatorDetail.profile_image
                    !creator.display_image.isNullOrBlank() -> creator.display_image
                    else -> null
                }?.split(",")?.firstOrNull()?.trim()

                val coverUrl = cover?.first as? String
                if (coverUrl != null && com.app.hihlo.utils.CoverSync.parseRatio(creator.coverRatio()) == null) {
                    // Server cover with no cover_ratio: load it WITHOUT a Glide crop (a crop would
                    // bake the tile size into the bitmap and hide the real ratio), read the
                    // picture's own size, and fit the tile to 1:1 / 3:4 / 5:7. ivImage's
                    // centerCrop scaleType still fills the tile on screen.
                    val creatorId = creator.creator_id
                    Glide.with(root.context)
                        .load(coverUrl)
                        .dontTransform()
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                            override fun onLoadFailed(
                                e: com.bumptech.glide.load.engine.GlideException?, model: Any?,
                                target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
                                isFirstResource: Boolean
                            ): Boolean = false

                            override fun onResourceReady(
                                resource: android.graphics.drawable.Drawable?, model: Any?,
                                target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
                                dataSource: com.bumptech.glide.load.DataSource?, isFirstResource: Boolean
                            ): Boolean {
                                val r = resource ?: return false
                                val known = com.app.hihlo.utils.CoverSync.measuredRatio(coverUrl)
                                val ratio = com.app.hihlo.utils.CoverSync
                                    .rememberMeasured(coverUrl, r.intrinsicWidth, r.intrinsicHeight) ?: return false
                                if (known == ratio) return false
                                // Still showing this creator? Then resize the tile to the cover's ratio.
                                root.post {
                                    val pos = holderPositionOf(creatorId)
                                    if (pos != androidx.recyclerview.widget.RecyclerView.NO_POSITION) notifyItemChanged(pos)
                                }
                                return false
                            }
                        })
                        .into(ivImage)
                } else if (mainImage != null) {
                    Glide.with(root.context)
                        .load(mainImage)
                        .centerCrop()
                       // .placeholder(R.drawable.profile_placeholder)
                       // .error(R.drawable.profile_placeholder)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .into(ivImage)
                } else {
                    // No cover: empty dark tile (the card's own #1A1A1A shows through).
                    Glide.with(root.context).clear(ivImage)
                    ivImage.setImageDrawable(null)
                }

                // Ajay (2026-12-15): topic shows at most 24 letters, then dots; the layout
                // keeps it left of the distance chip so that chip is never cut or overlapped.
                tvInterest.text = shortText(creatorDetail.interest_name, INTEREST_MAX_CHARS)

                // Ajay (2026-12-15): after the topic comes the distance ("3.2 km"). Until the
                // backend sends it, the chip keeps showing Online / Offline.
                val km = distanceText(creatorDetail.distance)
                ivDistance.isVisible = km != null
                ivOnlineStatusImage.isVisible = km == null
                if (km != null) {
                    tvOnline.text = km
                } else when (creatorDetail.user_live_status) {
                    "1" -> {
                        ivOnlineStatusImage.setImageResource(R.drawable.online_status_green)
                        tvOnline.text = "Online"
                    }

                    "2", "3" -> {
                        ivOnlineStatusImage.setImageResource(R.drawable.offline_status_red)
                        tvOnline.text = "Offline"
                    }
                }
                fitTopic(binding, context)

                if (!avatarImage.isNullOrBlank()) {
                    Glide.with(root.context)
                        .load(avatarImage)
                        .circleCrop()
                        .placeholder(R.drawable.profile_placeholder)
                        .error(R.drawable.profile_placeholder)
                        .priority(Priority.HIGH)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .into(ivCreatorPic)
                } else {
                    ivCreatorPic.setImageResource(R.drawable.profile_placeholder)
                }

                // Ajay (2026-12-14): at most 16 letters, then dots, then the blue tick.
                tvCreatorName.text = shortName(creatorDetail.name)
                fitNamePill(binding, context)
                verifiedNameTick.isVisible = creatorDetail.is_creator == 1
                tvCreatorLocation.text = com.app.hihlo.utils.PlaceName.pretty(creatorDetail.city + ", " + creatorDetail.country)
            }

            cvCreator.setOnClickListener {
                onSelected(creator.creator_id ?: 0)
            }
        }
    }

    /** Server distance -> "3.2 km" / "12 km"; null when there is none. */
    private fun distanceText(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty() || t.equals("null", true)) return null
        if (t.contains("km", true) || t.endsWith("m")) return t
        val d = t.toDoubleOrNull() ?: return t
        if (d < 0) return null
        return if (d < 10) String.format(java.util.Locale.US, "%.1f km", d) else "${d.toInt()} km"
    }

    /**
     * Ajay (2026-12-15): the whole topic (up to 24 letters) must show, with the distance chip
     * right after it. The topic chip gets the room left of the right chip; if the text is too
     * wide for it at 13sp, the text gets smaller (down to 9sp) instead of being cut early.
     */
    private fun fitTopic(binding: ListItemCreatorBinding, context: Context) {
        val res = context.resources
        val sdp = { id: Int -> res.getDimensionPixelSize(id) }
        val tile = tileWidthPx(context)
        binding.rightChip.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
        )
        val room = tile - binding.rightChip.measuredWidth -
            3 * sdp(com.intuit.sdp.R.dimen._2sdp) -          // tile edge, gap, tile edge
            2 * sdp(com.intuit.sdp.R.dimen._6sdp)            // topic chip padding
        fitTextToWidth(binding.tvInterest, room, TOPIC_MAX_SP, TOPIC_MIN_SP)
    }

    /** Largest text size from maxSp down to minSp at which the whole text fits in widthPx. */
    private fun fitTextToWidth(tv: android.widget.TextView, widthPx: Int, maxSp: Float, minSp: Float) {
        val dm = tv.resources.displayMetrics
        val paint = android.text.TextPaint(tv.paint)
        val text = tv.text?.toString().orEmpty()
        var sp = maxSp
        while (sp > minSp) {
            paint.textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, dm)
            if (paint.measureText(text) <= widthPx) break
            sp -= 0.5f
        }
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp.coerceAtLeast(minSp))
        tv.maxWidth = widthPx.coerceAtLeast(0)
    }

    /** "Naruto Uzumaki Namikaze" -> "Naruto Uzumaki N\u2026": 16 letters max, then dots. */
    private fun shortName(name: String?): String = shortText(name, NAME_MAX_CHARS)

    /** Trimmed text, cut to [max] letters and ended with dots when longer. */
    private fun shortText(text: String?, max: Int): String {
        val clean = text?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
        if (clean.length <= max) return clean
        return clean.take(max).trimEnd() + "\u2026"
    }

    /**
     * Pill fits inside the tile, and the name gets whatever is left after the DP, gaps,
     * tick and padding, so the tick always shows right after the dots (a very wide name
     * just ellipsizes a letter earlier instead of pushing the tick out).
     */
    private fun fitNamePill(binding: ListItemCreatorBinding, context: Context) {
        val res = context.resources
        val sdp = { id: Int -> res.getDimensionPixelSize(id) }
        val pillMax = tileWidthPx(context) - 2 * sdp(com.intuit.sdp.R.dimen._2sdp)
        binding.creatorPill.maxWidth = pillMax
        val fixed = sdp(com.intuit.sdp.R.dimen._3sdp) +   // pill start padding
            sdp(com.intuit.sdp.R.dimen._23sdp) +           // DP
            sdp(R.dimen.dp_6) +                             // gap DP -> name
            sdp(com.intuit.sdp.R.dimen._2sdp) +            // gap name -> tick
            sdp(com.intuit.sdp.R.dimen._8sdp) +            // tick
            sdp(com.intuit.sdp.R.dimen._6sdp)              // pill end padding
        val nameMax = (pillMax - fixed).coerceAtLeast(0)
        // Ajay (2026-12-15): all 16 letters + dots must show before the tick; a long name gets
        // a slightly smaller text instead of being cut after 12-13 letters.
        val nameSp = res.getDimension(R.dimen.creator_tile_name_text) / res.displayMetrics.scaledDensity
        fitTextToWidth(binding.tvCreatorName, nameMax, nameSp, NAME_MIN_SP)
        // City line shares the same width minus nothing extra (pin replaces the tick).
        binding.tvCreatorLocation.maxWidth = (nameMax + sdp(com.intuit.sdp.R.dimen._2sdp) +
            sdp(com.intuit.sdp.R.dimen._8sdp) - res.getDimensionPixelSize(R.dimen.creator_tile_pin) -
            (2.4f * res.displayMetrics.density).toInt()).coerceAtLeast(0)
    }

    private companion object {
        const val NAME_MAX_CHARS = 16
        const val INTEREST_MAX_CHARS = 24
        const val NAME_MIN_SP = 9f
        const val TOPIC_MAX_SP = 13f
        const val TOPIC_MIN_SP = 9f
    }

    /** Width of one card: half the grid (8dp list padding each side) minus the 8dp card margins. */
    private fun tileWidthPx(context: Context): Int {
        val dm = context.resources.displayMetrics
        return ((dm.widthPixels - 16 * dm.uiDensity) / 2f - 16 * dm.uiDensity).toInt()
    }

    /** Cover image (url or file) and its height / width ratio, or null when there is none. */
    private fun coverFor(context: Context, creator: Creator): Pair<Any, Float>? {
        // Your own card: the phone copy first (a cover you just picked may not be on the server yet).
        val myId = com.app.hihlo.preferences.Preferences
            .getCustomModelPreference<com.app.hihlo.ui.signUpToHome.LoginResponse>(context, com.app.hihlo.preferences.LOGIN_DATA)
            ?.payload?.userId?.toString()
        if (!myId.isNullOrBlank() && creator.creator_id?.toString() == myId) {
            com.app.hihlo.utils.CoverStore.load(context, myId)
                ?.takeIf { com.app.hihlo.utils.CoverSync.preferLocal(context, myId, it, creator.coverUrl()) }
                ?.let { return it.file to it.ratio.coerceIn(1f, 1.4f) }
        }
        // getNewCreatorsList (real response 2026-12-15): creatorDetail.cover_photo, https://
        // added when missing. cover_ratio is "" for now, so the height comes from the picture
        // once it is loaded (see bind), 1:1 until then.
        val remote = creator.coverUrl() ?: return null
        val ratio = com.app.hihlo.utils.CoverSync.parseRatio(creator.coverRatio())
            ?: com.app.hihlo.utils.CoverSync.measuredRatio(remote) ?: 1f
        return remote to ratio.coerceIn(1f, 1.4f)
    }

    /** Adapter position of a creator in the list, or NO_POSITION. */
    private fun holderPositionOf(creatorId: Int?): Int {
        if (creatorId == null) return androidx.recyclerview.widget.RecyclerView.NO_POSITION
        val i = creatorList.indexOfFirst { it.creator_id == creatorId }
        return if (i >= 0) i else androidx.recyclerview.widget.RecyclerView.NO_POSITION
    }

    fun Int.dpToPx(context: Context): Int {
        return (this * context.resources.displayMetrics.uiDensity).toInt()
    }

    fun addList(list: ArrayList<Creator>) {
        if (creatorList.isEmpty()) {
            creatorList.addAll(list)
            notifyDataSetChanged()
        } else {
            val start = creatorList.size
            creatorList.addAll(list)
            notifyItemRangeInserted(start, list.size)
        }
    }

    fun clearList() {
        creatorList.clear()
        notifyDataSetChanged()
    }
}