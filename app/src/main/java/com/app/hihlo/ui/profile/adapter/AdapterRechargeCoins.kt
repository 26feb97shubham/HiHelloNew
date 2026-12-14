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
 * Coin pack tiles (Wallet, Ajay reference 2026-12-14): coin, "1,000", "coins", price strip.
 * The selected tile gets a blue-to-pink border, a pink check and a gradient price strip.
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

            // Bigger packs get a bigger coin (reference: 25-100 small ... 15,000+ largest).
            val coinSizeRes = when {
                item.coins <= 100 -> com.intuit.sdp.R.dimen._18sdp
                item.coins <= 1000 -> com.intuit.sdp.R.dimen._20sdp
                item.coins <= 10000 -> com.intuit.sdp.R.dimen._22sdp
                else -> com.intuit.sdp.R.dimen._24sdp
            }
            val coinSize = root.resources.getDimensionPixelSize(coinSizeRes)
            ivCoinIcon.layoutParams = ivCoinIcon.layoutParams.apply {
                width = coinSize
                height = coinSize
            }

            // 1 Rupee per coin
            additionalAmountTag.text = "₹" + formatCount(item.coins)

            popularTag.isVisible = item.is_most_popular == 1

            val selected = position == selectedPosition
            tileCard.setBackgroundResource(
                if (selected) R.drawable.bg_wallet_tile_selected else R.drawable.bg_wallet_tile
            )
            additionalAmountTag.setBackgroundResource(
                if (selected) R.drawable.bg_wallet_tile_price_selected else R.drawable.bg_wallet_tile_price
            )
            additionalAmountTag.setTextColor(if (selected) Color.WHITE else PRICE_BLUE)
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
        private val PRICE_BLUE = Color.parseColor("#A6D8FB")

        /** 1000 -> "1,000", 50000 -> "50,000". */
        fun formatCount(value: Int?): String =
            NumberFormat.getIntegerInstance(Locale.US).format(value ?: 0)
    }
}
