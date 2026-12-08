package com.app.hihlo.ui.profile.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.databinding.AdapterShowProfileDetailsBinding
import com.app.hihlo.model.staticModel.ProfileDetailModel

/** Profile details as pill chips (reference 2026-12-08). An item with image 0 has no icon. */
class ShowProfileDetailsAdapter(val list: List<ProfileDetailModel>): RecyclerView.Adapter<ShowProfileDetailsAdapter.ViewHolder>() {
    inner class ViewHolder(val binding:AdapterShowProfileDetailsBinding):RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShowProfileDetailsAdapter.ViewHolder {
        return ViewHolder(AdapterShowProfileDetailsBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int {
        return list.size
    }

    override fun onBindViewHolder(holder: ShowProfileDetailsAdapter.ViewHolder, position: Int) {
        holder.binding.apply {
            val item = list[position]
            image.isVisible = item.image != 0
            if (item.image != 0) image.setImageResource(item.image)
            title.text = item.title.trim()
        }
    }
}
