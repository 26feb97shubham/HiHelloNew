package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentNotificationSettingBinding
import com.app.hihlo.model.get_notification_setting.response.GetNotificationSettingResponse
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.set_notification.SetNotificationRequest
import com.app.hihlo.model.staticModel.NotificationsTypeModel
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.NOTIFICATION_TOGGLE
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.view_model.NotificationViewModel
import com.app.hihlo.ui.profile.view_model.NotificationSettingsViewModel
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import kotlinx.coroutines.Runnable
import kotlin.getValue

class NotificationSettingFragment : Fragment() {
    private val viewModel: NotificationSettingsViewModel by viewModels()
    private val viewNVModel: NotificationViewModel by viewModels()

    private lateinit var binding: FragmentNotificationSettingBinding
    val TAG: String = "PushNotificationLiveData>>"

    /*var notificationData = Preferences.getCustomModelPreference<NotificationsTypeModel>(requireContext(),
        NOTIFICATION_TOGGLE) ?: NotificationsTypeModel()*/
    private var notificationData = NotificationsTypeModel()

    private val token
        get() =
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {

        }
    }

    private fun confirmDeleteAll() {
        showCustomDialogWithBinding(
            requireContext(), "Do you want to Delete All Notifications?",
            onYes = {
                viewNVModel.hitDeleteNotificationDataApi(token)
            },
            onNo = {}
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
        val token = "Bearer " +
                Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.authToken.toString()

        viewModel.hitGetPushNotificationApi(token)

    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = FragmentNotificationSettingBinding.inflate(layoutInflater)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(R.dimen.dp_60)))

        notificationData = Preferences.getCustomModelPreference<NotificationsTypeModel>(
            requireContext(),
            NOTIFICATION_TOGGLE
        ) ?: NotificationsTypeModel()

        initViews()
        return binding.root
    }

    private fun initViews() {
        binding.backButton.setOnClickListener {
            findNavController().popBackStack()
        }
        setTogglesListener()

        binding.btnDeleteAllNotifications.setOnClickListener {
            val targetFragmentId = R.id.notificationFragment

            //if previous fragment is notification fragment then we will delete from there else from here
            val previousDestId = findNavController().previousBackStackEntry?.destination?.id
            if (previousDestId == targetFragmentId) {
                findNavController().previousBackStackEntry?.savedStateHandle?.set(
                    "delete_all_notifications",
                    true
                )
                findNavController().popBackStack()
            } else {
                confirmDeleteAll()
            }
        }
    }

    fun showToast(message: String?) {
        val inflater = layoutInflater
        val parent =
            requireActivity().window.decorView.findViewById<ViewGroup>(android.R.id.content)

        val layout: View = inflater.inflate(R.layout.long_toast, parent, false)
        layout.findViewById<TextView>(R.id.tv_toast).text = message

        Toast(requireContext()).apply {
            duration = Toast.LENGTH_SHORT
            view = layout
            show()
        }
    }

    private fun setDataFromServer(payload: GetNotificationSettingResponse.Payload) {

        notificationData = NotificationsTypeModel(
            general = payload.generalNotification == "2",
            audioCall = payload.audioCall == "2",
            videoCall = payload.videoCall == "2",
            payments = payload.payments == "2",
            followers = payload.followers == "2",
            following = payload.following == "2",
            pauseAll = payload.pauseAll == "2",
            messageOnly = payload.messageOnly == "2",
            post = payload.post == "2",
            comments = payload.comments == "2",
            stories = payload.stories == "2"
        )

        Preferences.setCustomModelPreference(
            requireContext(),
            NOTIFICATION_TOGGLE,
            notificationData
        )

        binding.apply {
            switchGeneral.setOnCheckedChangeListener(null)
            switchAudioCall.setOnCheckedChangeListener(null)
            switchVideo.setOnCheckedChangeListener(null)
            switchPayments.setOnCheckedChangeListener(null)
            switchFollowers.setOnCheckedChangeListener(null)
            switchFollowing.setOnCheckedChangeListener(null)
            switchMessageOnly.setOnCheckedChangeListener(null)
            switchPost.setOnCheckedChangeListener(null)
            switchComments.setOnCheckedChangeListener(null)
            switchStories.setOnCheckedChangeListener(null)
            switchPauseAll.setOnCheckedChangeListener(null)

            switchGeneral.isChecked = notificationData.general == true
            switchAudioCall.isChecked = notificationData.audioCall == true
            switchVideo.isChecked = notificationData.videoCall == true
            switchPayments.isChecked = notificationData.payments == true
            switchFollowers.isChecked = notificationData.followers == true
            switchFollowing.isChecked = notificationData.following == true
            switchMessageOnly.isChecked = notificationData.messageOnly == true
            switchPost.isChecked = notificationData.post == true
            switchComments.isChecked = notificationData.comments == true
            switchStories.isChecked = notificationData.stories == true
            switchPauseAll.isChecked = notificationData.pauseAll == true
        }

        setTogglesListener()
    }

    private fun setTogglesListener() {

        Log.i(
            "TAG",
            "setTogglesListener: " +
                    Preferences.getCustomModelPreference<NotificationsTypeModel>(
                        requireContext(),
                        NOTIFICATION_TOGGLE
                    )
        )

        binding.apply {

            switchGeneral.isChecked = notificationData.general == true
            switchAudioCall.isChecked = notificationData.audioCall == true
            switchVideo.isChecked = notificationData.videoCall == true
            switchPayments.isChecked = notificationData.payments == true
            switchFollowers.isChecked = notificationData.followers == true
            switchFollowing.isChecked = notificationData.following == true
            switchMessageOnly.isChecked = notificationData.messageOnly == true
            switchPost.isChecked = notificationData.post == true
            switchComments.isChecked = notificationData.comments == true
            switchStories.isChecked = notificationData.stories == true
            switchPauseAll.isChecked = notificationData.pauseAll == true

            switchGeneral.updateOnOffText()
            switchAudioCall.updateOnOffText()
            switchVideo.updateOnOffText()
            switchPayments.updateOnOffText()
            switchFollowers.updateOnOffText()
            switchFollowing.updateOnOffText()
            switchMessageOnly.updateOnOffText()
            switchPost.updateOnOffText()
            switchComments.updateOnOffText()
            switchStories.updateOnOffText()
            switchPauseAll.updateOnOffText()


            switchGeneral.setOnCheckedChangeListener { _, isChecked ->
                notificationData.general = isChecked
                switchGeneral.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(generalNotification = isChecked.toInt())
                )
            }

            switchAudioCall.setOnCheckedChangeListener { _, isChecked ->
                notificationData.audioCall = isChecked
                switchAudioCall.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(audioCall = isChecked.toInt())
                )
            }

            switchVideo.setOnCheckedChangeListener { _, isChecked ->
                notificationData.videoCall = isChecked
                switchVideo.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(videoCall = isChecked.toInt())
                )
            }

            switchPayments.setOnCheckedChangeListener { _, isChecked ->
                notificationData.payments = isChecked
                switchPayments.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(payments = isChecked.toInt())
                )
            }

            switchFollowers.setOnCheckedChangeListener { _, isChecked ->
                notificationData.followers = isChecked
                switchFollowers.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(follow = isChecked.toInt())
                )
            }

            switchFollowing.setOnCheckedChangeListener { _, isChecked ->
                notificationData.following = isChecked
                switchFollowing.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(following = isChecked.toInt())
                )
            }

            switchMessageOnly.setOnCheckedChangeListener { _, isChecked ->
                notificationData.messageOnly = isChecked
                switchMessageOnly.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(messageOnly = isChecked.toInt())
                )
            }

            switchPost.setOnCheckedChangeListener { _, isChecked ->
                notificationData.post = isChecked
                switchPost.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(post = isChecked.toInt())
                )
            }

            switchComments.setOnCheckedChangeListener { _, isChecked ->
                notificationData.comments = isChecked
                switchComments.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(comments = isChecked.toInt())
                )
            }

            switchStories.setOnCheckedChangeListener { _, isChecked ->
                notificationData.stories = isChecked
                switchStories.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(stories = isChecked.toInt())
                )
            }

            switchPauseAll.setOnCheckedChangeListener { _, isChecked ->
                notificationData.pauseAll = isChecked
                switchPauseAll.updateOnOffText()
                hitSetPushNotificationsApi(
                    SetNotificationRequest(pauseAll = isChecked.toInt())
                )
            }
        }
    }

    private fun saveNotificationPreference() {
        Preferences.setCustomModelPreference(
            requireContext(),
            NOTIFICATION_TOGGLE,
            notificationData
        )
    }

    private fun setObserver() {
        viewModel.getPushNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e(TAG, "Following List success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            setDataFromServer(it.data.payload)
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e(TAG, "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.pushNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Following List success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            saveNotificationPreference()
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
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

    fun hitSetPushNotificationsApi(request: SetNotificationRequest) {
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.authToken.toString()
        viewModel.hitSetPushNotificationApi(token, request = request)
    }

    // toggle ON -> 2 (notifications off), toggle OFF -> 1 (notifications on)
    fun Boolean.toInt() = if (this) 2 else 1

    private fun androidx.appcompat.widget.SwitchCompat.updateOnOffText() {
        this.text = if (this.isChecked) "Off    " else "On  "
    }

    //    do not delete this function
    private fun setCallVisibilityToOthers(notificationData: GetNotificationSettingResponse.Payload) {
        Log.i(
            "TAG",
            "setTogglesListener: " + Preferences.getCustomModelPreference<NotificationsTypeModel>(
                requireContext(),
                NOTIFICATION_TOGGLE
            )
        )
        binding.apply {
            switchGeneral.isChecked = notificationData.generalNotification == "1"
            switchAudioCall.isChecked = notificationData.audioCall == "1"

            switchGeneral.setOnCheckedChangeListener { _, isChecked ->
                notificationData.generalNotification = if (isChecked) "1" else "2"
                hitSetPushNotificationsApi(SetNotificationRequest(generalNotification = isChecked.toInt()))
            }
            switchAudioCall.setOnCheckedChangeListener { _, isChecked ->
                notificationData.audioCall = if (isChecked) "1" else "2"
                hitSetPushNotificationsApi(SetNotificationRequest(audioCall = isChecked.toInt()))
            }

           /* switchGeneral.isChecked = notificationData.generalNotification == "2"
            switchAudioCall.isChecked = notificationData.audioCall == "2"
            notificationData.generalNotification = if (isChecked) "2" else "1"
            notificationData.audioCall = if (isChecked) "2" else "1"*/
        }
    }


}