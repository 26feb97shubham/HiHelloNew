package com.app.hihlo.ui.chat.bottom_sheet

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.HiHloApplication
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemForwardChatBinding
import com.app.hihlo.databinding.SheetForwardMessageBinding
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.chat.ChatListRules
import com.app.hihlo.ui.chat.ForwardText
import com.app.hihlo.ui.chat.SocketChat
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.SolidSheet
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** "Forward to": the inbox chats, each with its own Send button. Message requests are left out. */
class ForwardMessageSheet : BottomSheetDialogFragment() {

    companion object {
        private const val TAG = "ForwardMessageSheet"
        private const val ARG_MESSAGE_ID = "messageId"
        private const val SHEET_COLOR = 0xFF1E1D24.toInt()
        private const val SCREEN_PART = 0.72f

        /** [messageId] is the server's id of the text. */
        fun show(manager: FragmentManager, messageId: Long) {
            if (manager.findFragmentByTag(TAG) != null) return
            ForwardMessageSheet().apply { arguments = bundleOf(ARG_MESSAGE_ID to messageId) }.show(manager, TAG)
        }
    }

    private enum class State(val label: String) { READY("Send"), SENDING("Sending\u2026"), SENT("Sent") }

    private var _binding: SheetForwardMessageBinding? = null
    private val states = HashMap<Int, State>()
    private var people: List<UserDetailsX> = emptyList()
    private val adapter = PeopleAdapter()

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val binding = SheetForwardMessageBinding.inflate(inflater, container, false)
        _binding = binding
        binding.sheetRoot.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * SCREEN_PART).toInt()
        )
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = _binding ?: return
        binding.chats.adapter = adapter
        binding.search.doAfterTextChanged { showPeople() }
        if (RTVariable.chat_recentList.isNotEmpty()) {
            people = peopleOf(RTVariable.chat_recentList)
            showPeople()
        } else {
            // The chat was opened from a notification or a profile, before the Chats tab.
            viewLifecycleOwner.lifecycleScope.launch {
                people = peopleOf(loadChats())
                showPeople()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.let {
            SolidSheet.apply(it, SHEET_COLOR, resources.getDimension(com.intuit.sdp.R.dimen._16sdp))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private suspend fun loadChats(): List<RecentChat> = try {
        val login = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload
        ApiRepository().getRecentChatApi("Bearer " + login?.authToken, type = "inbox").payload.recentChats
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "chats not loaded", e)
        emptyList()
    }

    /** Newest chat first, without people I can not write to. */
    private fun peopleOf(chats: List<RecentChat>): List<UserDetailsX> =
        SocketChat.withLatest(chats)
            .sortedByDescending { ChatListRules.parse(it.chatUpdatedAt)?.time ?: 0L }
            .mapNotNull { it.userDetails }
            .filter { it.id != null && it.blockStatus?.isBlocked != 1 }
            .distinctBy { it.id }

    private fun showPeople() {
        val binding = _binding ?: return
        val query = binding.search.text?.toString()?.trim().orEmpty()
        adapter.shown = people.filter {
            it.name.orEmpty().contains(query, ignoreCase = true) || it.username.orEmpty().contains(query, ignoreCase = true)
        }
        adapter.notifyDataSetChanged()
        binding.empty.isVisible = adapter.shown.isEmpty()
    }

    private fun forward(person: UserDetailsX) {
        val id = person.id ?: return
        val messageId = arguments?.getLong(ARG_MESSAGE_ID) ?: return
        if (states[id] != null && states[id] != State.READY) return
        setState(id, State.SENDING)
        // Goes on when the sheet is closed.
        SocketChat.scope.launch {
            try {
                ForwardText.send(messageId, person)
                setState(id, State.SENT)
            } catch (e: SocketChat.SendException) {
                setState(id, State.READY)
                Toast.makeText(HiHloApplication.appContext, e.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setState(personId: Int, state: State) {
        states[personId] = state
        if (_binding == null) return
        val position = adapter.shown.indexOfFirst { it.id == personId }
        // The payload redraws the row in place, without the fade.
        if (position >= 0) adapter.notifyItemChanged(position, state)
    }

    private inner class PeopleAdapter : RecyclerView.Adapter<PeopleAdapter.Row>() {
        var shown: List<UserDetailsX> = emptyList()

        inner class Row(val binding: ItemForwardChatBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Row(ItemForwardChatBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = shown.size

        override fun onBindViewHolder(holder: Row, position: Int) {
            val person = shown[position]
            holder.binding.apply {
                name.text = person.name?.takeIf { it.isNotBlank() } ?: person.username.orEmpty()
                tick.isVisible = person.isCreator == 1
                username.text = person.username?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                Glide.with(root).load(person.profileImage ?: person.profile_image)
                    .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
                    .dontAnimate().into(image)
                val state = states[person.id] ?: State.READY
                send.text = state.label
                send.setBackgroundResource(if (state == State.READY) R.drawable.bg_cx_pink_pill else R.drawable.bg_cx_gray_pill)
                send.setOnClickListener { forward(person) }
            }
        }
    }
}
