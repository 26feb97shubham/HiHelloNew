package com.app.hihlo.imageVideoConverter

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class StickerPickerBottomSheet : BottomSheetDialogFragment() {

    var onStickerSelected: ((String) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.bottom_sheet_sticker_picker, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val rvStickers = view.findViewById<RecyclerView>(R.id.rvStickers)
        val stickers = listOf("😀", "😂", "🥰", "😎", "🤔", "🔥", "✨", "🎉", "❤️", "👍", "👀", "💯")

        rvStickers.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val v = LayoutInflater.from(parent.context).inflate(R.layout.item_sticker, parent, false)
                return object : RecyclerView.ViewHolder(v) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val tvSticker = holder.itemView.findViewById<TextView>(R.id.tvSticker)
                val sticker = stickers[position]
                tvSticker.text = sticker
                
                holder.itemView.setOnClickListener {
                    onStickerSelected?.invoke(sticker)
                    dismiss()
                }
            }

            override fun getItemCount() = stickers.size
        }
    }
}
