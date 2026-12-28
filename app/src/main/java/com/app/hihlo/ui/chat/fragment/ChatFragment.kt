package com.app.hihlo.ui.chat.fragment

import com.app.hihlo.utils.atUsername
import androidx.core.view.doOnPreDraw
import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import com.app.hihlo.utils.uiDensity
import android.Manifest
import android.app.Activity.RESULT_OK
import android.app.AlertDialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.text.ClipboardManager
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.PopupWindow
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.core.widget.NestedScrollView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.viewModels
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentChatBinding
import com.app.hihlo.databinding.PopupChatMoreOptionsBinding
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.model.chat.isTyping
import com.app.hihlo.ui.chat.ChatReceipts
import com.app.hihlo.ui.chat.MutedChats
import com.app.hihlo.ui.chat.SentGift
import com.app.hihlo.ui.chat.SocketChat
import com.app.hihlo.ui.chat.adapter.IncomingAvatarDecoration
import com.app.hihlo.ui.chat.MessageMenu
import com.app.hihlo.ui.chat.QuickReplies
import com.app.hihlo.ui.chat.QuickReply
import com.app.hihlo.ui.chat.ReplyTo
import com.app.hihlo.ui.chat.SocketText
import com.app.hihlo.ui.chat.adapter.GiftCard
import com.app.hihlo.ui.chat.adapter.ReactionDecoration
import com.app.hihlo.ui.chat.adapter.bubbleOf
import com.app.hihlo.ui.HomeNew.activity.StoryReactions
import com.app.hihlo.utils.ChatUtils
import android.os.SystemClock
import androidx.activity.OnBackPressedCallback
import androidx.core.view.marginBottom
import androidx.core.view.marginTop
import androidx.core.view.updatePadding
import kotlinx.coroutines.flow.collectLatest
import com.app.hihlo.ui.chat.view_model.ChatViewModel
import com.app.hihlo.ui.chat.adapter.MessageAdapter

import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.setFragmentResultListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.model.follow.request.FollowRequestActionRequest
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.save_recent_chat.request.SaveRecentChatRequest
import com.app.hihlo.model.staticModel.chatMoreOptionsList
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference.AGORA_TOKEN
import com.app.hihlo.preferences.UserPreference.CALL_TYPE
import com.app.hihlo.preferences.UserPreference.CALL_USER_NAME
import com.app.hihlo.preferences.UserPreference.CHANNEL_NAME
import com.app.hihlo.preferences.UserPreference.OTHER_USER_ID
import com.app.hihlo.preferences.UserPreference.U_ID
import com.app.hihlo.ui.calling.activity.OutgoingVideoCallActivity
import com.app.hihlo.ui.chat.ChatCall
import com.app.hihlo.ui.chat.voice.Voice
import com.app.hihlo.ui.chat.voice.VoicePlayer
import com.app.hihlo.ui.chat.voice.VoiceRecorderPanel
import com.app.hihlo.ui.chat.adapter.AdapterChatMoreOptions
import com.app.hihlo.utils.CommonUtils.hideKeyboard
import com.app.hihlo.utils.CommonUtils.touchHideKeyBoard
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.app.hihlo.enum.MediaType
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.model.staticModel.MIN_COINS_FOR_AUDIO
import com.app.hihlo.model.staticModel.MIN_COINS_FOR_VIDEO
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.preferences.UserPreference.CALLER_USER_IMAGE
import com.app.hihlo.preferences.UserPreference.CITY_COUNTRY
import com.app.hihlo.preferences.UserPreference.USER_NAME
import com.app.hihlo.ui.chat.bottom_sheet.ForwardMessageSheet
import com.app.hihlo.ui.chat.bottom_sheet.QuickReplySheet
import com.app.hihlo.ui.chat.bottom_sheet.SendCoinsBottomSheetFragment
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.fragment.ProfileFragment.Companion.REQUEST_CODE_CROP_VIDEO
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.utils.AccountApi
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.MediaUtils.uriToFile
import com.app.hihlo.HiHloApplication
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.ReusableAudioVideoPopup
import com.app.hihlo.utils.getLength
import com.app.hihlo.utils.getString
import com.google.gson.Gson
import com.yalantis.ucrop.UCrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.abs


class ChatFragment : BaseFragment<FragmentChatBinding>() {
    lateinit var adapter: MessageAdapter
    var listType = ""
    private val viewModel: ChatViewModel by viewModels()
    private var otherUserId : Int = -1
    private var myId : String = ""
    private var myName : String = ""
    private var otherUserDetails: UserDetailsX? = UserDetailsX()
    private var from = ""
    private var isRequestMessageSent = false
    /** Gift chosen in the sheet, until send-gift answers. */
    private var pendingGift: SentGift? = null
    private var chatId = ""
    /** "audio" / "video" when opened by Call again: start that call once coins are loaded. */
    private var pendingAutoCall: String? = null
    /** Message request I have not replied to yet (Ajay screenshot 2026-12-24). */
    private var requestMode = false
    private var callerName = ""
    private var callerImage = ""

    private var amICreator = 0
    private var isOtherUserCreator = 0
    /** Voice messages, and the recording while it is paused. */
    private val voicePlayer = VoicePlayer(onError = {
        if (isAdded) Toast.makeText(requireContext(), getString(R.string.error_recording_playing), Toast.LENGTH_SHORT).show()
    })
    private var voicePanel: VoiceRecorderPanel? = null
    /** The message being answered. */
    private var replyTo: Messages? = null

    private var selectedMediaType: String = "I"

    var totalAvailableCoins: Int?=null
    private var rootView: View? = null

    @RequiresApi(Build.VERSION_CODES.S)
    override fun initView(savedInstanceState: Bundle?) {
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._27sdp)))
        binding.viewModel = viewModel
        binding.lifecycleOwner = viewLifecycleOwner
        // Before the list: the messages show their picture.
        otherUserDetails = arguments?.getParcelable<UserDetailsX>("userDetail")
        initRecyclerView()
        onClick()
//        touchHideKeyBoard(binding.root, requireActivity())
        isOtherUserCreator = otherUserDetails?.isCreator ?: 0
        amICreator = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.isCreator ?: 0
        from = arguments?.getString("from").toString()
        chatId = arguments?.getString("chatId").toString()
        otherUserId = otherUserDetails?.id ?: -1
        Log.i("TAG", "initView: "+otherUserDetails)
        myId = (Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId).toString()
        myName = (Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.fullName).toString()
        callerName = otherUserDetails?.name ?: ""
        callerImage = otherUserDetails?.profileImage ?: ""
        setupUi()
        pendingAutoCall = arguments?.getString("autoCall")
        arguments?.remove("autoCall")
        setupRequestMode()
//        setBottomBarPadding()
        chatEdittextListener()
        //setBottomMargin()

        Log.i("TAG", "initView from"+from)

        /*if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { // API 34+
            ActivityCompat.requestPermissions(
                requireActivity(),
                arrayOf(
                    Manifest.permission.FOREGROUND_SERVICE_CAMERA,
                    Manifest.permission.FOREGROUND_SERVICE_MICROPHONE),
                100
            )
        }*/
    }

    private fun setBottomMargin() {
        val desiredMarginInPx = if ((requireActivity() as HomeActivity).isGestureNavigation()) CommonUtils.dpToPx(0) else CommonUtils.dpToPx(-40)
        val layoutParams = binding.mainLayout.layoutParams as ViewGroup.MarginLayoutParams
        layoutParams.bottomMargin = desiredMarginInPx
        binding.mainLayout.layoutParams = layoutParams
    }

    private fun chatEdittextListener() {
        binding.apply {
            chatEdittext.doAfterTextChanged {
                // While editing, the box keeps its Send button also when it is empty.
                if (chatEdittext.text?.isEmpty() == true && editing == null){
                    onEmptyChatBox()
                }else{
                    onNonEmptyChatBox()
                }
                suggestQuickReply(it?.toString().orEmpty())
                // Nobody sees me typing on a request before I reply.
                val typing = !it.isNullOrBlank() && chatEdittext.hasFocus() && !requestMode && editing == null
                ChatReceipts.setTyping(otherUserId.toString(), typing)
            }
        }
    }

    private fun onNonEmptyChatBox() {
        binding.apply {
            openGallery.isVisible = false
            recordAudioButton.isVisible = false
            sendButton.isVisible = true
            recordAudioButton.isVisible = false
            quickReplyButton.isVisible=false
        }
    }

    private fun onEmptyChatBox() {
        binding.apply {
            openGallery.isVisible = true
            recordAudioButton.isVisible = true
            sendButton.isVisible = false
            recordAudioButton.isVisible=true
            quickReplyButton.isVisible=true
        }
    }

    override fun onResume() {
        super.onResume()
        UserPreference.isChatFragmentOpen="1"
        if (!requestMode) SocketChat.onChatOpened(otherUserId)
        viewModel.setChatOnScreen(otherUserId.toString(), visible = !requestMode)
        (activity as? HomeActivity)?.applyBottomBarPadding = false
    }

    override fun onDestroy() {
        super.onDestroy()
        UserPreference.isChatFragmentOpen="0"
    }
    override fun onPause() {
        super.onPause()
        voicePanel?.pause()
        voicePlayer.pause()
        UserPreference.isChatFragmentOpen="0"
        SocketChat.onChatClosed()
        viewModel.setChatOnScreen(otherUserId.toString(), visible = false)
        ChatReceipts.setTyping(otherUserId.toString(), typing = false)
        (activity as? HomeActivity)?.applyBottomBarPadding = true
        // Restore default for other screens
        requireActivity().window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
    }
    private var keyboardLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        openedAtBottom = false
        keepChatAtBottom()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, menuBack)
        setObserver()
        childFragmentManager.setFragmentResultListener(QuickReplySheet.RESULT, viewLifecycleOwner) { _, result ->
            useQuickReply(result.getString(QuickReplySheet.PICKED).orEmpty())
        }
        setFragmentResultListener("my_request_key") { requestKey, bundle ->
            val result = bundle.getString("my_result_key")
            if (result?.isNotEmpty() == true){
                sendMessage((Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId ?: "").toString(), otherUserId.toString(), otherUserDetails?.name ?: "" , otherUserDetails?.profileImage ?: "", MediaType.TEXT.name, result, "0", "0")
            }
        }
        //setupKeyboardInsets()
        (activity as? HomeActivity)?.setOnlineStatusVisibility(true)
        (activity as? HomeActivity)?.hideNavigationView()
        requireActivity().window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Capture the views we need
        val root = binding.root
        val bottomLayout = binding.bottomLayout
        val recorderPanel = binding.voiceRecorder.root
        rootView = root  // store for removal in onDestroyView
        val defaultMarginPx = (10 * resources.displayMetrics.uiDensity).toInt()

        keyboardLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
            val rect = Rect()
            root.getWindowVisibleDisplayFrame(rect)
            val screenHeight = root.height
            val keypadHeight = screenHeight - rect.bottom
            val keyboardOpen = keypadHeight > screenHeight * 0.15

            val params = bottomLayout.layoutParams as ConstraintLayout.LayoutParams
            val margin = if (keyboardOpen) keypadHeight else defaultMarginPx
            // Only when it changes: setting it always asks for a new layout, which comes back here.
            if (params.bottomMargin != margin) {
                params.bottomMargin = margin
                bottomLayout.layoutParams = params
            }
            // The recording panel never hides behind a keyboard that is still going down.
            val covered = if (keyboardOpen) keypadHeight else 0
            if (recorderPanel.marginBottom != covered) {
                recorderPanel.updateLayoutParams<ConstraintLayout.LayoutParams> { bottomMargin = covered }
            }
        }

        root.viewTreeObserver.addOnGlobalLayoutListener(keyboardLayoutListener)

        //rootView?.viewTreeObserver?.addOnGlobalLayoutListener(keyboardLayoutListener)
        requireActivity().window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
    }
    private fun setupKeyboardInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomLayout) { view, insets ->
            val keyboardHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            // Push the entire bottomLayout up exactly by keyboard height
            view.setPadding(0, 0, 0, keyboardHeight)
            insets
        }
    }


    private fun hitSaveRecentChat(fromUserId: String, toUserId: String,  message: String){
        viewModel.hitSaveRecentChatDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
            SaveRecentChatRequest(toUserId = toUserId, message = message))
    }
    private fun setupUi() {
        binding.apply {
            Glide.with(requireContext()).load(otherUserDetails?.profileImage).placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(userImage)
            userId.text = otherUserDetails?.username
            name.text = otherUserDetails?.name
            userLocation.text = com.app.hihlo.utils.PlaceName.pretty(otherUserDetails?.city+", "+otherUserDetails?.country)

            if (otherUserDetails?.isCreator ==1){
                verifiedNameTick.isVisible=true
            }else{
                verifiedNameTick.isVisible=false
            }
            when(otherUserDetails?.user_live_status){
                "1"->{
                    onlineStatusImage.setImageResource(R.drawable.online_status_green)

                }
                "2", "3"->{
                    onlineStatusImage.setImageResource(R.drawable.offline_status_red)
                }
                /*"3"->{
                    onlineStatusImage.setImageResource(R.drawable.busy_status)
                }*/
            }
        }
        viewModel.imageUrl.value = otherUserDetails?.name ?: ""
        viewModel.name.value = otherUserDetails?.name ?: ""
        if (otherUserDetails?.blockStatus?.isBlocked==1){
            binding.apply {
                quickReplyButton.isVisible=false
                bottomLayout.isVisible=false
                sendButton.isVisible=false
                recordAudioButton.isVisible=false
                openGallery.isVisible=false
                giftButton.isVisible=false
            }
        }
        if (otherUserDetails?.blockStatus?.iBlockedThem==1){
            binding.blockedStatusText.isVisible=true
            binding.blockedStatusText.text = "You blocked this user."
        }else if (otherUserDetails?.blockStatus?.theyBlockedMe==1){
            binding.blockedStatusText.isVisible=true
            binding.blockedStatusText.text = "You have been blocked by this user."
        }

    }
    private fun openCallMenu() {
        val user = otherUserDetails
        ReusableAudioVideoPopup(
            callButton = binding.callIcon,
            audio = ReusableAudioVideoPopup.Option(user?.notificationSettings?.audio_call == "1", user?.audio_call_charges) {
                startCall(video = false, createrId = otherUserId.toString())
            },
            video = ReusableAudioVideoPopup.Option(user?.notificationSettings?.video_call == "1", user?.video_call_charges) {
                startCall(video = true, createrId = otherUserId.toString())
            }
        ).show()
    }

    /** The call as a message in the chat; the call screen adds how it went (ChatCall). */
    private fun addCallMessage(video: Boolean): String {
        val messageId = UUID.randomUUID().toString()
        sendMessage(
            myId,
            otherUserId.toString(),
            otherUserDetails?.name ?: "",
            otherUserDetails?.profileImage ?: "",
            MediaType.CALL.name,
            if (video) "Video Call" else "Audio Call",
            "0",
            "0",
            messageId = messageId
        )
        return messageId
    }

    /** Starts an audio / video call (same steps the call popup always used). */
    private fun startCall(video: Boolean, createrId: String) {
        val myIdStr = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId.toString()
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
        val min = if (video) MIN_COINS_FOR_VIDEO else MIN_COINS_FOR_AUDIO
        if ((totalAvailableCoins ?: 0) > min) {
            viewModel.hitGenerateAgoraTokenDataApi(token, channelName = UUID.randomUUID().toString(), calleeId = createrId, uid = myIdStr, if (video) "video" else "audio", sender_id = myIdStr)
        } else {
            Toast.makeText(
                requireContext(),
                if (video) "You need atleast $min coins to make a Video Call." else "You need atleast $min coins to make an Audio Call.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * "Call again" from Call History (call detail sheet / Chats Call History): the chat opens and
     * the call starts once the coin balance is known, with the same checks as the call button.
     */
    private fun startPendingAutoCall() {
        val type = pendingAutoCall ?: return
        pendingAutoCall = null
        callBack(video = type == "video")
    }

    /** Also from a missed call in the chat. */
    private fun callBack(video: Boolean) {
        when {
            otherUserDetails?.blockStatus?.isBlocked == 1 || requestMode -> Unit
            otherUserDetails?.user_live_status != "1" ->
                Toast.makeText(requireContext(), "User is offline now.", Toast.LENGTH_SHORT).show()
            amICreator != 1 && isOtherUserCreator != 1 ->
                Toast.makeText(requireContext(), "You can not call to a user.", Toast.LENGTH_SHORT).show()
            (if (video) otherUserDetails?.notificationSettings?.video_call else otherUserDetails?.notificationSettings?.audio_call) != "1" ->
                Toast.makeText(requireContext(), if (video) "Video calls are turned off by this user." else "Audio calls are turned off by this user.", Toast.LENGTH_SHORT).show()
            else -> startCall(video, otherUserId.toString())
        }
    }

    // ── Message request chat (Ajay screenshot 2026-12-24) ─────────────────────────────────────

    private fun setupRequestMode() {
        requestMode = from == "request"
        val panel = binding.requestPanel
        panel.btnPanelDelete.setOnClickListener { confirmDeleteRequest() }
        panel.btnPanelBlock.setOnClickListener { openBlockFlagSheet("block") }
        panel.btnPanelReport.setOnClickListener { openBlockFlagSheet("flag") }
        bindChatProfile(otherUserDetails)
        loadChatProfile()
        if (requestMode) applyRequestMode()
    }

    private fun authHeader() = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken

    /** The request line and buttons above the message box, and the header. The profile block stays. */
    private fun applyRequestMode() {
        val on = requestMode
        binding.apply {
            showRequestPanel(on)
            callIcon.isVisible = !on
            if (on) {
                userLocation.text = "Message request"
                userLocation.setTextColor(android.graphics.Color.parseColor("#EC5DA6"))
            } else {
                userLocation.text = com.app.hihlo.utils.PlaceName.pretty(otherUserDetails?.city + ", " + otherUserDetails?.country)
                userLocation.setTextColor(ContextCompat.getColor(requireContext(), R.color.chat_header_place))
            }
        }
    }

    /** Only with the message box: not while recording a voice note or when one of us is blocked. */
    private fun showRequestPanel(show: Boolean) {
        val block = otherUserDetails?.blockStatus
        val visible = show && requestMode && block?.isBlocked != 1 && block?.iBlockedThem != 1
        binding.requestPanel.root.isVisible = visible
        // Messages end above the panel.
        binding.scrollView.updateLayoutParams<ConstraintLayout.LayoutParams> {
            bottomToTop = if (visible) R.id.requestPanel else R.id.voiceRecorder
        }
    }

    /** The block at the start of the chat (Ajay screenshots 2026-12-24). */
    private fun bindChatProfile(user: com.app.hihlo.model.get_profile.UserDetailsX?) {
        val prof = binding.chatProfile
        Glide.with(requireContext()).load(user?.profileImage ?: user?.profile_image)
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(prof.ivReqDp)
        prof.tvReqName.text = user?.name?.takeIf { it.isNotBlank() } ?: user?.username.orEmpty()
        prof.ivReqTick.isVisible = user?.isCreator == 1
        prof.tvReqUsername.text = atUsername(user?.username)
        prof.tvReqUsername.isVisible = prof.tvReqUsername.text.isNotEmpty()
        val city = com.app.hihlo.utils.PlaceName.pretty(listOfNotNull(user?.city, user?.country)
            .filter { it.isNotBlank() && !it.equals("null", true) }.joinToString(", "))
        prof.tvReqCity.text = city
        prof.tvReqCity.isVisible = city.isNotBlank()
        prof.tvReqCounts.text = listOfNotNull(
            user?.followers_count?.let { "${RTVariable.formatCount(it)} ${if (it == 1) "follower" else "followers"}" },
            user?.following_count?.let { "${RTVariable.formatCount(it)} following" }
        ).joinToString("  \u00B7  ")
        prof.btnAcceptFollow.isVisible = user?.incoming_follow_request == 1 && PrivateAccount.isMine(requireContext())
    }

    /** Accepts their follow request to my private account. The chat works with or without it. */
    private fun acceptFollowRequest() {
        val button = binding.chatProfile.btnAcceptFollow
        button.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            var message: String? = null
            val ok = try {
                val res = RetrofitBuilder.apiService.followRequestAction(
                    authHeader(), FollowRequestActionRequest(otherUserId, FollowRequestActionRequest.ACCEPT)
                )
                message = res.message
                !res.error && res.code == 200
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = AccountApi.serverMessage(e)
                false
            }
            button.isEnabled = true
            if (ok) {
                button.isVisible = false
                PrivateAccount.setWaiting(requireContext(), PrivateAccount.waiting(requireContext()) - 1)
            } else {
                Toast.makeText(
                    requireContext(),
                    message?.takeIf { it.isNotBlank() } ?: "Couldn't accept the request. Please try again.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /**
     * profile-detail has what the list the chat was opened from may not send: followers /
     * following, the call rates, which calls are on, and a waiting follow request.
     */
    private fun loadChatProfile() {
        val id = otherUserId.takeIf { it > 0 } ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val res = RetrofitBuilder.apiService.getOtherUserProfile(authHeader(), id.toString(), "1", "1")
                if (res.status == 1 && view != null) {
                    val full = res.payload.userDetails
                    otherUserDetails = otherUserDetails?.copy(
                        notificationSettings = full.notificationSettings ?: otherUserDetails?.notificationSettings,
                        audio_call_charges = full.audio_call_charges ?: otherUserDetails?.audio_call_charges,
                        video_call_charges = full.video_call_charges ?: otherUserDetails?.video_call_charges
                    )
                    showMissingDp(full.profileImage ?: full.profile_image)
                    bindChatProfile(full.copy(
                        profileImage = full.profileImage ?: full.profile_image ?: otherUserDetails?.profileImage,
                        user_live_status = full.user_live_status ?: otherUserDetails?.user_live_status
                    ))
                }
            } catch (e: Exception) {
                Log.e("ChatFragment", "chat profile load failed", e)
            }
        }
    }

    /** The page the chat was opened from did not send the other person's picture. */
    private fun showMissingDp(image: String?) {
        if (image.isNullOrBlank() || !(otherUserDetails?.profileImage ?: otherUserDetails?.profile_image).isNullOrBlank()) return
        otherUserDetails = otherUserDetails?.copy(profileImage = image, profile_image = image)
        callerImage = image
        Glide.with(this).load(image).placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(binding.userImage)
        adapter.friendImage = image
        incomingDp?.load(image)
        adapter.notifyDataSetChanged()
    }

    /** My reply accepted the request on the server: this is a normal inbox chat now. */
    private fun onRequestAccepted() {
        requestMode = false
        from = "inbox"
        arguments?.putString("from", "inbox")
        RTVariable.IS_CHAT_LOADED = false
        MutedChats.unmuteChat(requireContext(), myId.toIntOrNull(), chatId)
        if (isResumed) viewModel.setChatOnScreen(otherUserId.toString(), visible = true)
        applyRequestMode()
        SocketChat.onChatOpened(otherUserId)
        viewModel.hitReadMessagesApi(authHeader(), otherUserId.toString(), null)
    }

    /** Delete = same as Chats "Delete from both sides": delete-chats + the chat's messages. */
    private fun confirmDeleteRequest() {
        showCustomDialogWithBinding(requireContext(), "Delete this message request?",
            onYes = {
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val res = RetrofitBuilder.apiService.deleteRecentChat(authHeader(), SaveRecentChatRequest(toUserId = chatId))
                        if (res.status == 1) {
                            viewModel.deleteChat(
                                sender = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId.toString(),
                                receiver = otherUserId.toString(),
                                Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken ?: ""
                            )
                            SocketChat.onChatDeleted(otherUserId)
                            RTVariable.IS_CHAT_LOADED = false
                            findNavController().popBackStack()
                        } else {
                            Toast.makeText(requireContext(), res.message ?: "Could not delete", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(requireContext(), "Could not delete, check your connection", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onNo = {}
        )
    }

    /** Block / Report with the app's existing reason sheet (block-user / flag-user). */
    private fun openBlockFlagSheet(screen: String) {
        val sheet = BlockFlagBottomSheet()
        sheet.arguments = Bundle().apply {
            putString("screen", screen)
            putString("userId", otherUserId.toString())
        }
        sheet.onBlockSuccessful = {
            sheet.dismiss()
            if (screen == "block") {
                RTVariable.IS_CHAT_LOADED = false
                otherUserDetails?.blockStatus?.iBlockedThem = 1
                if (view != null) findNavController().popBackStack()
            }
        }
        sheet.show(requireActivity().supportFragmentManager, if (screen == "block") "BlockBottomSheet" else "FlagBottomSheet")
    }

    override fun onDestroyView() {
        keyboardLayoutListener?.let { listener ->
            rootView?.viewTreeObserver?.removeOnGlobalLayoutListener(listener)
        }
        keyboardLayoutListener = null
        rootView = null
        messageMenu = null
        incomingDp = null
        voicePanel?.release()
        voicePanel = null
        voicePlayer.release()
        super.onDestroyView()
        viewModel.stopMessagesListener()
    }
    private fun setObserver() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.messagesFlow.collect { messages ->
                    Log.i("TAG", "setObserver: "+messages)
                    addMessageInRecyclerView(messages.toMutableList())
                }
            }
        }
        Log.i("TAG", "setObserver: "+otherUserId.toString()+"  "+Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId)
        observeDelete()
        viewModel.startSocketMessages(otherUserId, myId)
        viewModel.getUnsentTextLiveData().observe(viewLifecycleOwner, ::restoreUnsentText)
        viewModel.getFailedEditLiveData().observe(viewLifecycleOwner, ::restoreFailedEdit)
        viewModel.startMessagesListener(otherUserId.toString(), Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId.toString())
        lifecycleScope.launch {
            delay(500)
            viewModel.hitCoinDetailsApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken)
            // A request is marked read only once I reply.
            if (!requestMode) {
                viewModel.hitReadMessagesApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, otherUserId.toString(), /*if (chatId.isEmpty()) otherUserId.toString() else */null )
            }
        }




        viewModel.getHandleMessageRequestLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "check chat history success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        isRequestMessageSent=true
                        if (requestMode) onRequestAccepted()
                    }else{
//                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
//                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.getReadMessagesLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "check chat read message success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){

                    }else{
//                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
//                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getCoinDetailsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "coins details success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        totalAvailableCoins = it.data.payload.coins
                        startPendingAutoCall()
                    }else{
//                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
//                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.getSendGiftLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "sent coins user success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        com.app.hihlo.utils.CoinsSentPopup.showAfterGift(requireContext(), it.data?.payload?.gift?.coins, it.data?.payload?.gift?.recipientName)
                        sendMessage(
                            (Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId ?: "").toString(),
                            otherUserId.toString(),
                            otherUserDetails?.name ?: "" ,
                            otherUserDetails?.profileImage ?: "",
                            MediaType.COIN.name,
                            it.data.payload.gift.coins.toString(),
                            "0",
                            "0",
                            gift = SentGift.of(pendingGift, it.data.payload))
                        pendingGift = null
                    }else{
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
        viewModel.getGenerateAgoraTokenLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Agora token success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            val intent = Intent(requireContext(), OutgoingVideoCallActivity::class.java)
                            intent.putExtra(OTHER_USER_ID, it.data.payload.calleeId)
                            intent.putExtra(AGORA_TOKEN, it.data.payload.agoraToken)
                            intent.putExtra(CHANNEL_NAME, it.data.payload.channelName)
                            intent.putExtra(U_ID, it.data.payload.uid)
                            intent.putExtra(CALL_TYPE, it.data.payload.callType)
                            intent.putExtra(CALL_USER_NAME, callerName)
                            intent.putExtra(CALLER_USER_IMAGE, callerImage)
                            intent.putExtra(USER_NAME, otherUserDetails?.username)
                            val cityCountry = otherUserDetails?.city+", "+otherUserDetails?.country
                            intent.putExtra(CITY_COUNTRY,cityCountry)
                            intent.putExtra("amICreator", amICreator.toString())
                            intent.putExtra("isOtherUserCreator", isOtherUserCreator.toString())
                            intent.putExtra(ChatCall.MESSAGE_ID, addCallMessage(video = it.data.payload.callType == "video"))
                            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK

                            UserPreference.CALL_ID="CALL_ID"
                            startActivity(intent)
                        }else{
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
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
        viewModel.getSaveRecentChatLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Save recent success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        // Nothing here moves the focus: that closed the keyboard and reopened it a
                        // second later, so Send moved away under the finger.
                    }else{
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
//                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "save recent Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.isChatDeleted.observe(viewLifecycleOwner){
            Log.i("TAG", "setObserver: "+viewModel.isChatDeleted.value)
            if (viewModel.isChatDeleted.value == true){
                adapter.listOfMessage.clear()
                adapter.notifyDataSetChanged()
                viewModel.isChatDeleted.value=false
            }
        }
    }




    /** First message load done: the chat opened at its newest message. */
    private var openedAtBottom = false

    /** Jumps (no animation) to the newest message. */
    private fun scrollChatToBottomNow() {
        val sv = _binding?.scrollView ?: return
        val child = sv.getChildAt(0) ?: return
        val bottom = (child.height + sv.paddingBottom - sv.height).coerceAtLeast(0)
        sv.scrollTo(0, bottom)
    }

    /** The newest message is on screen (true) or the person is reading older ones. */
    private var stickToBottom = true

    /** Older messages were just put above the ones on screen. */
    private var olderAdded = false

    /**
     * Like WhatsApp (Ajay 2026-12-24): the newest message stays right above the message box when
     * the keyboard opens, a message comes or a picture loads. Someone reading older messages is
     * not moved: the same message stays above the box.
     */
    private fun keepChatAtBottom() {
        val sv = binding.scrollView
        val content = sv.getChildAt(0)
        val nearBottom = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._8sdp)
        stickToBottom = true
        sv.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
            stickToBottom = content.height - sv.height - y <= nearBottom
            if (!stickToBottom && y < sv.height) viewModel.loadOlderMessages()
        })
        sv.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val shorter = (oldBottom - oldTop) - (bottom - top)
            if (shorter == 0) return@addOnLayoutChangeListener
            if (stickToBottom) scrollChatToBottomNow() else sv.scrollBy(0, shorter)
        }
        content.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val taller = (bottom - top) - (oldBottom - oldTop)
            if (stickToBottom) {
                if (taller != 0) scrollChatToBottomNow()
            } else if (olderAdded && taller > 0) {
                sv.scrollBy(0, taller)
            }
            if (taller != 0) olderAdded = false
        }
    }

    private fun addMessageInRecyclerView(list: MutableList<Messages>) {
        if (list.isNotEmpty()){
            Log.i("TAG", "addMessageInRecyclerView: "+list)
            val lastId = adapter.listOfMessage.lastOrNull { !it.isTyping }?.messageId
            val newest = list.lastOrNull { !it.isTyping }
            // My own new message is always shown, also when I was reading older ones.
            if (newest != null && newest.sender == myId && newest.messageId != lastId) stickToBottom = true
            val before = adapter.listOfMessage.count { !it.isTyping }
            olderAdded = before > 0 && newest?.messageId == lastId && list.count { !it.isTyping } > before
            // Rows move: the held message would be somewhere else.
            if (list.count { !it.isTyping } != before || newest?.messageId != lastId) messageMenu?.close()
            adapter.friendName = otherUserDetails?.name.orEmpty().trim().substringBefore(' ')
            adapter.update(list)
            if (!openedAtBottom) {
                // Ajay 2026-12-16 (no fluctuation): the chat used to draw the oldest messages
                // first and slide down to the newest half a second later. On open it now sits
                // at the newest message from its first frame (hidden until it is there).
                openedAtBottom = true
                val sv = binding.scrollView
                sv.alpha = 0f
                sv.doOnPreDraw {
                    scrollChatToBottomNow()
                    sv.post {
                        if (_binding == null) return@post
                        scrollChatToBottomNow()
                        sv.alpha = 1f
                    }
                }
            }

        }else{
            adapter.setList(mutableListOf())
            adapter.notifyDataSetChanged()
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun onClick() {
        binding.closeReply.setOnClickListener {
            if (editing != null) {
                stopEditing()
                return@setOnClickListener
            }
            // What is typed so far stays, as a normal message.
            stopReplying()
        }
        binding.quickReplyButton.setOnClickListener { openQuickReplies() }
        binding.quickReplySuggestion.setOnClickListener {
            suggestedReply?.let { reply -> useQuickReply(reply.message) }
        }
        binding.backButton.setOnClickListener {
            (requireActivity() as? HomeActivity)?.setOnlineStatusVisibility(false)
            findNavController().popBackStack()
        }
        binding.chatRecycler.setOnClickListener {
            hideKeyboard(requireActivity())
//            touchHideKeyBoard(binding.root, requireActivity())
        }
        voicePanel = VoiceRecorderPanel(binding.voiceRecorder, viewLifecycleOwner.lifecycleScope, voicePlayer, voiceListener)
        binding.recordAudioButton.setOnClickListener { startVoiceMessage() }
        binding.callIcon.setOnClickListener {
            if (otherUserDetails?.user_live_status=="1"){
                if (otherUserDetails?.blockStatus?.isBlocked!=1){
                    if (amICreator!=1 && isOtherUserCreator!=1){
                        Toast.makeText(requireContext(), "You can not call to a user.", Toast.LENGTH_SHORT).show()
                    }else{
                        openCallMenu()
                       // openCallTypeBottomSheet(otherUserId.toString(), otherUserDetails?.name ?: "")
                    }
                }
            }else{
                Toast.makeText(requireContext(), "User is offline now.", Toast.LENGTH_SHORT).show()
            }
        }
        binding.giftButton.setOnClickListener {
            val bottomSheetFragment = SendCoinsBottomSheetFragment(totalAvailableCoins).apply {
                otherUserDetails?.let { u ->
                    setCreator(u.name, u.profile_image ?: u.profileImage, u.isCreator == 1, u.city, u.country)
                }
                onCoinsSelected = { data ->
                    openSendCoinsDialog(data, SentGift(giftName, giftQuantity))
                    dismiss()
                }
            }
            bottomSheetFragment.show(requireActivity().supportFragmentManager, "")
        }
        binding.sendButton.setOnClickListener {
            editing?.let {
                saveEdit(it)
                return@setOnClickListener
            }
            Log.i("TAG", "onClick: "+binding.chatEdittext.text.toString())
            sendMessage((Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId ?: "").toString(),
                otherUserId.toString(),
                otherUserDetails?.name ?: "" ,
                otherUserDetails?.profile_image ?: "",
                MediaType.TEXT.name,
                binding.chatEdittext.text.toString(),
                "0",
                "0"
                )
        }
        binding.openGallery.setOnClickListener {
            checkGalleryPermissionAndPick("I")
        }
        binding.userImage.setOnClickListener {
            (requireActivity() as HomeActivity).hideNavigationView()
            findNavController().navigate(ChatFragmentDirections.actionChatFragmentToProfileFragment("0", otherUserId.toString(), "chat"))
        }
        binding.chatProfile.btnAcceptFollow.setOnClickListener { acceptFollowRequest() }
        binding.chatProfile.btnReqViewProfile.setOnClickListener {
            (requireActivity() as HomeActivity).hideNavigationView()
            findNavController().navigate(ChatFragmentDirections.actionChatFragmentToProfileFragment("0", otherUserId.toString(), "chat"))
        }
        binding.bottomLayout.setOnClickListener {

            binding.chatEdittext.requestFocus()

            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.chatEdittext, InputMethodManager.SHOW_IMPLICIT)

        }
    }




    fun openSendCoinsDialog(data: RechargePackageListResponse.Payload, gift: SentGift) {
        showCustomDialogWithBinding(requireContext(), "Do you want to send ${data.coins} coins to ${callerName}",
            onYes = {
                pendingGift = gift
                viewModel.hitSendGiftApi(
                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        HiHloApplication.appContext, LOGIN_DATA
                    )?.payload?.authToken,
                    SendGiftRequest(coins = data.coins.toString(), recipientId = otherUserId.toString(), type = "chat")
                )
            },
            onNo = {

            }
        )
    }
    private fun checkGalleryPermissionAndPick(mediaType: String) {
        selectedMediaType = mediaType
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
//            val permissions = arrayOf(
//                Manifest.permission.READ_MEDIA_IMAGES,
//                Manifest.permission.READ_MEDIA_VIDEO
//            )
//            requestMultiplePermissionsLauncher.launch(permissions)
            launchMediaPicker()
        } else {
            val permission = Manifest.permission.READ_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED) {
                launchMediaPicker()
            } else {
                requestSinglePermissionLauncher.launch(permission)
            }
        }
    }
    private val requestSinglePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) launchMediaPicker()
        else Toast.makeText(requireContext(), "Permission denied", Toast.LENGTH_SHORT).show()
    }

    private val requestMultiplePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted) launchMediaPicker()
        else Toast.makeText(requireContext(), "Permissions denied", Toast.LENGTH_SHORT).show()
    }
    private fun launchMediaPicker() {
        val mediaType = when (selectedMediaType) {
            "I" -> ActivityResultContracts.PickVisualMedia.ImageOnly
            "V" -> ActivityResultContracts.PickVisualMedia.VideoOnly
            else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
        }


        mediaPickerLauncher.launch(PickVisualMediaRequest(mediaType))
    }
    private val mediaPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mimeType = requireContext().contentResolver.getType(uri)
            UserPreference.selectedMediaType = selectedMediaType

            if (mimeType?.startsWith("video") == true) {
                /*if (uri != null) {
                    val mimeType = requireContext().contentResolver.getType(uri)
                    Log.e("TAG", "mimmeType $mimeType")
                    if (mimeType?.startsWith("video") == true) {
                        UserPreference.seletedUri = Uri.EMPTY
                        val intent = Intent(requireActivity(),TrimVideoActivity::class.java)
                        intent.putExtra("videoUrl",uri.toString())
                        startActivityForResult(intent,REQUEST_CODE_CROP_VIDEO)
                    }
                } else {
                }*/
            } else {
                openCropActivity(uri)
            }
        } else {
            Toast.makeText(requireContext(), "No media selected", Toast.LENGTH_SHORT).show()
        }
    }
    private fun openCropActivity(imageUri: Uri) {
        val options = UCrop.Options().apply {
            setFreeStyleCropEnabled(true)
        }
        val destinationUri = Uri.fromFile(File(requireActivity().cacheDir, "cropped_${System.currentTimeMillis()}.jpg"))
        UCrop.of(imageUri, destinationUri)
            .withOptions(options)
            .start(requireContext(), this)
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data) // Always call super

        if (resultCode==RESULT_OK){
            if (requestCode == REQUEST_CODE_CROP_VIDEO) { // Check if it's the result for our request
//                UserPreference.selectedMediaToUpload = selectedBottomSheetType
//                findNavController().navigate(R.id.action_profileFragment_to_addReelFragment)
            }else if (requestCode==UCrop.REQUEST_CROP){
                val resultUri = UCrop.getOutput(data!!)
                val fileImage = uriToFile(resultUri ?: Uri.EMPTY,requireActivity())
                uploadImage(fileImage, MediaType.IMAGE.name, "")
            }
        }else {
            Log.w("ProfileFragment", " cropping was cancelled or failed with code: $resultCode")
        }
    }

    fun sendMessage(
        sender: String,
        receiver: String,
        friendName: String,
        friendImage: String,
        messageType: String,
        message: String,
        pinned: String,
        archived: String,
        url: String?=null,
        duration: String?=null,
        gift: SentGift? = null,
        waveform: String? = null,
        messageId: String = UUID.randomUUID().toString(),
    ) {
        Log.d("ChatFragment", "sendMessage called with parameters:")
        Log.d("ChatFragment", "sender: $sender")
        Log.d("ChatFragment", "receiver: $receiver")
        Log.d("ChatFragment", "friendName: $friendName")
        Log.d("ChatFragment", "friendImage: $friendImage")
        Log.d("ChatFragment", "messageType: $messageType")
        Log.d("ChatFragment", "message: $message")
        Log.d("ChatFragment", "pinned: $pinned")
        Log.d("ChatFragment", "archived: $archived")
        Log.d("ChatFragment", "url: $url")
        Log.d("ChatFragment", "duration: $duration")
        val isText = messageType == MediaType.TEXT.name
        if (isText && message.isBlank()) return
        if (isText) {
            sendTextOverSocket(receiver, friendName, friendImage, message)
        } else {
            acceptRequestOnReply()
            viewModel.sendMessage(sender, receiver, friendName , friendImage, messageType, message, pinned, archived, url ?: "", duration, gift = gift, waveform = waveform, messageId = messageId)
            hitSaveRecentChat(Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId.toString(), otherUserId.toString(), if (messageType== MediaType.COIN.name) message+" Coins" else if (message.isNotEmpty()) message else messageType)
        }
        if (editing == null) binding.chatEdittext.setText("")
        stopReplying()
    }

    private fun sendTextOverSocket(
        receiver: String,
        friendName: String,
        friendImage: String,
        message: String,
    ) {
        val me = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload
        viewModel.sendText(
            token = authHeader(),
            userId = myId,
            userName = me?.name ?: me?.fullName.orEmpty(),
            userImage = me?.profileImage.orEmpty(),
            friendId = receiver,
            friendName = friendName,
            friendImage = friendImage,
            text = message.trim(),
            replyTo = replyTo,
            requestChatId = requestChatId()
        )
    }

    /** recent-chats id while this chat is still a request; null in a normal chat. */
    private fun requestChatId() = chatId.takeIf { requestMode && !isRequestMessageSent && it.isNotBlank() && it != "null" }

    /** Photos, voice notes and coins; a text accepts the request once the server has saved it. */
    private fun acceptRequestOnReply() {
        requestChatId()?.let { viewModel.hitHandleMessageRequestDataApi(authHeader(), chatId = it, action = "accept") }
    }

    /** Not sent: the text (and the reply it was) comes back, unless something new is typed. */
    private fun restoreUnsentText(unsent: ChatViewModel.UnsentText) {
        if (editing != null) {
            if (draftBeforeEdit.isEmpty()) draftBeforeEdit = unsent.text
            return
        }
        if (!binding.chatEdittext.text.isNullOrEmpty() || replyTo != null) return
        unsent.replyTo?.let(::showReplyBar)
        binding.chatEdittext.setText(unsent.text)
        binding.chatEdittext.setSelection(binding.chatEdittext.getLength())
    }

    private fun showPopup() {
        val inflater = LayoutInflater.from(requireContext())
        val popupBinding = PopupChatMoreOptionsBinding.inflate(inflater)

        popupBinding.moreOptionsRecycler.adapter = AdapterChatMoreOptions(chatMoreOptionsList){}

        val popupWindow = PopupWindow(
            popupBinding.root,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable()) // to dismiss on outside touch
            elevation = 20f

            showAtLocation(requireView(), Gravity.CENTER, 0, 0)
        }
    }

    private fun initRecyclerView() {
        val swipeListener = object : MessageAdapter.OnMessageSwipeListener {
            override fun onMessageSwiped(message: Messages) {
                if (message.messageId?.startsWith(SocketText.SENDING) != true) startReplying(message)
            }
        }

        adapter = MessageAdapter(::getSelectedItem, listType, ::onLongTap, Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId, ::closeKeyboard, voicePlayer, swipeListener, ::openGiftDetails, ::callBack)
        adapter.myImage = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.profileImage
        adapter.friendImage = otherUserDetails?.profileImage ?: otherUserDetails?.profile_image
        binding.chatRecycler.adapter = adapter
        incomingDp = IncomingAvatarDecoration(
            binding.chatRecycler,
            otherUserDetails?.profileImage ?: otherUserDetails?.profile_image,
            online = otherUserDetails?.user_live_status == "1",
            hasDp = adapter::hasDpBeside
        ).also(binding.chatRecycler::addItemDecoration)

        binding.chatRecycler.addItemDecoration(ReactionDecoration(binding.chatRecycler, adapter::reactions, adapter::isIncoming))
        messageMenu = MessageMenu(binding.messageMenu, binding.scrollView, binding.bottomLayout) { menuBack.isEnabled = it }

        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun getSwipeDirs(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                val adapter = recyclerView.adapter as MessageAdapter
                val position = viewHolder.bindingAdapterPosition
                if (position == RecyclerView.NO_POSITION) return 0

                val message = adapter.listOfMessage[position]
                if (message.isTyping) return 0

                return if (message.sender == myId) {
                    // 👉 outgoing → allow LEFT swipe only
                    ItemTouchHelper.RIGHT
                } else {
                    // 👉 incoming → allow RIGHT swipe only
                    ItemTouchHelper.RIGHT
                }
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                // prevent dismiss
                binding.chatRecycler.adapter?.notifyItemChanged(viewHolder.bindingAdapterPosition)
            }

            private var hasVibrated = false

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                    val itemView = viewHolder.itemView
                    val swipeThreshold = itemView.width / 3
                    val translationX = dX.coerceIn(-swipeThreshold.toFloat(), swipeThreshold.toFloat())
                    itemView.translationX = translationX

                    // 🔹 vibrate ONCE when crossing threshold
                    if (abs(dX) > swipeThreshold / 2 && !hasVibrated) {
                        hasVibrated = true
                        val vibrator =
                            recyclerView.context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vibrator.vibrate(
                                VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            vibrator.vibrate(40)
                        }
                    }

                    // reset vibration flag when finger released
                    if (!isCurrentlyActive) {
                        hasVibrated = false
                        itemView.animate().translationX(0f).setDuration(200).start()

                        if (abs(dX) > swipeThreshold) {
                            val position = viewHolder.bindingAdapterPosition
                            if (position != RecyclerView.NO_POSITION) {
                                val adapter = recyclerView.adapter as MessageAdapter
                                val message = adapter.listOfMessage[position]
                                swipeListener.onMessageSwiped(message) // 👉 trigger callback
                            }
                        }
                    }
                } else {
                    super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
                }
            }
        })



        itemTouchHelper.attachToRecyclerView(binding.chatRecycler)


    }
    private fun closeKeyboard(){
        hideKeyboard(requireActivity())
    }
    private fun openGiftDetails(message: Messages) {
        val nav = findNavController()
        if (nav.currentDestination?.id != R.id.chatFragment) return   // double tap
        nav.navigate(R.id.giftDetailsFragment, GiftDetailsFragment.args(
            message,
            mine = message.sender == myId,
            name = otherUserDetails?.name.orEmpty(),
            image = otherUserDetails?.profileImage ?: otherUserDetails?.profile_image,
            online = otherUserDetails?.user_live_status == "1"
        ))
    }

    private fun getSelectedItem(url:String, messageType: String, message: Messages, selection: Int){
        Log.i("TAG", "getSelectedItem: $url  $messageType  $selection  $message")

        when(selection){
            0 ->{
//                when(messageType){
//                    MediaType.DOCUMENT.name ->{
//                        Utils.openFile(url, requireActivity())
//                    }
//                    MediaType.VIDEO.name, MediaType.IMAGE.name ->{
//                        Log.i("TAG", "chat fragment: "+messageType+" "+url)
//
//                        findNavController().navigate(ChatFragmentDirections.actionChatFragmentToOpenImageVideoFragment(messageType, url))
//                    }
//                }
            }
            1->{
                findNavController().navigate(ChatFragmentDirections.actionChatFragmentToOpenImageFragment(imageUrl = message.url ?: ""))
            }
            2->{
                touchHideKeyBoard(binding.root, requireActivity())

            }
        }

    }
    // ── Hold on a message ─────────────────────────────────────────────────────────────────────

    private var messageMenu: MessageMenu? = null
    private var incomingDp: IncomingAvatarDecoration? = null

    /** Back closes the menu first. */
    private val menuBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            messageMenu?.close()
        }
    }

    private fun onLongTap(message: Messages, view: View, isMyMessage: Boolean){
        // Still being sent: it has no id yet that the server or the other phone knows.
        if (message.messageId?.startsWith(SocketText.SENDING) == true) return
        val mine = myId == message.sender
        val isText = message.messageType == MediaType.TEXT.name || message.messageType == MediaType.REPLY.name
        // Only texts that the server has can be edited or forwarded.
        val serverId = SocketText.serverId(message).takeIf { isText }
        // The finger is still down: moving it must not scroll or swipe the message.
        view.parent?.requestDisallowInterceptTouchEvent(true)

        val blocked = otherUserDetails?.blockStatus?.isBlocked == 1
        // Nobody hears from me on a request before I reply.
        val reactions = if (blocked || requestMode) null else MessageMenu.Reactions(
            picked = message.reactions[myId],
            onPick = { viewModel.react(message, it) },
            onMore = {
                StoryReactions.showSheet(requireActivity(), onPick = {
                    StoryReactions.addRecent(requireContext(), it)
                    viewModel.react(message, it)
                }, onDismiss = {})
            }
        )
        val options = listOfNotNull(
            if (blocked) null else MessageMenu.Option(R.drawable.ic_cm_reply, "Reply") { startReplying(message) },
            if (isText) MessageMenu.Option(R.drawable.ic_cm_copy, "Copy") { setClipboard(message.message.toString()) } else null,
            if (mine && serverId != null) MessageMenu.Option(R.drawable.ic_cm_edit, "Edit") {
                startEditing(message, message.message.orEmpty())
            } else null,
            serverId?.let {
                MessageMenu.Option(R.drawable.ic_cm_forward, "Forward") { ForwardMessageSheet.show(childFragmentManager, it) }
            },
            if (mine) MessageMenu.Option(R.drawable.ic_cm_unsend, "Unsend", red = true) { deleteWithUndo(message, view, everyone = true) } else null,
            MessageMenu.Option(R.drawable.ic_cm_trash, "Delete for you") { deleteWithUndo(message, view, everyone = false) }
        )
        val time = ChatUtils.convertToTime(message.time ?: "", "yyyy-MM-dd HH:mm:ss", "h:mm a")
        messageMenu?.show(bubbleOf(view), mine, time, reactions, options)
    }

    // ── Delete with Undo ──────────────────────────────────────────────────────────────────────

    /** Height of the row that was just deleted. */
    private var deletedHeight = 0

    private fun deleteWithUndo(message: Messages, view: View, everyone: Boolean) {
        deletedHeight = binding.chatRecycler.findContainingItemView(view)?.let { row ->
            (binding.chatRecycler.layoutManager?.getDecoratedMeasuredHeight(row) ?: 0) + row.marginTop + row.marginBottom
        } ?: 0
        if (replyTo?.messageId == message.messageId) stopReplying()
        if (editing?.messageId == message.messageId) stopEditing()
        viewModel.deleteWithUndo(message, everyone)
    }

    /** The bar with the seconds left. The room of the deleted message stays free for it, so the chat stands still. */
    private fun observeDelete() {
        binding.undoDelete.setOnClickListener { viewModel.undoDelete() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.pendingDelete.collectLatest { pending ->
                binding.undoBar.isVisible = pending != null
                val barRoom = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._48sdp)
                binding.chatContent.updatePadding(bottom = if (pending == null) 0 else maxOf(deletedHeight, barRoom))
                if (pending == null) return@collectLatest
                binding.undoText.text = if (pending.everyone) "Message unsent" else "Message deleted for you"
                while (true) {
                    binding.undoCountdown.show(pending.endsAt - SystemClock.elapsedRealtime(), ChatViewModel.UNDO_MS)
                    delay(33)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.finishDelete()
    }

    // ── Quick replies ─────────────────────────────────────────────────────────────────────────

    /** The reply above the message box, whose shortcut is typed. */
    private var suggestedReply: QuickReply? = null

    /** The sheet opens up to the chat header at most. */
    private fun openQuickReplies() {
        hideKeyboard(requireActivity())
        val header = IntArray(2).also { binding.headerLayout.getLocationInWindow(it) }[1] + binding.headerLayout.height
        val navBar = ViewCompat.getRootWindowInsets(binding.root)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        QuickReplySheet.show(childFragmentManager, requireActivity().window.decorView.height - header, navBar)
    }

    /** Into the message box, so it can still be changed before Send. */
    private fun useQuickReply(message: String) {
        binding.chatEdittext.setText(message)
        binding.chatEdittext.setSelection(binding.chatEdittext.getLength())
    }

    private fun suggestQuickReply(typed: String) {
        suggestedReply = if (editing != null) null else QuickReplies.matching(QuickReplies.saved(requireContext()), typed)
        binding.quickReplySuggestion.isVisible = suggestedReply != null
        binding.quickReplyText.text = suggestedReply?.message
    }

    // ── Replying ──────────────────────────────────────────────────────────────────────────────

    private fun startReplying(message: Messages) {
        stopEditing()
        showReplyBar(message)
        CommonUtils.showKeyboard(requireContext(), binding.chatEdittext)
    }

    /** "Replying to ..." above the message box; a gift shows as a small gift card. */
    private fun showReplyBar(message: Messages) {
        replyTo = message
        val mine = message.sender == myId
        val isGift = message.messageType == MediaType.COIN.name
        binding.replyUserName.text = if (mine) "Replying to yourself" else "Replying to ${otherUserDetails?.name.orEmpty()}"
        binding.replyUserMessage.isVisible = !isGift
        binding.replyGift.isVisible = isGift
        if (isGift) GiftCard(binding.root.findViewById(R.id.replyGiftCard)).bindSmall(message, mine)
        else binding.replyUserMessage.text = ReplyTo.preview(message)
        binding.replyLayout.isVisible = true
    }

    private fun stopReplying() {
        if (replyTo == null) return
        replyTo = null
        binding.replyLayout.isVisible = false
    }

    // ── Editing a sent text ───────────────────────────────────────────────────────────────────

    /** My message whose new text is in the message box. */
    private var editing: Messages? = null
    /** What was in the message box before; it comes back after the edit. */
    private var draftBeforeEdit = ""

    private fun startEditing(message: Messages, text: String) {
        if (editing == null) draftBeforeEdit = binding.chatEdittext.text.toString()
        stopReplying()
        editing = message
        showEditBar(message)
        binding.chatEdittext.setText(text)
        binding.chatEdittext.setSelection(binding.chatEdittext.getLength())
        CommonUtils.showKeyboard(requireContext(), binding.chatEdittext)
    }

    private fun showEditBar(message: Messages) {
        binding.replyUserName.text = "Edit message"
        binding.replyUserMessage.text = message.message
        binding.replyUserMessage.isVisible = true
        binding.replyGift.isVisible = false
        binding.replyLayout.isVisible = true
    }

    /** Back from another screen: the message box has its text again, so the bar belongs there too. */
    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        editing?.let(::showEditBar)
        replyTo?.let(::showReplyBar)
    }

    private fun stopEditing() {
        if (editing == null) return
        editing = null
        binding.replyLayout.isVisible = false
        binding.chatEdittext.setText(draftBeforeEdit)
        binding.chatEdittext.setSelection(binding.chatEdittext.getLength())
        draftBeforeEdit = ""
    }

    private fun saveEdit(message: Messages) {
        val text = binding.chatEdittext.text.toString().trim()
        if (text.isEmpty()) return
        stopEditing()
        if (text != message.message?.trim()) viewModel.editMessage(message, text)
    }

    /** Not saved: the new text comes back, unless something else is being written. */
    private fun restoreFailedEdit(failed: ChatViewModel.FailedEdit) {
        if (!binding.chatEdittext.text.isNullOrEmpty() || replyTo != null || editing != null) return
        startEditing(failed.message, failed.text)
    }

    private fun setClipboard(text: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.HONEYCOMB) {
            val clipboard =
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.text = text
        } else {
            val clipboard =
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = ClipData.newPlainText("Copied Text", text)
            clipboard.setPrimaryClip(clip)
        }
//        Toast.makeText(requireContext(), "Selected message text is copied.", Toast.LENGTH_SHORT).show()

    }
    override fun getLayoutId(): Int {
        return R.layout.fragment_chat
    }

    // ── Voice message ─────────────────────────────────────────────────────────────────────────

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceMessage()
        else Toast.makeText(requireContext(), getString(R.string.microphone_permission_is_not_granted), Toast.LENGTH_SHORT).show()
    }

    /** The keyboard and the message box go, the recording panel comes (Ajay 2026-12-28, like WhatsApp). */
    private fun startVoiceMessage() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        hideKeyboard(requireActivity())
        voicePanel?.open()
    }

    private val voiceListener = object : VoiceRecorderPanel.Listener {
        override fun onRecording(open: Boolean) {
            binding.bottomLayout.isVisible = !open
            binding.recordAudioButton.isVisible = !open
            showRequestPanel(!open)
        }

        override fun onNoMicrophone() =
            Toast.makeText(requireContext(), getString(R.string.failed_to_start_recording), Toast.LENGTH_SHORT).show()

        override fun onTooShort() =
            Toast.makeText(requireContext(), getString(R.string.recording_time_is_too_short), Toast.LENGTH_SHORT).show()

        override fun onSend(file: File, lengthMs: Long, waveform: String) =
            uploadImage(file, MediaType.AUDIO.name, Voice.durationField(lengthMs), waveform)
    }

    fun initializeS3Client(accessKey: String, secretKey: String): AmazonS3Client {
        val credentials = BasicAWSCredentials(accessKey, secretKey)
        return AmazonS3Client(credentials)
    }
    fun uploadImageToS3(context: Context, file: File, bucketName: String, objectKey: String, accessKey: String, secretKey: String, assetType:String, durationFormatted: String, waveform: String?) {
        // Initialize S3 client
        val s3Client = initializeS3Client(accessKey, secretKey)

        // Initialize TransferUtility
        val transferUtility = TransferUtility.builder()
            .context(context)
            .s3Client(s3Client)
            .build()

        // Start the upload
        val uploadObserver = transferUtility.upload(bucketName, objectKey, file)
        ProcessDialog.showDialog(requireContext(), true)
        // Listen to upload events
        uploadObserver.setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                if (state == TransferState.COMPLETED) {
                    ProcessDialog.dismissDialog(true)
                    // Upload completed successfully
//                    val mediaUrl = "https://$bucketName.s3.amazonaws.com/$objectKey"
                    val urlCdn = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.AWS_CDN_URL
                    val slash = "/"
                    val mediaUrl = "$urlCdn$slash$objectKey"
                    println("Media URL: $mediaUrl")
                    when (assetType) {
                        MediaType.AUDIO.name -> {
                            sendMessage((Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId ?: "").toString(), otherUserId.toString(), otherUserDetails?.name ?: "" , otherUserDetails?.profile_image ?: "", MediaType.AUDIO.name, "", "0", "0", mediaUrl, duration = durationFormatted, waveform = waveform)
                            file.delete()
                        }
                        MediaType.IMAGE.name -> {
                            sendMessage((Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId ?: "").toString(), otherUserId.toString(), otherUserDetails?.name ?: "" , otherUserDetails?.profile_image ?: "", MediaType.IMAGE.name, "", "0", "0", mediaUrl)
                        }
                    }
//                    viewModel.hitAddStoryDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, AddStoryRequest(assetUrl = mediaUrl, assetType = assetType))

                } else if (state == TransferState.FAILED) {
                    // Handle failure
                    println("Upload failed")
                }
            }

            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {
                // Handle progress
                val percentDone = (bytesCurrent.toFloat() / bytesTotal.toFloat() * 100).toInt()
                println("Progress: $percentDone%")
            }

            override fun onError(id: Int, ex: Exception) {
                ProcessDialog.dismissDialog(true)
                // Handle error
                ex.printStackTrace()
                if (assetType == MediaType.AUDIO.name) {
                    file.delete()
                    Toast.makeText(context, "Couldn't send the voice message. Please try again.", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }
    private fun uploadImage(imageFile: File, assetType:String, durationFormatted: String, waveform: String? = null) {
        var s3Data = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.S3Details
        val bucketName = s3Data?.BUCKET_NAME
        val objectKey = "${System.currentTimeMillis()}"
        uploadImageToS3(requireContext(), imageFile, bucketName ?: "", objectKey, s3Data?.ACCESS_KEY ?: "", s3Data?.SECRET_KEY ?: "", assetType, durationFormatted, waveform)
    }
    fun askVideoCallPermissions(){
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED){
                requestPermissionFromSettings("Camera")
            }else if(ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED){
                requestPermissionFromSettings("Microphone")
            }else if(ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED){
                requestPermissionFromSettings("Notification")
            }else{
//                initCall()
            }
        }else if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED){
                requestPermissionFromSettings("Camera")
            }else if(ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED){
                requestPermissionFromSettings("Microphone")
            }else{
//                initCall()
            }
        }
    }
    private fun requestPermissionFromSettings(permissionType: String) {
        AlertDialog.Builder(requireContext())
            .setTitle(when (permissionType) {
                "Camera" -> getString(R.string.you_need_to_unable_the_camera_permission_from_settings)
                "Microphone" -> getString(R.string.you_need_to_unable_the_microphone_permission_from_settings)
                "Notification" -> getString(R.string.you_need_to_unable_the_notification_permission_from_settings)
                else -> ""
            })
            .setMessage("Do you want to logout?")
            .setPositiveButton("Yes") { dialog, _ ->
                dialog.dismiss()
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                val uri = Uri.fromParts("package", context?.packageName, null)
                intent.data = uri
                context?.startActivity(intent)
                dialog.dismiss()            }
            .setNegativeButton("No") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }
}
