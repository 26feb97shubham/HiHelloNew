package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentCallSettingsBinding
import com.app.hihlo.databinding.LayoutCallRateCardBinding
import com.app.hihlo.model.set_notification.SetNotificationRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars

/**
 * Call Settings page (Settings drawer > Call Settings), built to Ajay's screenshot (2026-12-15).
 * Replaces the old two-picker dialog in ProfileSettingFragment.
 *
 * Server wiring (same APIs the old dialog used):
 *  - on/off:  GET get-notification-settings (audioCall / videoCall "1" = on) and
 *             set-notification-settings with audioCall / videoCall = 1 (on) or 2 (off).
 *  - rates:   POST update-charges (audioCallPrice, videoCallPrice); current values come from the
 *             saved login payload (audio_call_charges / video_call_charges), updated on success.
 * Nothing is sent until Save Changes, and only the parts that changed.
 */
class CallSettingsFragment : Fragment() {

    companion object {
        const val MIN_RATE = 5
        const val MAX_RATE = 500
        /** Step for the minus / plus buttons. */
        const val STEP = 5
        /** Preset chips, 5 per row, in screenshot order. */
        val PRESETS = listOf(5, 10, 15, 20, 25, 30, 40, 50, 75, 100, 150, 200, 300, 400, 500)
        private const val DEFAULT_AUDIO = 10
        private const val DEFAULT_VIDEO = 25
    }

    private lateinit var binding: FragmentCallSettingsBinding
    private val viewModel: GetProfileViewModel by viewModels()

    /** State of one card (audio or video). */
    private class CardState(var enabled: Boolean, var rate: Int) {
        var savedEnabled = enabled
        var savedRate = rate
        val chips = mutableListOf<TextView>()
    }

    private lateinit var audio: CardState
    private lateinit var video: CardState

    /** Save in progress: rates first, then on/off. */
    private var pendingToggleRequest: SetNotificationRequest? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentCallSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar, Save above the nav bar (shared helper, PR 162).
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

        val payload = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload
        audio = CardState(true, clamp(payload?.audio_call_charges ?: DEFAULT_AUDIO))
        video = CardState(true, clamp(payload?.video_call_charges ?: DEFAULT_VIDEO))

        setUpCard(binding.cardAudio, audio, isVideo = false)
        setUpCard(binding.cardVideo, video, isVideo = true)

        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        if (!embedded) com.app.hihlo.utils.CallSettingsTabs.bind(this, binding.callTabs.root, ratesSelected = true)
        binding.btnSave.setOnClickListener { save() }

        setObservers()
        viewModel.hitGetPushNotificationApi(token())
    }

    private fun token() = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
        requireContext(), LOGIN_DATA
    )?.payload?.authToken

    private fun clamp(v: Int) = v.coerceIn(MIN_RATE, MAX_RATE)

    private fun setUpCard(card: LayoutCallRateCardBinding, state: CardState, isVideo: Boolean) {
        card.tvTitle.text = if (isVideo) "Video Call" else "Audio Call"
        card.tvSubtitle.text = if (isVideo) "Incoming video calls" else "Incoming audio calls"
        card.ivIcon.setImageResource(if (isVideo) R.drawable.ic_cs_video else R.drawable.ic_cs_phone)
        card.flIconTile.setBackgroundResource(if (isVideo) R.drawable.bg_cs_tile_video else R.drawable.bg_cs_tile_audio)
        card.tvRange.text = "$MIN_RATE \u2013 $MAX_RATE coins"

        buildPresets(card, state)

        card.swEnabled.setOnCheckedChangeListener { _, checked ->
            state.enabled = checked
            render(card, state)
        }
        card.ivMinus.setOnClickListener { setRate(card, state, stepDown(state.rate)) }
        card.ivPlus.setOnClickListener { setRate(card, state, stepUp(state.rate)) }
        render(card, state)
    }

    private fun stepUp(v: Int) = clamp((v / STEP + 1) * STEP)
    private fun stepDown(v: Int) = clamp(if (v % STEP != 0) v / STEP * STEP else v - STEP)

    private fun setRate(card: LayoutCallRateCardBinding, state: CardState, value: Int) {
        state.rate = clamp(value)
        render(card, state)
    }

    private fun buildPresets(card: LayoutCallRateCardBinding, state: CardState) {
        val ctx = requireContext()
        val res = ctx.resources
        val chipH = res.getDimensionPixelSize(com.intuit.sdp.R.dimen._22sdp)
        val gap = res.getDimensionPixelSize(com.intuit.sdp.R.dimen._4sdp)
        val font = ResourcesCompat.getFont(ctx, R.font.app_font_bold)
        card.llPresets.removeAllViews()
        state.chips.clear()
        PRESETS.chunked(5).forEachIndexed { rowIndex, rowValues ->
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            rowValues.forEachIndexed { i, value ->
                val chip = TextView(ctx).apply {
                    text = value.toString()
                    tag = value
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    maxLines = 1
                    typeface = font
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(0xFFFFFFFF.toInt())
                    setBackgroundResource(R.drawable.bg_cs_chip)
                    setOnClickListener { setRate(card, state, value) }
                }
                state.chips.add(chip)
                row.addView(chip, LinearLayout.LayoutParams(0, chipH, 1f).apply {
                    if (i > 0) marginStart = gap
                })
            }
            card.llPresets.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (rowIndex > 0) topMargin = gap })
        }
    }

    private fun render(card: LayoutCallRateCardBinding, state: CardState) {
        if (card.swEnabled.isChecked != state.enabled) card.swEnabled.isChecked = state.enabled
        card.tvState.text = if (state.enabled) "ON" else "OFF"
        card.tvState.setTextColor(if (state.enabled) 0xFF34C85A.toInt() else 0xFFB2B0BB.toInt())
        card.tvRate.text = state.rate.toString()
        // OFF card: coin and number dimmed (screenshot), rate can still be edited.
        card.ivCoin.alpha = if (state.enabled) 1f else 0.6f
        card.tvRate.alpha = if (state.enabled) 1f else 0.9f
        card.ivMinus.isEnabled = state.rate > MIN_RATE
        card.ivPlus.isEnabled = state.rate < MAX_RATE
        card.ivMinus.alpha = if (card.ivMinus.isEnabled) 1f else 0.4f
        card.ivPlus.alpha = if (card.ivPlus.isEnabled) 1f else 0.4f
        state.chips.forEach { it.isSelected = it.tag == state.rate }
    }

    private fun save() {
        val ratesChanged = audio.rate != audio.savedRate || video.rate != video.savedRate
        val togglesChanged = audio.enabled != audio.savedEnabled || video.enabled != video.savedEnabled
        if (!ratesChanged && !togglesChanged) {
            findNavController().popBackStack()
            return
        }
        pendingToggleRequest = if (togglesChanged) SetNotificationRequest(
            audioCall = if (audio.enabled) 1 else 2,
            videoCall = if (video.enabled) 1 else 2,
        ) else null
        if (ratesChanged) {
            viewModel.hitUpdateCoinsApi(token(), audio.rate.toString(), video.rate.toString())
        } else {
            sendToggles()
        }
    }

    private fun sendToggles() {
        val request = pendingToggleRequest ?: return finishSaved()
        viewModel.hitSetPushNotificationApi(token(), request)
    }

    private fun finishSaved() {
        pendingToggleRequest = null
        ProcessDialog.dismissDialog(true)
        Toast.makeText(requireContext(), "Call settings saved", Toast.LENGTH_SHORT).show()
        findNavController().popBackStack()
    }

    private fun fail(message: String?) {
        pendingToggleRequest = null
        ProcessDialog.dismissDialog(true)
        Toast.makeText(
            requireContext(),
            message?.takeIf { it.isNotBlank() } ?: "Could not save, please try again",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun setObservers() {
        viewModel.getPushNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    ProcessDialog.dismissDialog(true)
                    val p = it.data?.payload
                    if (it.data?.status == 1 && it.data.code == 200 && p != null) {
                        audio.enabled = p.audioCall == "1"; audio.savedEnabled = audio.enabled
                        video.enabled = p.videoCall == "1"; video.savedEnabled = video.enabled
                        render(binding.cardAudio, audio)
                        render(binding.cardVideo, video)
                    }
                }
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.ERROR -> {
                    Log.e("CallSettings", "get settings failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.getGetUpdateCoinsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    val data = it.data
                    if (data?.status == 1 && data.code == 200) {
                        // Gson can leave "non-null" fields null; fall back to what we sent.
                        val charges = data.payload?.updatedCharges
                        val login = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
                        login?.payload?.audio_call_charges = charges?.audio_call ?: audio.rate
                        login?.payload?.video_call_charges = charges?.video_call ?: video.rate
                        Preferences.setCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA, login)
                        audio.savedRate = audio.rate
                        video.savedRate = video.rate
                        sendToggles()
                    } else {
                        fail(data?.message)
                    }
                }
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.ERROR -> {
                    Log.e("CallSettings", "update-charges failed: ${it.message}")
                    fail(it.message)
                }
            }
        }
        viewModel.pushNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1) {
                        audio.savedEnabled = audio.enabled
                        video.savedEnabled = video.enabled
                        finishSaved()
                    } else {
                        fail(it.data?.message)
                    }
                }
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.ERROR -> {
                    Log.e("CallSettings", "set on/off failed: ${it.message}")
                    fail(it.message)
                }
            }
        }
    }
}
