package com.app.hihlo.ui.home.adapter

import com.app.hihlo.utils.uiDensity
import android.content.Context
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.base.BaseRecyclerAdapter
import com.app.hihlo.databinding.ListItemCreatorBinding
import com.app.hihlo.model.home.response.Creator
import com.app.hihlo.utils.CreatorDistance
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
                    // Ajay 2026-12-18 (Search cover zoomed after refresh): NO Glide centerCrop here.
                    // Glide reads the tile size from the view as it is right now. On a refresh the
                    // tile is a recycled one that still has the OLD tile's height (the new height
                    // is only applied on the next layout), so Glide cut the cover to the wrong
                    // shape and the ImageView's centerCrop then cut it again = zoomed cover.
                    // Now the picture keeps its own shape and ONLY the ImageView's centerCrop
                    // fits it to the tile, so it looks the same on first open, refresh and return.
                    Glide.with(root.context)
                        .load(mainImage)
                        .dontTransform()
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .into(ivImage)
                } else {
                    // No cover: empty dark tile (the card's own #1A1A1A shows through).
                    Glide.with(root.context).clear(ivImage)
                    ivImage.setImageDrawable(null)
                }

                // Ajay (2026-12-15): topic shows at most 24 letters, then dots; the layout
                // keeps it left of the distance chip so that chip is never cut or overlapped.
                // Ajay (2026-12-16): a blank topic (null, empty, only spaces, or the text "null")
                // shows NO pill at all. INVISIBLE, not GONE: the km chip takes its height and
                // top from this chip, so it stays exactly where it is and nothing on the tile moves.
                val topic = shortText(creatorDetail.interest_name, INTEREST_MAX_CHARS)
                val hasTopic = topic.isNotEmpty() &&
                    !topic.equals("null", ignoreCase = true) &&
                    !topic.equals("undefined", ignoreCase = true)
                tvInterest.text = if (hasTopic) topic else ""
                interestChip.visibility = if (hasTopic) android.view.View.VISIBLE else android.view.View.INVISIBLE

                // Ajay (2026-12-15, his screenshot): the top-right chip is ALWAYS the distance
                // (arrow + "3.2 km"); online / offline is ONLY the dot on the DP. Server distance
                // first; until the backend sends it, the phone works it out from my profile city
                // to theirs (CreatorDistance). Nothing known (same city, no city) = no chip at
                // all rather than a made-up number; the topic then gets the whole row.
                val km = CreatorDistance.serverText(creatorDetail.distance)
                    ?: CreatorDistance.cityText(context, creatorDetail.city, creatorDetail.country) {
                        val pos = holderPositionOf(creator.creator_id)
                        if (pos != androidx.recyclerview.widget.RecyclerView.NO_POSITION) notifyItemChanged(pos)
                    }
                rightChip.isVisible = km != null
                tvOnline.text = km.orEmpty()
                ivCreatorOnlineDot.setImageResource(
                    if (creatorDetail.user_live_status == "1") R.drawable.online_status_green
                    else R.drawable.offline_status_red
                )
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

    /**
     * Ajay (2026-12-15): topic at the fixed size of his screenshot (never shrunk), at most 24
     * letters then dots, and only in the room left of the km chip, so that chip always shows.
     */
    private fun fitTopic(binding: ListItemCreatorBinding, context: Context) {
        val res = context.resources
        val sdp = { id: Int -> res.getDimensionPixelSize(id) }
        val tile = tileWidthPx(context)
        val chipW = if (binding.rightChip.isVisible) {
            binding.rightChip.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
            )
            binding.rightChip.measuredWidth + sdp(com.intuit.sdp.R.dimen._2sdp)   // chip + gap
        } else 0
        val room = tile - chipW -
            2 * sdp(com.intuit.sdp.R.dimen._2sdp) -          // tile edges
            2 * sdp(R.dimen.creator_topic_pad_h)             // topic chip padding
        binding.tvInterest.maxWidth = room.coerceAtLeast(0)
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
            sdp(R.dimen.creator_pill_dp) +                  // DP
            sdp(com.intuit.sdp.R.dimen._5sdp) +            // gap DP -> name
            sdp(R.dimen.creator_tick_gap) +                 // gap name -> tick
            sdp(com.intuit.sdp.R.dimen._8sdp) +            // tick
            sdp(com.intuit.sdp.R.dimen._5sdp)              // pill end padding
        val nameMax = (pillMax - fixed).coerceAtLeast(0)
        // Ajay (2026-12-15): fixed size from his screenshot, never shrunk; a name wider than
        // the pill ends with dots and the tick still sits right after them.
        binding.tvCreatorName.maxWidth = nameMax
        // City line: same width, the pin takes the tick's place.
        binding.tvCreatorLocation.maxWidth = (nameMax + sdp(R.dimen.creator_tick_gap) +
            sdp(com.intuit.sdp.R.dimen._8sdp) - res.getDimensionPixelSize(R.dimen.creator_tile_pin) -
            sdp(com.intuit.sdp.R.dimen._2sdp)).coerceAtLeast(0)
    }

    private companion object {
        const val NAME_MAX_CHARS = 16
        const val INTEREST_MAX_CHARS = 24
    }

    /** Width of one card: half the grid (minus its side padding) minus the card's own margins. */
    private fun tileWidthPx(context: Context): Int {
        val res = context.resources
        val pad = res.getDimensionPixelSize(R.dimen.creator_grid_pad)
        val margin = res.getDimensionPixelSize(R.dimen.creator_card_margin)
        return ((res.displayMetrics.widthPixels - 2 * pad) / 2f - 2 * margin).toInt()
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