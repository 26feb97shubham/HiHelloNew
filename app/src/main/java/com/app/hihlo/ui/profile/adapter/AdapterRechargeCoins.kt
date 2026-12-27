package com.app.hihlo.ui.profile.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.databinding.DataBindingUtil
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterRechargeCoinsBinding
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import java.text.NumberFormat
import java.util.Locale

/**
 * Coin pack tiles (Ajay screenshots 2026-12-27): coin, "1,000", "₹1,000".
 * The selected tile is a lighter grey gradient with a light edge and a white check.
 * A tap selects the tile and reports it through [getSelectedCoins].
 */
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
            coinNumber.text = formatCount(item.coins)

            // 1 Rupee per coin
            tilePrice.text = "₹" + formatCount(item.coins)

            popularTag.isVisible = item.is_most_popular == 1

            val selected = position == selectedPosition
            tileCard.setBackgroundResource(
                if (selected) R.drawable.bg_wallet_tile_selected else R.drawable.bg_wallet_tile
            )
            tilePrice.setTextColor(if (selected) PRICE_SELECTED else PRICE)
            ivSelectedCheck.isVisible = selected

            root.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val previous = selectedPosition
                selectedPosition = pos
                notifyItemChanged(previous)
                notifyItemChanged(selectedPosition)

                getSelectedCoins(payload[pos])
            }
        }
    }

    override fun getItemCount(): Int = payload.size

    companion object {
        private val PRICE = Color.parseColor("#A7A8AC")
        private val PRICE_SELECTED = Color.parseColor("#D9DBE1")

        /** 1000 -> "1,000", 50000 -> "50,000". */
        fun formatCount(value: Int?): String =
            NumberFormat.getIntegerInstance(Locale.US).format(value ?: 0)
    }
}
