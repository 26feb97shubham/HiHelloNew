package com.app.hihlo.imageVideoConverter

import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R

class FilterAdapter(
    private val filters: List<FilterItem>,
    private val onFilterSelected: (FilterItem) -> Unit
) : RecyclerView.Adapter<FilterAdapter.FilterViewHolder>() {

    private var thumbnail: android.graphics.Bitmap? = null

    fun updateThumbnail(bitmap: android.graphics.Bitmap?) {
        this.thumbnail = bitmap
        notifyDataSetChanged()
    }

    private var selectedIndex = 0

    inner class FilterViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivFilterPreview: ImageView = view.findViewById(R.id.ivFilterPreview)
        val tvFilterName: TextView = view.findViewById(R.id.tvFilterName)
        val vSelectionBorder: View = view.findViewById(R.id.vSelectionBorder)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FilterViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_filter, parent, false)
        return FilterViewHolder(view)
    }

    override fun onBindViewHolder(holder: FilterViewHolder, position: Int) {
        val filter = filters[position]
        holder.tvFilterName.text = filter.name
        
        if (thumbnail != null) {
            holder.ivFilterPreview.setImageBitmap(thumbnail)
        } else {
            holder.ivFilterPreview.setImageResource(R.drawable.placeholder_image)
        }

        if (filter.colorMatrix != null) {
            holder.ivFilterPreview.colorFilter = ColorMatrixColorFilter(filter.colorMatrix)
        } else {
            holder.ivFilterPreview.clearColorFilter()
        }

        // Highlight selected
        holder.vSelectionBorder.visibility = if (position == selectedIndex) View.VISIBLE else View.GONE

        holder.itemView.setOnClickListener {
            val oldIndex = selectedIndex
            selectedIndex = position
            notifyItemChanged(oldIndex)
            notifyItemChanged(selectedIndex)
            onFilterSelected(filter)
        }
    }

    override fun getItemCount() = filters.size
}
