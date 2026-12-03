package com.app.hihlo.ui.home.adapter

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

            val layoutParams = binding.root.layoutParams
            // Deterministic height pattern so grid layout never jumps or flickers on re-bind
            val deterministicHeight = when (position % 4) {
                0 -> 230
                1 -> 270
                2 -> 240
                else -> 210
            }
            layoutParams.height = deterministicHeight.dpToPx(context)
            binding.root.layoutParams = layoutParams

            creator.creatorDetail?.let { creatorDetail ->
                // Robust image extraction
                val mainImage = when {
                    !creator.display_image.isNullOrBlank() -> creator.display_image
                    !creatorDetail.profile_image.isNullOrBlank() -> creatorDetail.profile_image
                    else -> null
                }?.split(",")?.firstOrNull()?.trim()

                val avatarImage = when {
                    !creatorDetail.profile_image.isNullOrBlank() -> creatorDetail.profile_image
                    !creator.display_image.isNullOrBlank() -> creator.display_image
                    else -> null
                }?.split(",")?.firstOrNull()?.trim()

                if (!mainImage.isNullOrBlank()) {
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

                tvInterest.text = creatorDetail.interest_name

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

                tvCreatorName.text = creatorDetail.name
                verifiedNameTick.isVisible = creatorDetail.is_creator == 1
                tvCreatorLocation.text = creatorDetail.city + ", " + creatorDetail.country
            }

            cvCreator.setOnClickListener {
                onSelected(creator.creator_id ?: 0)
            }
        }
    }

    fun Int.dpToPx(context: Context): Int {
        return (this * context.resources.displayMetrics.density).toInt()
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