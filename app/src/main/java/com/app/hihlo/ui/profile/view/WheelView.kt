package com.app.hihlo.ui.profile.view

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import kotlin.math.abs

/** One column of the date of birth sheet: five rows, the middle one is the chosen one. */
class WheelView(context: Context, private val rowHeight: Int, items: List<String>, start: Int) : RecyclerView(context) {

    /** Called when the wheel has stopped on another row. */
    var onSettled: (() -> Unit)? = null

    var selected = start.coerceIn(items.indices)
        private set

    private val manager = LinearLayoutManager(context)
    private val regular = ResourcesCompat.getFont(context, R.font.app_font_regular)
    private val bold = ResourcesCompat.getFont(context, R.font.app_font_bold)
    private var texts = items

    init {
        layoutManager = manager
        overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        setPadding(0, rowHeight * SIDE_ROWS, 0, rowHeight * SIDE_ROWS)
        itemAnimator = null
        adapter = Rows()
        manager.scrollToPositionWithOffset(selected, 0)
        LinearSnapHelper().attachToRecyclerView(this)
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = paintRows()
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == SCROLL_STATE_IDLE) onSettled?.invoke()
            }
        })
    }

    fun select(position: Int) {
        selected = position.coerceIn(texts.indices)
        manager.scrollToPositionWithOffset(selected, 0)
    }

    /** Other rows (the days of another month); keeps the chosen place when it still exists. */
    fun setItems(items: List<String>) {
        if (items == texts) return
        texts = items
        adapter?.notifyDataSetChanged()
        select(selected)
    }

    /** A finger on the wheel turns the wheel, it never drags the sheet. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        return super.dispatchTouchEvent(event)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        paintRows()
    }

    /** White and bold in the middle, greyer away from it. */
    private fun paintRows() {
        val middle = height / 2f
        var nearest = Float.MAX_VALUE
        for (i in 0 until childCount) {
            val row = getChildAt(i) as TextView
            val away = abs((row.top + row.bottom) / 2f - middle) / rowHeight
            row.setTextColor(
                if (away < 1f) ColorUtils.blendARGB(Color.WHITE, NEAR, away)
                else ColorUtils.blendARGB(NEAR, FAR, (away - 1f).coerceAtMost(1f))
            )
            val face = if (away < 0.5f) bold else regular
            if (row.typeface !== face) row.typeface = face
            if (away < nearest) {
                nearest = away
                getChildAdapterPosition(row).takeIf { it != NO_POSITION }?.let { selected = it }
            }
        }
    }

    private inner class Rows : Adapter<ViewHolder>() {
        override fun getItemCount() = texts.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val row = TextView(context).apply {
                layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight)
                gravity = Gravity.CENTER
                includeFontPadding = false
                maxLines = 1
                textSize = 16.2f
                typeface = regular
            }
            val holder = object : ViewHolder(row) {}
            row.setOnClickListener { smoothScrollBy(0, (row.top + row.bottom) / 2 - this@WheelView.height / 2) }
            return holder
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            (holder.itemView as TextView).text = texts[position]
        }
    }

    companion object {
        const val SIDE_ROWS = 2
        private val NEAR = Color.parseColor("#B9BABE")
        private val FAR = Color.parseColor("#77787C")
    }
}
