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

            val resolvedProfileImage = when {
                isWithdrawal -> item.user_profile_image?.takeIf { it.isNotBlank() }
                isCredit -> {
                    // Coins received from another user
                    item.from_user_profile_image?.takeIf { it.isNotBlank() }
                        ?: item.user_profile_image?.takeIf { it.isNotBlank() }
                        ?: item.receiver_profile_image?.takeIf { it.isNotBlank() }
                }
                else -> {
                    // Coins given/sent to another user
                    item.to_user_profile_image?.takeIf { it.isNotBlank() }
                        ?: item.receiver_profile_image?.takeIf { it.isNotBlank() }
                        ?: item.recipient_profile_image?.takeIf { it.isNotBlank() }
                        ?: item.user_profile_image?.takeIf { it.isNotBlank() }
                }
            }

            val resolvedUserName = when {
                isWithdrawal -> item.user_name?.takeIf { it.isNotBlank() } ?: "Withdrawal"
                isCredit -> {
                    item.from_user_name?.takeIf { it.isNotBlank() }
                        ?: item.user_name?.takeIf { it.isNotBlank() }
                        ?: item.receiver_name?.takeIf { it.isNotBlank() }
                        ?: user.name ?: "User"
                }
                else -> {
                    item.to_user_name?.takeIf { it.isNotBlank() }
                        ?: item.receiver_name?.takeIf { it.isNotBlank() }
                        ?: item.recipient_name?.takeIf { it.isNotBlank() }
                        ?: item.user_name?.takeIf { it.isNotBlank() }
                        ?: user.name ?: "User"
                }
            }

            name.text = resolvedUserName
            time.text = CommonUtils.formatTime(
                item.created_at.toString(),
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "h:mm a, dd MMM yyyy"
            )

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

            noOfCoins.text = (item.coins ?: 0).toString()

            when (item.transaction_source) {
                "WITHDRAWAL" -> {
                    Glide.with(root.context).load(R.drawable.withdraw_icon).into(transactionStatusIcon)
                    when (item.transaction_type) {
                        "CREDIT" -> {
                            Glide.with(root.context).load(R.drawable.plus_icon_green).into(minusPlusIcon)
                        }
                        "DEBIT" -> {
                            Glide.with(root.context).load(R.drawable.minus_icon_orange).into(minusPlusIcon)
                        }
                    }
                }
                "GIFT" -> {
                    Glide.with(root.context).load(R.drawable.ic_gift_thick_white).into(transactionStatusIcon)
                    when (item.transaction_type) {
                        "CREDIT" -> {
                            Glide.with(root.context).load(R.drawable.plus_icon_green).into(minusPlusIcon)
                        }
                        "DEBIT" -> {
                            Glide.with(root.context).load(R.drawable.minus_icon_orange).into(minusPlusIcon)
                        }
                    }
                }
                else -> {
                    when (item.transaction_type) {
                        "CREDIT" -> {
                            Glide.with(root.context).load(R.drawable.credit_arrow_green).into(transactionStatusIcon)
                            Glide.with(root.context).load(R.drawable.plus_icon_green).into(minusPlusIcon)
                        }
                        "DEBIT" -> {
                            Glide.with(root.context).load(R.drawable.debit_arrow_orange).into(transactionStatusIcon)
                            Glide.with(root.context).load(R.drawable.minus_icon_orange).into(minusPlusIcon)
                        }
                    }
                }
            }

            // Target user ID for redirection
            val targetUserId = when {
                isWithdrawal -> null
                !item.receiver_id.isNullOrBlank() -> item.receiver_id
                !item.recipient_id.isNullOrBlank() -> item.recipient_id
                !item.caller_id.isNullOrBlank() -> item.caller_id
                !item.sender_id.isNullOrBlank() -> item.sender_id
                item.user_id != null && item.user_id != 0 -> item.user_id.toString()
                else -> null
            }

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