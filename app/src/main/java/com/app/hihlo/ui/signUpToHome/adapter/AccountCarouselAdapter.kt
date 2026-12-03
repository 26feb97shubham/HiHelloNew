package com.app.hihlo.ui.signUpToHome.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemAccountCarouselCardBinding
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide

class AccountCarouselAdapter(
    private var accountList: MutableList<LoginResponse>,
    private val onItemClick: (LoginResponse) -> Unit = {},
    private val onRemoveClick: (LoginResponse, Int) -> Unit
) : RecyclerView.Adapter<AccountCarouselAdapter.AccountViewHolder>() {

    inner class AccountViewHolder(val binding: ItemAccountCarouselCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(account: LoginResponse) {
            binding.root.setOnClickListener {
                onItemClick(account)
            }
            val payload = account.payload
            val displayName = when {
                !payload?.fullName.isNullOrBlank() -> payload?.fullName
                !payload?.name.isNullOrBlank() -> payload?.name
                !payload?.username.isNullOrBlank() -> payload?.username
                else -> "User"
            }
            binding.tvFullName.text = displayName

            val handle = when {
                !payload?.username.isNullOrBlank() -> {
                    val u = payload.username!!.trim()
                    if (u.startsWith("@")) u else "@$u"
                }
                !payload?.userName.isNullOrBlank() -> {
                    val u = payload.userName!!.trim()
                    if (u.startsWith("@")) u else "@$u"
                }
                !payload?.email.isNullOrBlank() -> payload.email
                else -> ""
            }
            binding.tvUsername.text = handle

            val profileImg = payload?.profileImage
            if (!profileImg.isNullOrEmpty()) {
                Glide.with(binding.ivAvatar.context)
                    .load(profileImg)
                    .circleCrop()
                    .placeholder(R.drawable.profile_placeholder)
                    .error(R.drawable.profile_placeholder)
                    .into(binding.ivAvatar)
            } else {
                binding.ivAvatar.setImageResource(R.drawable.profile_placeholder)
            }

            binding.tvRemoveAccount.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < accountList.size) {
                    onRemoveClick(accountList[pos], pos)
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AccountViewHolder {
        val binding = ItemAccountCarouselCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AccountViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AccountViewHolder, position: Int) {
        holder.bind(accountList[position])
    }

    override fun getItemCount(): Int = accountList.size

    fun updateList(newList: List<LoginResponse>) {
        accountList = newList.toMutableList()
        notifyDataSetChanged()
    }

    fun getItem(position: Int): LoginResponse? {
        return if (position in 0 until accountList.size) accountList[position] else null
    }
}
