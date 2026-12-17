package com.app.hihlo.ui.profile.fragment

import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentCallAvailabilityBinding
import com.app.hihlo.model.call_availability.CallAvailability
import com.app.hihlo.model.set_notification.SetNotificationRequest
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.ONLINE_STATUS
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.padForSystemBars
import kotlinx.coroutines.launch
import java.util.Locale

/** Switch for the Call Availability API. Flip to true once backend ships it (see CallAvailability). */
object CallAvailabilityApi {
    const val READY = false
}

/**
 * Call Availability page (Settings drawer > Call Availability), built to Ajay's screenshot
 * (2026-12-15).
 *
 * Saved today with APIs that already exist:
 *  - "Available for calls": get/set notification-settings audioCall + videoCall (the same on/off
 *    callers already respect, also on Call Settings). Off = both off; On = the previous per-type
 *    values come back (kept on this phone), or both on.
 *  - STATUS: POST live-status (1 Available, 3 Busy, 2 Do not disturb). Callers already can't call
 *    anyone whose status is not 1 ("User is offline now"). Busy = 3 and DND = 2 need backend
 *    confirmation (3 was only seen as "busy" in old commented code).
 * Not saved until backend adds call-availability (CallAvailabilityApi.READY = false):
 *  CALL HOURS, WHO CAN CALL ME, AUTO-REPLY. They can be set on the page, and Save says plainly
 *  that those parts are not saved yet; nothing is faked.
 */
class CallAvailabilityFragment : Fragment() {

    private lateinit var binding: FragmentCallAvailabilityBinding

    private enum class CallStatus(val liveStatusId: Int, val api: String) {
        AVAILABLE(1, "available"), BUSY(3, "busy"), DND(2, "dnd")
    }

    private enum class Who(val api: String) { EVERYONE("everyone"), FOLLOWERS("followers"), FOLLOWING("following") }

    private data class State(
        var available: Boolean = true,
        var status: CallStatus = CallStatus.AVAILABLE,
        var hoursOn: Boolean = false,
        var days: MutableSet<Int> = mutableSetOf(1, 2, 3, 4, 5, 6), // 1 = Monday .. 7 = Sunday
        var fromMin: Int = 10 * 60,
        var toMin: Int = 23 * 60,
        var who: Who = Who.EVERYONE,
        var replyOn: Boolean = false,
        var reply: String = DEFAULT_REPLY,
    )

    companion object {
        private const val DEFAULT_REPLY = "I am busy right now, will call you back soon."
        private const val PREFS = "call_availability"
        private const val KEY_STATUS = "status"
        private const val KEY_LAST_AUDIO = "last_audio"
        private const val KEY_LAST_VIDEO = "last_video"
        private val GREEN = Color.parseColor("#34C85A")
        private val GREY = Color.parseColor("#9C9BA0")
    }

    private val state = State()
    private var saved = State()
    private var serverAudio = 1
    private var serverVideo = 1

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentCallAvailabilityBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Inside the Call Settings pager (CallSettingsPagerFragment) the host draws the header +
        // tab bar and sits below the status bar: this page only keeps its content + nav-bar pad.
        val embedded = arguments?.getBoolean(CallSettingsPagerFragment.ARG_EMBEDDED) == true
        if (embedded) {
            binding.header.visibility = View.GONE
            binding.callTabs.root.visibility = View.GONE
            binding.root.padForSystemBars(top = false)
        } else {
            binding.root.padForSystemBars()
        }
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        if (!embedded) com.app.hihlo.utils.CallSettingsTabs.bind(this, binding.callTabs.root, ratesSelected = false)

        state.status = initialStatus()
        binding.etReply.setText(state.reply)
        saved = state.copy(days = state.days.toMutableSet())
        setUpClicks()
        render()
        load()
    }

    private fun prefs() = requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun token() = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken

    /** Online toggle in the drawer wins: "online" = Available, else the last Busy / DND picked here. */
    private fun initialStatus(): CallStatus {
        if (Preferences.getStringPreference(requireContext(), ONLINE_STATUS) == "online") return CallStatus.AVAILABLE
        return when (prefs().getString(KEY_STATUS, null)) {
            CallStatus.BUSY.api -> CallStatus.BUSY
            CallStatus.DND.api -> CallStatus.DND
            else -> CallStatus.DND
        }
    }

    private fun load() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val res = RetrofitBuilder.apiService.getNotificationSettings(token())
                if (res.status == 1) {
                    serverAudio = res.payload.audioCall.toIntOrNull() ?: 1
                    serverVideo = res.payload.videoCall.toIntOrNull() ?: 1
                    state.available = serverAudio == 1 || serverVideo == 1
                    saved.available = state.available
                }
            } catch (e: Exception) {
                Log.e("CallAvailability", "notification settings failed", e)
            }
            if (CallAvailabilityApi.READY) {
                try {
                    val res = RetrofitBuilder.apiService.getCallAvailability(token())
                    res.payload?.let { applyServer(it) }
                } catch (e: Exception) {
                    Log.e("CallAvailability", "call-availability failed", e)
                }
            }
            if (view != null) render()
        }
    }

    private fun applyServer(p: CallAvailability) {
        p.status?.let { s -> CallStatus.values().firstOrNull { it.api == s }?.let { state.status = it } }
        p.callHours?.let { h ->
            state.hoursOn = h.enabled == 1
            h.days?.let { state.days = it.filter { d -> d in 1..7 }.toMutableSet() }
            parseTime(h.from)?.let { state.fromMin = it }
            parseTime(h.to)?.let { state.toMin = it }
        }
        p.whoCanCall?.let { w -> Who.values().firstOrNull { it.api == w }?.let { state.who = it } }
        p.autoReply?.let { r ->
            state.replyOn = r.enabled == 1
            r.message?.takeIf { it.isNotBlank() }?.let { state.reply = it; binding.etReply.setText(it) }
        }
        saved = state.copy(days = state.days.toMutableSet())
    }

    private fun days(): List<TextView> = with(binding) { listOf(day0, day1, day2, day3, day4, day5, day6) }

    private fun setUpClicks() = with(binding) {
        swAvailable.setOnCheckedChangeListener { _, on -> state.available = on; render() }
        rowAvailable.setOnClickListener { swAvailable.toggle() }
        swHours.setOnCheckedChangeListener { _, on -> state.hoursOn = on; render() }
        rowHours.setOnClickListener { swHours.toggle() }
        swReply.setOnCheckedChangeListener { _, on -> state.replyOn = on; render() }
        rowReply.setOnClickListener { swReply.toggle() }

        segAvailable.setOnClickListener { state.status = CallStatus.AVAILABLE; render() }
        segBusy.setOnClickListener { state.status = CallStatus.BUSY; render() }
        segDnd.setOnClickListener { state.status = CallStatus.DND; render() }

        days().forEachIndexed { i, tv ->
            tv.setOnClickListener {
                if (!state.hoursOn) return@setOnClickListener
                val d = i + 1
                if (d in state.days) {
                    if (state.days.size > 1) state.days.remove(d) // at least one day stays on
                } else state.days.add(d)
                render()
            }
        }
        boxFrom.setOnClickListener { if (state.hoursOn) pickTime(state.fromMin) { state.fromMin = it; render() } }
        boxTo.setOnClickListener { if (state.hoursOn) pickTime(state.toMin) { state.toMin = it; render() } }

        whoEveryone.setOnClickListener { state.who = Who.EVERYONE; render() }
        whoFollowers.setOnClickListener { state.who = Who.FOLLOWERS; render() }
        whoFollowing.setOnClickListener { state.who = Who.FOLLOWING; render() }

        btnSave.setOnClickListener { save() }
    }

    private fun render() = with(binding) {
        if (swAvailable.isChecked != state.available) swAvailable.isChecked = state.available
        if (swHours.isChecked != state.hoursOn) swHours.isChecked = state.hoursOn
        if (swReply.isChecked != state.replyOn) swReply.isChecked = state.replyOn
        onLabel(tvAvailOn, state.available)
        onLabel(tvHoursOn, state.hoursOn)
        onLabel(tvReplyOn, state.replyOn)

        val segs = listOf(segAvailable to CallStatus.AVAILABLE, segBusy to CallStatus.BUSY, segDnd to CallStatus.DND)
        segs.forEach { (v, s) -> v.setBackgroundResource(if (state.status == s) R.drawable.bg_cx_blue_gradient_box else R.drawable.bg_cx_segment) }
        dotAvailable.setBackgroundResource(
            if (state.status == CallStatus.AVAILABLE) R.drawable.bg_cx_dot_available_on_blue else R.drawable.bg_cx_dot_green
        )

        days().forEachIndexed { i, tv ->
            val on = (i + 1) in state.days
            tv.setBackgroundResource(if (on) R.drawable.bg_cx_blue_gradient else R.drawable.bg_cx_day)
            tv.setTextColor(if (on) Color.WHITE else Color.parseColor("#C0BFC4"))
        }
        tvFrom.text = formatTime(state.fromMin)
        tvTo.text = formatTime(state.toMin)
        val hoursAlpha = if (state.hoursOn) 1f else 0.4f
        llDays.alpha = hoursAlpha
        llTimes.alpha = hoursAlpha

        listOf(whoEveryone to Who.EVERYONE, whoFollowers to Who.FOLLOWERS, whoFollowing to Who.FOLLOWING).forEach { (v, w) ->
            v.setBackgroundResource(if (state.who == w) R.drawable.bg_cx_blue_gradient else R.drawable.bg_cx_chip)
        }

        etReply.isEnabled = state.replyOn
        etReply.alpha = if (state.replyOn) 1f else 0.5f
    }

    private fun onLabel(tv: TextView, on: Boolean) {
        tv.text = if (on) "On" else "Off"
        tv.setTextColor(if (on) GREEN else GREY)
    }

    private fun pickTime(current: Int, done: (Int) -> Unit) {
        TimePickerDialog(requireContext(), { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, false).show()
    }

    private fun formatTime(min: Int): String {
        val h = min / 60
        val m = min % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(Locale.US, "%d:%02d %s", h12, m, if (h < 12) "AM" else "PM")
    }

    private fun parseTime(s: String?): Int? {
        val parts = s?.trim()?.split(":") ?: return null
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return (h * 60 + m).takeIf { h in 0..23 && m in 0..59 }
    }

    private fun hh(min: Int) = String.format(Locale.US, "%02d:%02d", min / 60, min % 60)

    private fun save() {
        state.reply = binding.etReply.text?.toString()?.trim().orEmpty().ifBlank { DEFAULT_REPLY }
        val availabilityChanged = state.available != saved.available
        val statusChanged = state.status != saved.status
        val extrasChanged = state.hoursOn != saved.hoursOn || state.days != saved.days ||
            state.fromMin != saved.fromMin || state.toMin != saved.toMin ||
            state.who != saved.who || state.replyOn != saved.replyOn || state.reply != saved.reply

        if (!availabilityChanged && !statusChanged && !extrasChanged) {
            findNavController().popBackStack()
            return
        }
        ProcessDialog.showDialog(requireContext(), true)
        viewLifecycleOwner.lifecycleScope.launch {
            var ok = true
            try {
                if (availabilityChanged) {
                    val request = if (state.available) {
                        SetNotificationRequest(
                            audioCall = prefs().getInt(KEY_LAST_AUDIO, 1),
                            videoCall = prefs().getInt(KEY_LAST_VIDEO, 1)
                        ).let { if (it.audioCall != 1 && it.videoCall != 1) SetNotificationRequest(audioCall = 1, videoCall = 1) else it }
                    } else {
                        prefs().edit().putInt(KEY_LAST_AUDIO, serverAudio).putInt(KEY_LAST_VIDEO, serverVideo).apply()
                        SetNotificationRequest(audioCall = 2, videoCall = 2)
                    }
                    val res = RetrofitBuilder.apiService.setNotifications(token(), request)
                    ok = ok && res.status == 1
                    if (res.status == 1) {
                        serverAudio = request.audioCall ?: serverAudio
                        serverVideo = request.videoCall ?: serverVideo
                    }
                }
                if (statusChanged) {
                    val res = RetrofitBuilder.apiService.updateLiveStatus(token(), state.status.liveStatusId)
                    if (res.status == 1) {
                        prefs().edit().putString(KEY_STATUS, state.status.api).apply()
                        Preferences.setStringPreference(
                            requireContext(), ONLINE_STATUS,
                            if (state.status == CallStatus.AVAILABLE) "online" else "offline"
                        )
                    } else ok = false
                }
                if (extrasChanged && CallAvailabilityApi.READY) {
                    val res = RetrofitBuilder.apiService.updateCallAvailability(token(), toRequest())
                    ok = ok && res.status == 1
                }
            } catch (e: Exception) {
                Log.e("CallAvailability", "save failed", e)
                ok = false
            }
            ProcessDialog.dismissDialog(true)
            if (view == null) return@launch
            when {
                !ok -> Toast.makeText(requireContext(), "Could not save, please try again", Toast.LENGTH_SHORT).show()
                extrasChanged && !CallAvailabilityApi.READY -> {
                    // Honest message: these three parts have no server support yet.
                    Toast.makeText(
                        requireContext(),
                        if (availabilityChanged || statusChanged)
                            "Saved. Call hours, Who can call me and Auto-reply are not saved yet (coming soon)."
                        else "Call hours, Who can call me and Auto-reply are coming soon. Nothing was changed.",
                        Toast.LENGTH_LONG
                    ).show()
                    findNavController().popBackStack()
                }
                else -> {
                    Toast.makeText(requireContext(), "Call availability saved", Toast.LENGTH_SHORT).show()
                    findNavController().popBackStack()
                }
            }
        }
    }

    private fun toRequest() = CallAvailability(
        availableForCalls = if (state.available) 1 else 0,
        status = state.status.api,
        callHours = CallAvailability.CallHours(
            enabled = if (state.hoursOn) 1 else 0,
            days = state.days.sorted(),
            from = hh(state.fromMin),
            to = hh(state.toMin)
        ),
        timezone = java.util.TimeZone.getDefault().id,
        whoCanCall = state.who.api,
        autoReply = CallAvailability.AutoReply(enabled = if (state.replyOn) 1 else 0, message = state.reply)
    )
}
