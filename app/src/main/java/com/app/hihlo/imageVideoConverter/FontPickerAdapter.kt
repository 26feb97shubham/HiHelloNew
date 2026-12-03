package com.app.hihlo.imageVideoConverter

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R

data class FontItem(
    val name: String,
    val typeface: Typeface
)

class FontPickerAdapter(
    private val context: Context,
    private val fonts: List<FontItem>,
    initialIndex: Int = 0,
    private val onFontSelected: (FontItem) -> Unit
) : RecyclerView.Adapter<FontPickerAdapter.ViewHolder>() {

    var selectedIndex: Int = initialIndex
        private set

    fun setSelectedIndex(index: Int) {
        val prev = selectedIndex
        selectedIndex = index
        notifyItemChanged(prev)
        notifyItemChanged(selectedIndex)
    }

    fun setSelectedTypeface(typeface: Typeface?) {
        if (typeface == null) return
        val index = fonts.indexOfFirst { it.typeface == typeface }
        if (index >= 0 && index != selectedIndex) {
            val prev = selectedIndex
            selectedIndex = index
            notifyItemChanged(prev)
            notifyItemChanged(selectedIndex)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_font_picker, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val font = fonts[position]
        holder.tvFontName.text = font.name
        holder.tvFontName.typeface = font.typeface

        val isSelected = (position == selectedIndex)
        if (isSelected) {
            holder.tvFontName.setBackgroundResource(R.drawable.bg_font_pill_selected)
            holder.tvFontName.setTextColor(Color.BLACK)
        } else {
            holder.tvFontName.setBackgroundResource(R.drawable.bg_font_pill_unselected)
            holder.tvFontName.setTextColor(Color.WHITE)
        }

        holder.itemView.setOnClickListener {
            val prev = selectedIndex
            selectedIndex = holder.adapterPosition
            notifyItemChanged(prev)
            notifyItemChanged(selectedIndex)
            onFontSelected(font)
        }
    }

    override fun getItemCount(): Int = fonts.size

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvFontName: TextView = itemView.findViewById(R.id.tvFontName)
    }
}
