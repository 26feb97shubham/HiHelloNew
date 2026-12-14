package com.app.hihlo.ui.profile.adapter

import android.content.Intent
import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterWalletHistoryBinding
import com.app.hihlo.model.wallet_history.WalletHistoryResponse
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.createPinkProgressDrawable
import com.bumptech.glide.Glide

class AdapterWalletHistory(
    val history: List<WalletHistoryResponse.Payload.History>,
    val user: WalletHistoryResponse.Payload.User,
    val onUserClick: ((userId: String) -> Unit)? = null
) : RecyclerView.Adapter<AdapterWalletHistory.ViewHolder>() {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ViewHolder {
        return ViewHolder(
            AdapterWalletHistoryBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
        )
    }

    override fun onBindViewHolder(
        holder: ViewHolder,
        position: Int
    ) {
        val item = history[position]

        holder.binding.apply {
            val progressDrawable = root.context.createPinkProgressDrawable()

            // Resolve target user name and profile DP
            val isWithdrawal = item.transaction_source.equals("WITHDRAWAL", ignoreCase = true)
            val isCredit = item.transaction_type.equals("CREDIT", ignoreCase = true)

            // The OTHER person (Ajay 2026-12-14): receiver for "Sent", sender for "Received";
            // never the logged-in user's own name / DP.
            val other = com.app.hihlo.utils.WalletCounterparty.resolve(root.context, item)
            val resolvedProfileImage = if (isWithdrawal) null else other.image
            val resolvedUserName = when {
                isWithdrawal -> "Withdrawal"
                other.name != null -> other.name
                item.transaction_source.equals("GIFT", ignoreCase = true) ->
                    if (isCredit) "Gift received" else "Gift sent"
                else -> if (isCredit) "Coins received" else "Coins sent"
            }

            name.text = resolvedUserName
            // Wallet reference (Ajay 2026-12-14): "Received  -  5:34 pm, 12 Dec 2026"
            val label = when {
                isWithdrawal -> "Withdrawal"
                isCredit -> "Received"
                else -> "Sent"
            }
            val formattedTime = CommonUtils.formatTime(
                item.created_at.toString(),
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "h:mm a, dd MMM yyyy"
            ).replace("AM", "am").replace("PM", "pm")
            time.text = "$label  \u2022  $formattedTime"

            if (resolvedProfileImage != null) {
                Glide.with(root.context)
                    .load(resolvedProfileImage)
                    .placeholder(progressDrawable)
                    .error(R.drawable.profile_placeholder)
                    .into(userImage)
            } else if (isWithdrawal) {
                userImage.setImageResource(R.drawable.withdraw_icon)
            } else {
                userImage.setImageResource(R.drawable.profile_placeholder)
            }

            // Small badge on the DP: green down arrow = coins in, red up arrow = coins out.
            transactionStatusIcon.setImageResource(
                if (isCredit) R.drawable.ic_wallet_badge_credit else R.drawable.ic_wallet_badge_debit
            )
            // Coin + signed amount on the right ("+1" green, "-5" red).
            minusPlusIcon.setImageResource(R.drawable.star_amount)
            val coins = item.coins ?: 0
            noOfCoins.text = if (isCredit) "+$coins" else "-$coins"
            noOfCoins.setTextColor(
                android.graphics.Color.parseColor(if (isCredit) "#52C069" else "#EE5D62")
            )

            // Target user ID for redirection: the other person.
            val targetUserId = if (isWithdrawal) null else other.id

            val clickListener = {
                if (!targetUserId.isNullOrBlank()) {
                    if (onUserClick != null) {
                        onUserClick.invoke(targetUserId)
                    } else {
                        val intent = Intent(root.context, HomeActivity::class.java).apply {
                            putExtra("navigate_to_profile", true)
                            putExtra("profile_user_id", targetUserId)
                            putExtra("profile_from", "wallet")
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        root.context.startActivity(intent)
                    }
                }
            }

            userImageCardView.setOnClickListener { clickListener() }
            nameLayout.setOnClickListener { clickListener() }
            root.setOnClickListener { clickListener() }
        }
    }

    override fun getItemCount() = history.size

    inner class ViewHolder(val binding: AdapterWalletHistoryBinding) :
        RecyclerView.ViewHolder(binding.root)
}