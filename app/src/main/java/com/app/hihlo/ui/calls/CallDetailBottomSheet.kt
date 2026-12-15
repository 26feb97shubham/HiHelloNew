package com.app.hihlo.ui.calls

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.app.hihlo.R
import com.app.hihlo.databinding.SheetCallDetailBinding
import com.app.hihlo.model.call_history.CallHistoryResponse.Call
import com.app.hihlo.ui.profile.adapter.CallInfo
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.gson.Gson

/**
 * Call detail sheet (Ajay screenshot 2026-12-15): opened by tapping a row on either Call History
 * page. Shows who, what kind of call, date & time, duration, rate, status and coins, with
 * "Report call" (the app's report sheet for that person) and "Call again" (CallAgain).
 * Flush to the screen bottom through the shared SheetChrome hook (all BottomSheetDialogFragments).
 */
class CallDetailBottomSheet : BottomSheetDialogFragment() {

    companion object {
        private const val ARG_CALL = "call_json"

        /** Shows the sheet from [host] (its child fragment manager, so Call again can navigate). */
        fun show(host: Fragment, call: Call) {
            CallDetailBottomSheet().apply {
                arguments = bundleOf(ARG_CALL to Gson().toJson(call))
            }.show(host.childFragmentManager, "CallDetailBottomSheet")
        }

        private val GREEN = Color.parseColor("#4CB86A")
        private val RED = Color.parseColor("#EA7273")
        private val BLUE = Color.parseColor("#76B5FC")
        private val GREY = Color.parseColor("#CFD0D5")
    }

    private lateinit var binding: SheetCallDetailBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = SheetCallDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.let { d ->
            d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
                sheet.setBackgroundColor(Color.TRANSPARENT)
                BottomSheetBehavior.from(sheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val call = arguments?.getString(ARG_CALL)?.let {
            try { Gson().fromJson(it, Call::class.java) } catch (_: Exception) { null }
        }
        if (call == null) {
            dismissAllowingStateLoss()
            return
        }
        bind(call)
    }

    private fun bind(c: Call) {
        val user = c.otherUser
        val video = CallInfo.isVideo(c)
        val status = CallInfo.status(c)
        val missed = CallInfo.isMissed(c)

        Glide.with(binding.ivDp).load(user?.profileImage).placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder).into(binding.ivDp)
        binding.ivDot.isVisible = user?.liveStatus != null
        binding.ivDot.setImageResource(if (user?.liveStatus == "1") R.drawable.online_status_green else R.drawable.offline_status_red)
        binding.tvName.text = user?.name?.takeIf { it.isNotBlank() } ?: user?.username.orEmpty()
        binding.ivTick.isVisible = user?.isVerified == 1

        val kind = if (video) "video call" else "audio call"
        binding.tvKind.text = when {
            missed -> "Missed $kind"
            CallInfo.isOutgoing(c) -> "Outgoing $kind"
            else -> "Incoming $kind"
        }
        binding.tvKind.setTextColor(if (missed) RED else GREEN)

        val date = CallInfo.date(c)
        binding.tvDateTime.text = listOf(TxnInfo.dayLabel(date).takeIf { date != null }, TxnInfo.time(date))
            .filter { !it.isNullOrBlank() }.joinToString(", ")

        val secs = c.durationSeconds ?: 0L
        binding.tvDuration.text = if (secs > 0) longDuration(secs) else "—"

        val rate = c.ratePerMin
        binding.rowRate.isVisible = rate != null
        binding.divRate.isVisible = rate != null
        binding.tvRate.text = "${rate ?: 0} coins / min"

        val (label, color) = when {
            c.refunded == true -> "Refunded" to BLUE
            status == "completed" -> "Completed" to GREEN
            status == "missed" -> "Missed" to RED
            status == "declined" || status == "rejected" -> "Declined" to GREY
            status == "failed" -> "Failed" to RED
            else -> (status.replaceFirstChar { it.uppercase() }.ifBlank { "—" }) to GREY
        }
        binding.tvStatus.text = label
        binding.tvStatus.setTextColor(color)

        val coins = c.coins ?: 0L
        binding.rowCoins.isVisible = coins != 0L
        binding.divCoins.isVisible = coins != 0L
        binding.tvCoinsLabel.text = if (coins > 0) "You earned" else "You spent"
        binding.tvCoins.text = (if (coins > 0) "+" else "-") + CallInfo.number(kotlin.math.abs(coins))
        binding.tvCoins.setTextColor(if (coins > 0) Color.parseColor("#3BBA63") else Color.parseColor("#E06F6E"))

        binding.ivCallAgain.setImageResource(if (video) R.drawable.ic_cx_video else R.drawable.ic_cx_phone)
        binding.btnCallAgain.setOnClickListener {
            val host = parentFragment ?: return@setOnClickListener
            dismiss()
            CallAgain.start(host, user?.id, video)
        }
        binding.btnReport.setOnClickListener {
            val id = user?.id ?: return@setOnClickListener
            val sheet = BlockFlagBottomSheet()
            sheet.arguments = Bundle().apply {
                putString("screen", "flag")
                putString("userId", id.toString())
            }
            sheet.onBlockSuccessful = { sheet.dismiss() }
            dismiss()
            sheet.show(parentFragmentManager, "FlagBottomSheet")
        }
    }

    /** "12 min 30 sec", "45 sec", "1 hr 5 min". */
    private fun longDuration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "$h hr $m min"
            m > 0 -> "$m min $s sec"
            else -> "$s sec"
        }
    }
}
