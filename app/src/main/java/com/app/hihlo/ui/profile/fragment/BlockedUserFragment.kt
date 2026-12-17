package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentBlockedUserBinding
import com.app.hihlo.model.blocked_userlist.BlockedUsersResponse.Payload.BlockedUser
import com.app.hihlo.model.unblock_user.request.UnblockUserRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.view_model.BlockedUserViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.TimeUtils
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars
import com.bumptech.glide.Glide

/**
 * Blocked Users (Account Settings > Blocked Users, Safety Center > Blocked accounts), rebuilt
 * to Ajay's screenshots (2026-12-17).
 *
 * Data: GET blocked-users (name, username, profile image, live status, creator flag,
 * createdAt = when you blocked them). Unblock: POST unblock-user after the app's usual
 * confirm popup; the card leaves the list at once, then the list is read again.
 * Search filters by name / username on the phone. Tap a card = open that profile.
 * Nothing shows until the first answer (no empty-then-list flash).
 */
class BlockedUserFragment : Fragment() {

    private lateinit var binding: FragmentBlockedUserBinding
    private val viewModel: BlockedUserViewModel by viewModels()

    private var all: List<BlockedUser> = emptyList()
    private val adapter = Adapter()

    private val token get() =
        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentBlockedUserBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        binding.backButton.setOnClickListener { handleBack() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })
        binding.rcvBlockedUsers.layoutManager = LinearLayoutManager(requireContext())
        binding.rcvBlockedUsers.itemAnimator = null
        binding.rcvBlockedUsers.adapter = adapter
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = render()
        })
        setObservers()
        viewModel.hitBlockedUsersDataApi(token)
    }

    private fun setObservers() {
        viewModel.getBlockedUsersLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) {
                all = it.data.payload.blockedUsers.orEmpty()
                render()
            } else if (it.status == Status.SUCCESS || it.status == Status.ERROR) {
                if (all.isEmpty()) render()
            }
        }
        viewModel.getUnblockUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        viewModel.hitBlockedUsersDataApi(token)
                    } else {
                        Toast.makeText(requireContext(), it.data?.message ?: "Could not unblock, try again", Toast.LENGTH_SHORT).show()
                        viewModel.hitBlockedUsersDataApi(token)
                    }
                }
                Status.ERROR -> {
                    Toast.makeText(requireContext(), "Could not unblock, try again", Toast.LENGTH_SHORT).show()
                    viewModel.hitBlockedUsersDataApi(token)
                }
                Status.LOADING -> Unit
            }
        }
    }

    private fun render() {
        if (!isAdded) return
        val empty = all.isEmpty()
        binding.noBlockId.isVisible = empty
        binding.listBox.visibility = if (empty) View.GONE else View.VISIBLE
        if (empty) return
        binding.tvCount.text = "${all.size} BLOCKED"
        val q = binding.etSearch.text?.toString()?.trim()?.trimStart('@')?.lowercase().orEmpty()
        val shown = if (q.isEmpty()) all else all.filter {
            it.userDetails.name.orEmpty().lowercase().contains(q) ||
                it.userDetails.username.orEmpty().lowercase().contains(q)
        }
        binding.tvNoMatch.isVisible = shown.isEmpty()
        adapter.submit(shown)
    }

    private fun confirmUnblock(user: BlockedUser) {
        showCustomDialogWithBinding(requireContext(), "Are you sure you want to unblock this user?",
            onYes = {
                // Card leaves at once; the server list follows.
                all = all.filterNot { it.blockedUserId == user.blockedUserId }
                render()
                viewModel.hitUnblockUserApi(token, UnblockUserRequest(unblockId = user.blockedUserId))
            },
            onNo = {}
        )
    }

    private fun openProfile(userId: String) {
        val bundle = Bundle().apply {
            putString("isMyProfile", "0")
            putString("userId", userId)
            putString("from", "blocked")
        }
        try {
            findNavController().navigate(R.id.profileFragment, bundle)
        } catch (e: Exception) {
            (activity as? HomeActivity)?.getNavController()?.navigate(R.id.profileFragment, bundle)
        }
    }

    private fun handleBack() {
        val nav = try { findNavController() } catch (e: Exception) { (activity as? HomeActivity)?.getNavController() }
        if (nav?.popBackStack() != true) {
            (activity as? HomeActivity)?.popBackToHome() ?: activity?.finish()
        }
    }

    /** "Blocked 2 days ago" from createdAt; empty when the server sends no date. */
    private fun blockedAgo(createdAt: String?): String {
        val d = TimeUtils.parseDate(createdAt) ?: return ""
        val sec = ((System.currentTimeMillis() - d.time) / 1000).coerceAtLeast(0)
        val min = sec / 60; val hr = min / 60; val day = hr / 24
        fun p(n: Long, unit: String) = "$n $unit" + (if (n == 1L) "" else "s") + " ago"
        val ago = when {
            min < 1 -> "just now"
            hr < 1 -> p(min, "minute")
            day < 1 -> p(hr, "hour")
            day < 7 -> p(day, "day")
            day < 30 -> p(day / 7, "week")
            day < 365 -> p(day / 30, "month")
            else -> p(day / 365, "year")
        }
        return "Blocked $ago"
    }

    private inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        private var items: List<BlockedUser> = emptyList()

        fun submit(list: List<BlockedUser>) {
            items = list
            notifyDataSetChanged()
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val dp: ImageView = v.findViewById(R.id.ivDp)
            val online: ImageView = v.findViewById(R.id.ivOnline)
            val name: TextView = v.findViewById(R.id.tvName)
            val tick: ImageView = v.findViewById(R.id.ivTick)
            val username: TextView = v.findViewById(R.id.tvUsername)
            val whenText: TextView = v.findViewById(R.id.tvWhen)
            val unblock: View = v.findViewById(R.id.btnUnblock)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_blocked_user_card, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val b = items[position]
            val u = b.userDetails
            Glide.with(h.dp).load(u.profileImage ?: u.profile_image).circleCrop()
                .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(h.dp)
            h.online.isVisible = (u.userLiveStatus ?: u.user_live_status) == "1"
            h.name.text = u.name?.takeIf { it.isNotBlank() } ?: u.username.orEmpty()
            h.tick.isVisible = u.isCreator == 2
            val un = u.username?.trim()?.trimStart('@').orEmpty()
            h.username.text = if (un.isEmpty()) "" else "@$un"
            h.username.isVisible = un.isNotEmpty()
            val ago = blockedAgo(b.createdAt)
            h.whenText.text = ago
            h.whenText.isVisible = ago.isNotEmpty()
            h.unblock.setOnClickListener { confirmUnblock(b) }
            h.itemView.setOnClickListener { openProfile(b.blockedUserId) }
        }
    }
}
