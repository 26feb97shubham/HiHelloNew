package com.app.hihlo.imageVideoConverter

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R

class ColorPagesAdapter(
    private val context: Context,
    private val pages: List<List<Int>>,
    var selectedColor: Int,
    private val onColorSelected: (Int) -> Unit
) : RecyclerView.Adapter<ColorPagesAdapter.PageViewHolder>() {

    fun updateSelectedColor(color: Int) {
        selectedColor = color
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val recyclerView = RecyclerView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            layoutManager = GridLayoutManager(context, 9)
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        return PageViewHolder(recyclerView)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        val pageColors = pages[position]
        holder.recyclerView.adapter = SinglePageColorAdapter(pageColors)
    }

    override fun getItemCount(): Int = pages.size

    class PageViewHolder(val recyclerView: RecyclerView) : RecyclerView.ViewHolder(recyclerView)

    private inner class SinglePageColorAdapter(
        private val colors: List<Int>
    ) : RecyclerView.Adapter<SinglePageColorAdapter.ColorViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ColorViewHolder {
            val view = LayoutInflater.from(context).inflate(R.layout.item_color_picker, parent, false)
            return ColorViewHolder(view)
        }

        override fun onBindViewHolder(holder: ColorViewHolder, position: Int) {
            val color = colors[position]
            holder.colorView.backgroundTintList = ColorStateList.valueOf(color)

            val isSelected = (color == selectedColor)
            holder.colorBorder.visibility = if (isSelected) View.VISIBLE else View.GONE

            holder.itemView.setOnClickListener {
                selectedColor = color
                this@ColorPagesAdapter.notifyDataSetChanged()
                onColorSelected(color)
            }
        }

        override fun getItemCount(): Int = colors.size

        inner class ColorViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val colorView: View = itemView.findViewById(R.id.colorView)
            val colorBorder: View = itemView.findViewById(R.id.colorBorder)
        }
    }
}
