package com.app.hihlo.ui.profile.fragment

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentNotificationSettingBinding
import com.app.hihlo.databinding.ItemNotificationSettingRowBinding
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.view_model.NotificationViewModel
import com.app.hihlo.ui.profile.view_model.NotificationSettingsViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.DeleteAllNotificationsDialog
import com.app.hihlo.utils.NotificationPrefs
import com.app.hihlo.utils.NotificationPrefs.Key
import com.app.hihlo.utils.NotificationServerField
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars

/**
 * Notifications page (Settings drawer > Notification), rebuilt to Ajay's screenshot (2026-12-15).
 *
 * Every switch shows the real state: ON = this kind of notification is on (Pause all: paused).
 *  - Rows with a server field (see NotificationServerField) load from get-notification-settings and
 *    save one field at a time with notification-settings. A failed save puts the switch back.
 *  - Rows without a server field yet (Missed calls, Message requests, Likes, Reposts, Clips,
 *    Withdrawals) are saved on this phone only (NotificationPrefs) and only hide those pushes here.
 *  - Sound / Vibration are phone settings: they choose the channel used for pushes.
 * "Delete all notifications" asks first in DeleteAllNotificationsDialog (Ajay screenshot
 *  2026-12-15), then uses the existing notification-delete call (no id = delete all).
 */
class NotificationSettingFragment : Fragment() {

    private val viewModel: NotificationSettingsViewModel by viewModels()
    private val viewNVModel: NotificationViewModel by viewModels()
    private lateinit var binding: FragmentNotificationSettingBinding

    /** Icon tile / glyph colours measured on the screenshot. */
    private enum class Tint(val tile: String, val glyph: String) {
        GREY("#32323A", "#D6D6DE"),
        BLUE("#192D4E", "#5DADFF"),
        GREEN("#133C24", "#52D884"),
        TEAL("#0F373F", "#4DD5EE"),
        PINK("#470E30", "#FF63B4"),
        PURPLE("#331952", "#BF95FF"),
        AMBER("#45300A", "#F9C168")
    }

    private class Row(
        val key: Key,
        val title: String,
        val subtitle: String,
        val icon: Int,
        val tint: Tint,
        val view: ItemNotificationSettingRowBinding,
        val last: Boolean
    )

    private val rows = mutableListOf<Row>()

    /** Saves go out one at a time so each answer can be matched to its switch. */
    private val saveQueue = ArrayDeque<Pair<Row, Boolean>>()
    private var inFlight: Pair<Row, Boolean>? = null

    private val token
        get() = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(), LOGIN_DATA
        )?.payload?.authToken

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentNotificationSettingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar, list above the nav bar (shared helper, PR 162).
        binding.root.padForSystemBars()
        binding.backButton.setOnClickListener { findNavController().popBackStack() }
        binding.btnDeleteAllNotifications.setOnClickListener { onDeleteAll() }

        buildRows()
        rows.forEach { bindRow(it) }
        setObservers()
        viewModel.hitGetPushNotificationApi(token)
    }

    private fun buildRows() {
        val b = binding
        fun add(key: Key, title: String, sub: String, icon: Int, tint: Tint, v: ItemNotificationSettingRowBinding, last: Boolean = false) {
            rows += Row(key, title, sub, icon, tint, v, last)
        }
        add(Key.GENERAL, "General notifications", "App news, updates and tips", R.drawable.ic_ns_bell, Tint.BLUE, b.rowGeneral, true)
        add(Key.AUDIO_CALLS, "Audio calls", "Incoming audio call alerts", R.drawable.ic_ns_call, Tint.GREEN, b.rowAudioCalls)
        add(Key.VIDEO_CALLS, "Video calls", "Incoming video call alerts", R.drawable.ic_ns_video, Tint.GREEN, b.rowVideoCalls)
        add(Key.MISSED_CALLS, "Missed calls", "When you miss a call", R.drawable.ic_ns_missed, Tint.GREEN, b.rowMissedCalls, true)
        add(Key.MESSAGES, "Messages", "New messages in your chats", R.drawable.ic_ns_chat, Tint.TEAL, b.rowMessages)
        add(Key.MESSAGE_REQUESTS, "Message requests", "Messages from new people", R.drawable.ic_ns_mail, Tint.TEAL, b.rowMessageRequests, true)
        add(Key.NEW_FOLLOWERS, "New followers", "When someone follows you", R.drawable.ic_ns_person_add, Tint.PINK, b.rowNewFollowers)
        add(Key.LIKES, "Likes", "Likes on your posts and clips", R.drawable.ic_ns_heart, Tint.PINK, b.rowLikes)
        add(Key.COMMENTS, "Comments", "Comments and replies", R.drawable.ic_ns_comment, Tint.PINK, b.rowComments)
        add(Key.REPOSTS, "Reposts", "When someone reposts you", R.drawable.ic_ns_repost, Tint.PINK, b.rowReposts, true)
        add(Key.FOLLOWING_ACTIVITY, "Following activity", "Activity from accounts you follow", R.drawable.ic_ns_people, Tint.PURPLE, b.rowFollowingActivity)
        add(Key.NEW_POSTS, "New posts", "New posts and thoughts", R.drawable.ic_ns_image, Tint.PURPLE, b.rowNewPosts)
        add(Key.STORIES, "Stories", "New stories", R.drawable.ic_ns_story, Tint.PURPLE, b.rowStories)
        add(Key.CLIPS, "Clips", "New clips", R.drawable.ic_ns_clip, Tint.PURPLE, b.rowClips, true)
        add(Key.GIFTS, "Gifts received", "When someone sends you a gift", R.drawable.ic_ns_gift, Tint.AMBER, b.rowGifts)
        add(Key.WITHDRAWALS, "Withdrawals", "Withdrawal status updates", R.drawable.ic_ns_wallet, Tint.AMBER, b.rowWithdrawals, true)
        add(Key.SOUND, "Sound", "Play a sound for notifications", R.drawable.ic_ns_sound, Tint.GREY, b.rowSound)
        add(Key.VIBRATION, "Vibration", "Vibrate for notifications", R.drawable.ic_ns_vibration, Tint.GREY, b.rowVibration, true)
        // Last card, just above Notification history (Ajay 2026-12-15).
        add(Key.PAUSE_ALL, "Pause all", "Mute every notification for a while", R.drawable.ic_ns_pause, Tint.GREY, b.rowPauseAll, true)
    }

    private fun bindRow(row: Row) {
        val v = row.view
        v.tvTitle.text = row.title
        v.tvSubtitle.text = row.subtitle
        v.ivIcon.setImageResource(row.icon)
        v.ivIcon.imageTintList = ColorStateList.valueOf(Color.parseColor(row.tint.glyph))
        v.flTile.backgroundTintList = ColorStateList.valueOf(Color.parseColor(row.tint.tile))
        v.vDivider.isVisible = !row.last
        setChecked(row, NotificationPrefs.get(requireContext(), row.key))
        v.clRow.setOnClickListener { v.swToggle.toggle() }
    }

    /** Shows a state without firing the save listener. */
    private fun setChecked(row: Row, on: Boolean) {
        val v = row.view
        v.swToggle.setOnCheckedChangeListener(null)
        v.swToggle.isChecked = on
        renderState(row)
        v.swToggle.setOnCheckedChangeListener { _, checked -> onToggled(row, checked) }
    }

    private fun renderState(row: Row) {
        val on = row.view.swToggle.isChecked
        row.view.tvState.text = if (on) "On" else "Off"
        row.view.tvState.setTextColor(Color.parseColor(if (on) "#4FD576" else "#A5A4AA"))
    }

    private fun onToggled(row: Row, on: Boolean) {
        renderState(row)
        NotificationPrefs.set(requireContext(), row.key, on)
        if (NotificationServerField.forKey(row.key) != null) { // else phone-only row
            saveQueue.addLast(row to on)
            sendNext()
        }
        if (row.key == Key.PAUSE_ALL) applyPauseAll(on)
    }

    /**
     * Ajay 2026-12-15: Pause all ON turns every notification switch OFF, Pause all OFF turns
     * them all ON. Sound / Vibration are how pushes alert, not kinds of notification, so they
     * stay as they are. Each switch is saved like a normal tap (server rows one by one).
     */
    private fun applyPauseAll(paused: Boolean) {
        rows.forEach { r ->
            if (r.key == Key.PAUSE_ALL || r.key == Key.SOUND || r.key == Key.VIBRATION) return@forEach
            if (r.view.swToggle.isChecked == paused) r.view.swToggle.isChecked = !paused
        }
    }

    private fun sendNext() {
        if (inFlight != null) return
        val next = saveQueue.removeFirstOrNull() ?: return
        val field = NotificationServerField.forKey(next.first.key) ?: return sendNext()
        inFlight = next
        viewModel.hitSetPushNotificationApi(token, field.request(next.second))
    }

    private fun onSaveResult(ok: Boolean, message: String?) {
        val done = inFlight ?: return
        inFlight = null
        if (!ok && isAdded) {
            // Put the switch back unless the user changed it again meanwhile.
            val (row, wanted) = done
            if (saveQueue.none { it.first === row } && row.view.swToggle.isChecked == wanted) {
                NotificationPrefs.set(requireContext(), row.key, !wanted)
                setChecked(row, !wanted)
            }
            Toast.makeText(requireContext(), message?.takeIf { it.isNotBlank() } ?: "Couldn't save, please try again", Toast.LENGTH_SHORT).show()
        }
        sendNext()
    }

    private fun setObservers() {
        viewModel.getPushNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.SUCCESS -> {
                    ProcessDialog.dismissDialog(true)
                    val payload = it.data?.payload
                    if (it.data?.status == 1 && it.data.code == 200 && payload != null) {
                        NotificationServerField.cache(requireContext(), payload)
                        // Only server rows change here; a save waiting in the queue wins.
                        rows.forEach { row ->
                            val f = NotificationServerField.forKey(row.key) ?: return@forEach
                            if (inFlight?.first === row || saveQueue.any { q -> q.first === row }) return@forEach
                            f.read(payload)?.let { on -> setChecked(row, on) }
                        }
                    } else {
                        Toast.makeText(requireContext(), it.data?.message ?: "Couldn't load settings", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.ERROR -> {
                    ProcessDialog.dismissDialog(true)
                    Log.e(TAG, "get-notification-settings failed: ${it.message}")
                }
            }
        }
        viewModel.pushNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.LOADING -> Unit
                Status.SUCCESS -> onSaveResult(it.data?.status == 1 && it.data.code == 200, it.data?.message)
                Status.ERROR -> onSaveResult(false, null)
            }
        }
        viewNVModel.getDeleteNotificationLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS) {
                if (it.data?.status == 1 && it.data.code == 200) {
                    showToast("All notifications wiped out")
                    RTVariable.notificationListGlobal.clear()
                    RTVariable.IS_NOTIFICATION_LOADED = false
                }
                ProcessDialog.dismissDialog(true)
            } else if (it.status == Status.ERROR) {
                ProcessDialog.dismissDialog(true)
            }
        }
    }

    private fun onDeleteAll() {
        DeleteAllNotificationsDialog.show(requireContext()) {
            if (!isAdded) return@show
            // Opened from the Notifications list: let that page delete (it also clears its list).
            val nav = findNavController()
            if (nav.previousBackStackEntry?.destination?.id == R.id.notificationFragment) {
                nav.previousBackStackEntry?.savedStateHandle?.set("delete_all_notifications", true)
                nav.popBackStack()
            } else {
                viewNVModel.hitDeleteNotificationDataApi(token)
            }
        }
    }

    private fun showToast(message: String?) {
        val parent = requireActivity().window.decorView.findViewById<ViewGroup>(android.R.id.content)
        val layout: View = layoutInflater.inflate(R.layout.long_toast, parent, false)
        layout.findViewById<TextView>(R.id.tv_toast).text = message
        Toast(requireContext()).apply {
            duration = Toast.LENGTH_SHORT
            view = layout
            show()
        }
    }

    companion object {
        private const val TAG = "NotificationSettings"
    }
}
