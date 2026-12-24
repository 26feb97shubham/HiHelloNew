package com.app.hihlo.ui.chat.fragment

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentGiftDetailsBinding
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.ui.chat.ChatGift
import com.app.hihlo.ui.profile.fragment.ReportProblemFragment
import com.app.hihlo.utils.padForSystemBars
import com.bumptech.glide.Glide
import java.text.SimpleDateFormat
import java.util.Locale

/** Gift details (Ajay screenshot 2026-12-24): opened by "View details" on a gift card in a chat. */
class GiftDetailsFragment : Fragment() {

    companion object {
        private const val ARG_MESSAGE = "message"
        private const val ARG_MINE = "mine"
        private const val ARG_NAME = "name"
        private const val ARG_IMAGE = "image"
        private const val ARG_ONLINE = "online"

        /** [name], [image] and [online] are the other person in the chat. */
        fun args(message: Messages, mine: Boolean, name: String, image: String?, online: Boolean): Bundle =
            bundleOf(ARG_MESSAGE to message, ARG_MINE to mine, ARG_NAME to name, ARG_IMAGE to image, ARG_ONLINE to online)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentGiftDetailsBinding.inflate(inflater, container, false).also(::fill).root

    private fun fill(binding: FragmentGiftDetailsBinding) {
        binding.root.padForSystemBars()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }

        @Suppress("DEPRECATION")
        val message: Messages = requireArguments().getParcelable(ARG_MESSAGE) ?: return
        val gift = ChatGift.from(message)
        val mine = requireArguments().getBoolean(ARG_MINE)
        val sentAt = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).parse(message.time.orEmpty())
        }.getOrNull()
        val date = sentAt?.let { SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(it) }.orEmpty()
        val time = sentAt?.let { SimpleDateFormat("h:mm a", Locale.getDefault()).format(it).uppercase() }.orEmpty()

        binding.ivGift.setImageResource(gift.image)
        binding.tvGift.text = gift.title
        binding.tvCoins.text = gift.coins
        showPerson(binding.root.findViewById(R.id.personFrom), isMe = mine)
        showPerson(binding.root.findViewById(R.id.personTo), isMe = !mine)
        binding.tvDate.text = date
        binding.tvTime.text = time

        // Gifts sent before this page existed have no ID.
        binding.rowId.isVisible = gift.id.isNotEmpty()
        binding.lineId.isVisible = gift.id.isNotEmpty()
        binding.tvId.text = gift.id
        binding.rowId.setOnClickListener { copyId(gift.id) }

        binding.btnReport.setOnClickListener {
            val about = listOf(
                if (gift.id.isNotEmpty()) "Gift ID ${gift.id}" else "Gift (message ${message.messageId})",
                gift.title, "${gift.coins} coins", if (mine) "sent" else "received", "$date $time"
            ).joinToString(", ")
            findNavController().navigate(R.id.reportProblemFragment, ReportProblemFragment.giftArgs(about))
        }
    }

    private fun showPerson(view: View, isMe: Boolean) {
        view.findViewById<View>(R.id.personDp).isVisible = !isMe
        val name = view.findViewById<TextView>(R.id.personName)
        if (isMe) {
            name.setText(R.string.gift_you)
            return
        }
        val args = requireArguments()
        name.text = args.getString(ARG_NAME)
        Glide.with(this).load(args.getString(ARG_IMAGE)).placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder).circleCrop().into(view.findViewById<ImageView>(R.id.personImage))
        view.findViewById<ImageView>(R.id.personOnline).setImageResource(
            if (args.getBoolean(ARG_ONLINE)) R.drawable.online_status_green else R.drawable.offline_status_red
        )
    }

    private fun copyId(id: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Gift ID", id))
        // Android 13+ shows its own "copied" note.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(requireContext(), "Gift ID copied", Toast.LENGTH_SHORT).show()
        }
    }
}
