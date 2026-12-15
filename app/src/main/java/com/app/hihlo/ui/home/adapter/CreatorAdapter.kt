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
            // sends cover_photo (+ cover_ratio, Ajay 2026-12-14); without one they keep the latest post.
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
                // Robust image extraction
                val mainImage: Any? = cover?.first ?: when {
                    !creator.display_image.isNullOrBlank() -> creator.display_image
                    !creatorDetail.profile_image.isNullOrBlank() -> creatorDetail.profile_image
                    else -> null
                }?.split(",")?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }

                val avatarImage = when {
                    !creatorDetail.profile_image.isNullOrBlank() -> creatorDetail.profile_image
                    !creator.display_image.isNullOrBlank() -> creator.display_image
                    else -> null
                }?.split(",")?.firstOrNull()?.trim()

                if (mainImage != null) {
                    Glide.with(root.context)
                        .load(mainImage)
                        .centerCrop()
                       // .placeholder(R.drawable.profile_placeholder)
                       // .error(R.drawable.profile_placeholder)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .into(ivImage)
                } else {
                    ivImage.setImageResource(R.drawable.profile_placeholder)
                }

                // Ajay (2026-12-15): topic shows at most 24 letters, then dots; the layout
                // keeps it left of the distance chip so that chip is never cut or overlapped.
                tvInterest.text = shortText(creatorDetail.interest_name, INTEREST_MAX_CHARS)

                when (creatorDetail.user_live_status) {
                    "1" -> {
                        ivOnlineStatusImage.setImageResource(R.drawable.online_status_green)
                        tvOnline.text = "Online"
                    }

                    "2", "3" -> {
                        ivOnlineStatusImage.setImageResource(R.drawable.offline_status_red)
                        tvOnline.text = "Offline"
                    }
                }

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
        binding.tvCreatorName.maxWidth = nameMax
        // City line shares the same width minus nothing extra (pin replaces the tick).
        binding.tvCreatorLocation.maxWidth = (nameMax + sdp(com.intuit.sdp.R.dimen._2sdp) +
            sdp(com.intuit.sdp.R.dimen._8sdp) - res.getDimensionPixelSize(R.dimen.creator_tile_pin) -
            (2.4f * res.displayMetrics.density).toInt()).coerceAtLeast(0)
    }

    private companion object {
        const val NAME_MAX_CHARS = 16
        const val INTEREST_MAX_CHARS = 24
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
        // getNewCreatorsList: cover_photo (cover_image = old name), https:// added when missing.
        val remote = creator.coverUrl() ?: return null
        val ratio = com.app.hihlo.utils.CoverSync.parseRatio(creator.cover_ratio) ?: 1f
        return remote to ratio.coerceIn(1f, 1.4f)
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