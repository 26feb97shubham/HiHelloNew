package com.app.hihlo.ui.profile.adapter

import com.app.hihlo.utils.uiDensity
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.databinding.DataBindingUtil
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterRechargeCoinsBinding
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.google.android.material.card.MaterialCardView

class AdapterRechargeCoins(
    var payload: List<RechargePackageListResponse.Payload>,
    val getSelectedCoins: (RechargePackageListResponse.Payload) -> Unit
) : RecyclerView.Adapter<AdapterRechargeCoins.ViewHolder>() {

    var selectedPosition = 0

    inner class ViewHolder(itemView: AdapterRechargeCoinsBinding) : RecyclerView.ViewHolder(itemView.root) {
        var binding: AdapterRechargeCoinsBinding = itemView
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(
            DataBindingUtil.inflate(
                LayoutInflater.from(parent.context),
                R.layout.adapter_recharge_coins,
                parent,
                false
            )
        )
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = payload[position]
        holder.binding.apply {
            coinNumber.text = item.coins.toString()

            // 1 Rupee per coin
            val priceInRupees = item.coins
            additionalAmountTag.text = "₹$priceInRupees"

            popularTag.isVisible = item.is_most_popular == 1

            val card = root as MaterialCardView
            if (position == selectedPosition) {
                card.strokeColor = ContextCompat.getColor(root.context, R.color.theme)
                card.strokeWidth = (2f * root.resources.displayMetrics.uiDensity).toInt()
            } else {
                card.strokeColor = ContextCompat.getColor(root.context, R.color.white_40)
                card.strokeWidth = (1f * root.resources.displayMetrics.uiDensity).toInt()
            }
            card.setCardBackgroundColor(ContextCompat.getColor(root.context, R.color.black_1c1c1c))

            root.setOnClickListener {
                val previous = selectedPosition
                selectedPosition = position
                notifyItemChanged(previous)
                notifyItemChanged(selectedPosition)

                getSelectedCoins(payload[position])
            }
        }
    }

    override fun getItemCount(): Int = payload.size
}
