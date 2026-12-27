package com.app.hihlo.ui.profile.adapter

import android.content.Intent
import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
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

            // Row person (wallet-history API 2026-12-21): related_user_* / relatedUser = the OTHER
            // person (receiver on Sent, sender on Received), never the logged-in user's own.
            val kind = TxnInfo.kind(item)
            val isWithdrawal = kind == TxnKind.WITHDRAWAL
            val isPurchase = kind == TxnKind.PURCHASED
            val isCredit = item.transaction_type.equals("CREDIT", ignoreCase = true)
            val other = com.app.hihlo.utils.WalletCounterparty.resolve(root.context, item)
            val resolvedProfileImage = if (isWithdrawal || isPurchase) null else other.image

            name.text = TxnInfo.name(root.context, item)
            // "Sent · 4:06 pm, 27 Dec 2026" (Ajay 2026-12-27)
            val label = when {
                isWithdrawal -> if (TxnInfo.withdrawMethod(item) == "UPI") "UPI" else "Bank"
                isPurchase -> TxnInfo.action(item)
                isCredit -> "Received"
                else -> "Sent"
            }
            val formattedTime = CommonUtils.formatTime(
                item.created_at.toString(),
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "h:mm a, dd MMM yyyy"
            ).replace("AM", "am").replace("PM", "pm")
            time.text = "$label \u00B7 $formattedTime"

            // Avatar: the person's DP; purchases = coin, withdrawals = bank, both on a dark circle
            // (same as Transaction History); otherwise the placeholder.
            Glide.with(root.context).clear(userImage)
            userImage.setPadding(0, 0, 0, 0)
            userImage.scaleType = ImageView.ScaleType.CENTER_CROP
            when {
                resolvedProfileImage != null -> Glide.with(root.context)
                    .load(resolvedProfileImage)
                    .placeholder(progressDrawable)
                    .error(R.drawable.profile_placeholder)
                    .into(userImage)
                isPurchase -> {
                    showIcon(userImage, R.drawable.star_amount, com.intuit.sdp.R.dimen._5sdp)
                }
                isWithdrawal -> showIcon(userImage, R.drawable.ic_coins_bank, com.intuit.sdp.R.dimen._10sdp)
                else -> userImage.setImageResource(R.drawable.profile_placeholder)
            }

            // Small badge on the DP: green down arrow = coins in, red up arrow = coins out, plus = bought.
            transactionStatusIcon.setImageResource(
                when {
                    isPurchase -> R.drawable.ic_coins_badge_add
                    isCredit -> R.drawable.ic_coins_badge_in
                    else -> R.drawable.ic_coins_badge_out
                }
            )
            // Coin + signed amount on the right ("+1" green, "-5" red).
            val coins = AdapterRechargeCoins.formatCount(item.coins)
            noOfCoins.text = if (isCredit) "+$coins" else "-$coins"
            noOfCoins.setTextColor(if (isCredit) AdapterTransactionHistory.GREEN else AdapterTransactionHistory.RED)

            // Target user ID for redirection: the other person.
            val targetUserId = if (isWithdrawal || isPurchase) null else other.id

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

    private fun showIcon(view: ImageView, icon: Int, padding: Int) {
        val pad = view.resources.getDimensionPixelSize(padding)
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.setPadding(pad, pad, pad, pad)
        view.setImageResource(icon)
    }

    override fun getItemCount() = history.size

    inner class ViewHolder(val binding: AdapterWalletHistoryBinding) :
        RecyclerView.ViewHolder(binding.root)
}