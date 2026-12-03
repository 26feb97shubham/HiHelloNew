package com.app.hihlo.ui.profile.adapter

import android.content.Context
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.utils.ProfileLinkItem
import com.app.hihlo.utils.SocialLinkPrefs
import com.bumptech.glide.Glide

class SocialCarouselAdapter(
    private val context: Context,
    private var items: List<ProfileLinkItem> = emptyList(),
    private val onItemClick: (ProfileLinkItem) -> Unit
) : RecyclerView.Adapter<SocialCarouselAdapter.CarouselViewHolder>() {

    fun updateList(newItems: List<ProfileLinkItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CarouselViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_social_carousel_icon, parent, false)
        return CarouselViewHolder(view)
    }

    override fun onBindViewHolder(holder: CarouselViewHolder, position: Int) {
        val item = items[position]
        holder.bind(item)
    }

    override fun getItemCount(): Int = items.size

    inner class CarouselViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val iconCard: CardView = itemView.findViewById(R.id.iconCard)
        private val ivPlatformIcon: ImageView = itemView.findViewById(R.id.ivPlatformIcon)
        private val ivCustomImage: ImageView = itemView.findViewById(R.id.ivCustomImage)

        fun bind(item: ProfileLinkItem) {
            if (item.customImageUri != null) {
                iconCard.setCardBackgroundColor(0xFF222222.toInt())
                ivPlatformIcon.visibility = View.GONE
                ivCustomImage.visibility = View.VISIBLE
                Glide.with(context)
                    .load(Uri.parse(item.customImageUri))
                    .centerCrop()
                    .into(ivCustomImage)
            } else {
                ivCustomImage.visibility = View.GONE
                ivPlatformIcon.visibility = View.VISIBLE
                val meta = SocialLinkPrefs.getPlatformMeta(item.iconType)
                iconCard.setCardBackgroundColor(meta.bgColor)
                ivPlatformIcon.setImageResource(meta.iconRes)
                if (meta.isDarkIcon) {
                    ivPlatformIcon.setColorFilter(0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                } else {
                    ivPlatformIcon.setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                }
            }

            itemView.setOnClickListener {
                onItemClick(item)
            }
        }
    }
}
