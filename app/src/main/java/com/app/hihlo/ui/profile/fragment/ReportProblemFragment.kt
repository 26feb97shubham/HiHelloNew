package com.app.hihlo.ui.profile.fragment

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentReportProblemBinding
import com.app.hihlo.model.contact_us.request.ContactUsRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.account.AccountLeaveKit
import com.app.hihlo.ui.profile.view_model.ContactUsViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Report a Problem (Help & Support > Report a Problem), built to Ajay's screenshot 2026-12-17.
 * Before, the row opened Contact Us.
 *
 * Same rules as Contact Us: the whole page scrolls (every screen size; bottom padding follows
 * the keyboard), the description box opens the full-screen writer (StoryCaptionEditor: tick only
 * hides the keyboard, Submit puts the text back), checks shown in red under each field, Report
 * is one tap only (locked + spinner while sending).
 *
 * Checks: problem type chosen; where chosen; description 10-500 letters; photo / video optional
 * (one each, uploaded to S3 right after picking, video at most [MAX_VIDEO_MB] MB).
 *
 * Backend: there is no report-a-problem API. This sends POST contact-us (the only support API),
 * which stores message, phone, imageUrl only. Problem type, place, video link and device info are
 * sent as extra fields AND written into the message text so support sees them; the backend has to
 * add those fields to store them separately.
 */
class ReportProblemFragment : Fragment() {

    companion object {
        private const val TAG = "ReportProblem"
        private const val MAX_MESSAGE = 500
        private const val MIN_MESSAGE = 10
        private const val MAX_VIDEO_MB = 50
        private const val ARG_GIFT = "gift"

        /** Opened from Gift details: type and place are chosen and [gift] goes with the report. */
        fun giftArgs(gift: String) = Bundle().apply { putString(ARG_GIFT, gift) }
    }

    private enum class Problem(val label: String, val icon: Int) {
        CRASH("App crash / freeze", R.drawable.ic_sc_triangle),
        VIDEO("Video not playing", R.drawable.ic_sc_play_circle),
        COINS("Coins / payment", R.drawable.ic_sd_buy_coins),
        CALLS("Calls not working", R.drawable.ic_cx_phone),
        LOGIN("Login / account", R.drawable.ic_sp_user),
        OTHER("Something else", R.drawable.ic_help_dots_circle),
    }

    private val places = listOf(
        "Home feed", "Clips", "Stories", "Thoughts", "Search", "Chats / messages", "Calls",
        "Profile", "Upload / post", "Wallet / coins", "Notifications", "Settings", "Somewhere else"
    )

    /** One picked photo or video: shown at once, url set when its upload finishes. */
    private class Media(val uri: Uri, val isVideo: Boolean) {
        var url: String? = null
        var failed = false
    }

    private var _binding: FragmentReportProblemBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ContactUsViewModel by viewModels()

    /** The gift this report is about ("Gift ID HH123 ..."), if opened from Gift details. */
    private val gift: String? get() = arguments?.getString(ARG_GIFT)
    private var problem: Problem? = null
    private var place: String? = null
    private val tiles = HashMap<Problem, View>()
    private var photo: Media? = null
    private var video: Media? = null
    private var sending = false
    /** Report was tapped while a file was still uploading: send when it is done. */
    private var sendWhenUploaded = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentReportProblemBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.llMain.padForSystemBars(bottom = false)
        followKeyboard()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        buildGrid()
        setUpWhere()
        setUpMessage()
        renderMedia()
        if (gift != null && problem == null) {
            problem = Problem.COINS
            styleTiles(error = false)
            showPlace("Chats / messages")
        }
        binding.rowDevice.setOnClickListener { binding.swDevice.toggle() }
        binding.btnSend.setOnClickListener { onSend() }
        setObserver()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        tiles.clear()
    }

    private fun px(id: Int) = resources.getDimensionPixelSize(id)
    private fun me() = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload

    private fun followKeyboard() {
        val extra = px(com.intuit.sdp.R.dimen._14sdp)
        ViewCompat.setOnApplyWindowInsetsListener(binding.scroll) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = maxOf(ime, nav))
            binding.llMain.updatePadding(bottom = extra)
            insets
        }
        ViewCompat.requestApplyInsets(binding.scroll)
    }

    private fun hideKeyboard() {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.root.windowToken, 0)
        activity?.currentFocus?.clearFocus()
    }

    private fun showError(view: TextView, text: String?) {
        view.text = text.orEmpty()
        view.isVisible = text != null
    }

    // ── Problem tiles (2 columns) ───────────────────────────────────────────────────────────

    private fun buildGrid() {
        val ctx = requireContext()
        val gap = px(com.intuit.sdp.R.dimen._6sdp)
        Problem.values().toList().chunked(2).forEachIndexed { i, pair ->
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { j, p ->
                row.addView(tile(p), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (j == 0) marginEnd = gap / 2 else marginStart = gap / 2
                })
            }
            binding.grid.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = gap })
        }
        styleTiles(error = false)
    }

    private fun tile(p: Problem): View {
        val ctx = requireContext()
        val t = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(com.intuit.sdp.R.dimen._32sdp)
            setPadding(px(com.intuit.sdp.R.dimen._5sdp), px(com.intuit.sdp.R.dimen._5sdp), px(com.intuit.sdp.R.dimen._6sdp), px(com.intuit.sdp.R.dimen._5sdp))
            isClickable = true
            isFocusable = true
            contentDescription = p.label
            setOnClickListener {
                problem = p
                styleTiles(error = false)
                showError(binding.errType, null)
            }
        }
        val circle = FrameLayout(ctx).apply { tag = "circle" }
        circle.addView(AppCompatImageView(ctx).apply {
            setImageResource(p.icon)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
        }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._10sdp), px(com.intuit.sdp.R.dimen._10sdp), Gravity.CENTER))
        t.addView(circle, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._19sdp), px(com.intuit.sdp.R.dimen._19sdp)))
        t.addView(AppCompatTextView(ctx).apply {
            text = p.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = ResourcesCompat.getFont(ctx, R.font.app_font_semibold)
            includeFontPadding = false
            setLineSpacing(0f, 1.1f)
            setTextColor(Color.WHITE)
            maxLines = 2
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = px(com.intuit.sdp.R.dimen._6sdp) })
        val tick = FrameLayout(ctx).apply {
            tag = "tick"
            setBackgroundResource(R.drawable.bg_rp_tick)
        }
        tick.addView(AppCompatImageView(ctx).apply {
            setImageResource(R.drawable.ic_sc_check)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
        }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._7sdp), px(com.intuit.sdp.R.dimen._7sdp), Gravity.CENTER))
        t.addView(tick, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._9sdp)).apply {
            marginStart = px(com.intuit.sdp.R.dimen._4sdp)
        })
        tiles[p] = t
        return t
    }

    private fun styleTiles(error: Boolean) {
        tiles.forEach { (p, t) ->
            val on = p == problem
            t.isSelected = on
            t.setBackgroundResource(if (error) R.drawable.bg_rp_tile_error else R.drawable.bg_rp_tile)
            t.findViewWithTag<View>("circle")?.setBackgroundResource(if (on) R.drawable.bg_rp_icon_circle_on else R.drawable.bg_rp_icon_circle)
            t.findViewWithTag<View>("tick")?.isVisible = on
        }
    }

    // ── Where (solid sheet list) ────────────────────────────────────────────────────────────

    private fun setUpWhere() {
        binding.boxWhere.setOnClickListener {
            val act = activity ?: return@setOnClickListener
            hideKeyboard()
            AccountLeaveKit(act).reasonSheet(act, "Where did it happen?", places, place) { picked ->
                if (_binding == null) return@reasonSheet
                showPlace(picked)
                binding.boxWhere.setBackgroundResource(R.drawable.bg_help_field)
                showError(binding.errWhere, null)
            }
        }
    }

    private fun showPlace(picked: String) {
        place = picked
        binding.tvWhere.text = picked
        binding.tvWhere.setTextColor(Color.WHITE)
    }

    // ── Description (full-screen writer) ────────────────────────────────────────────────────

    private fun setUpMessage() {
        binding.etMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val n = s?.length ?: 0
                binding.tvCount.text = "$n / $MAX_MESSAGE"
                binding.tvCount.setTextColor(Color.parseColor(if (n >= MAX_MESSAGE) "#FF5C6C" else "#8E8D93"))
            }
        })
        binding.etMessage.isFocusable = false
        binding.etMessage.isCursorVisible = false
        binding.etMessage.isLongClickable = false
        val openWriter = View.OnClickListener {
            val act = activity ?: return@OnClickListener
            com.app.hihlo.imageVideoConverter.StoryCaptionEditor.open(
                act, "Report a Problem", binding.etMessage.text?.toString().orEmpty(),
                label = "Describe the problem",
                hint = "What happened? What were you trying to do?",
                showMentionTags = false,
                submitLabel = "Submit"
            ) { text ->
                if (_binding == null) return@open
                binding.etMessage.setText(text.take(MAX_MESSAGE))
                if (text.isNotEmpty() || binding.errMessage.isVisible) validateMessage()
            }
        }
        binding.etMessage.setOnClickListener(openWriter)
        binding.boxMessage.setOnClickListener(openWriter)
    }

    private fun validateMessage(): Boolean {
        val text = binding.etMessage.text?.toString()?.trim().orEmpty()
        val error = when {
            text.isEmpty() -> "Please describe the problem."
            text.length < MIN_MESSAGE -> "Please add a little more detail (at least $MIN_MESSAGE characters)."
            text.length > MAX_MESSAGE -> "Description can be at most $MAX_MESSAGE characters."
            else -> null
        }
        showError(binding.errMessage, error)
        binding.boxMessage.setBackgroundResource(if (error != null) R.drawable.bg_help_field_error else R.drawable.bg_help_field)
        return error == null
    }

    // ── Photo / Video ──────────────────────────────────────────────────────────────────────

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (_binding == null || uri == null) return@registerForActivityResult
        showError(binding.errMedia, null)
        val m = Media(uri, isVideo = false)
        photo = m
        renderMedia()
        upload(m)
    }

    private val pickVideo = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (_binding == null || uri == null) return@registerForActivityResult
        val bytes = sizeOf(uri)
        if (bytes > MAX_VIDEO_MB * 1024L * 1024L) {
            showError(binding.errMedia, "Video is too big. Please pick one under $MAX_VIDEO_MB MB.")
            return@registerForActivityResult
        }
        showError(binding.errMedia, null)
        val m = Media(uri, isVideo = true)
        video = m
        renderMedia()
        upload(m)
    }

    private fun sizeOf(uri: Uri): Long = try {
        requireContext().contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        } ?: 0L
    } catch (e: Exception) { 0L }

    private fun renderMedia() {
        val b = _binding ?: return
        b.mediaRow.removeAllViews()
        b.mediaRow.addView(mediaTile(photo, "Photo", R.drawable.ic_cx_photo) {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        b.mediaRow.addView(mediaTile(video, "Video", R.drawable.ic_cx_video) {
            pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }, (b.mediaRow.getChildAt(0).layoutParams as LinearLayout.LayoutParams).let {
            LinearLayout.LayoutParams(it.width, it.height).apply { marginStart = px(com.intuit.sdp.R.dimen._6sdp) }
        })
    }

    /** Empty tile (icon + label, tap = pick) or the picked file's preview with a remove X. */
    private fun mediaTile(m: Media?, label: String, icon: Int, pick: () -> Unit): View {
        val ctx = requireContext()
        val w = px(com.intuit.sdp.R.dimen._58sdp)
        val h = px(com.intuit.sdp.R.dimen._52sdp)
        val tile = FrameLayout(ctx).apply {
            setBackgroundResource(R.drawable.bg_help_add_tile)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(w, h)
        }
        if (m == null) {
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                contentDescription = "Add $label"
                setOnClickListener { hideKeyboard(); pick() }
            }
            box.addView(AppCompatImageView(ctx).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(Color.parseColor("#D7D6DB"))
            }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._13sdp), px(com.intuit.sdp.R.dimen._13sdp)))
            box.addView(AppCompatTextView(ctx).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = ResourcesCompat.getFont(ctx, R.font.app_font_semibold)
                includeFontPadding = false
                setTextColor(Color.parseColor("#D7D6DB"))
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._6sdp) })
            tile.addView(box, FrameLayout.LayoutParams(-1, -1))
            return tile
        }
        val busy = m.url == null && !m.failed
        tile.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            Glide.with(this).load(m.uri).into(this)   // a video shows its first frame
            alpha = if (busy) 0.55f else 1f
        }, FrameLayout.LayoutParams(-1, -1))
        if (m.isVideo && !busy) {
            tile.addView(AppCompatImageView(ctx).apply {
                setImageResource(R.drawable.ic_sc_play_circle)
                imageTintList = ColorStateList.valueOf(Color.WHITE)
            }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._15sdp), px(com.intuit.sdp.R.dimen._15sdp), Gravity.CENTER))
        }
        if (busy) {
            tile.addView(ProgressBar(ctx).apply {
                indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
            }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._16sdp), px(com.intuit.sdp.R.dimen._16sdp), Gravity.CENTER))
        }
        val remove = FrameLayout(ctx).apply {
            setBackgroundResource(R.drawable.bg_help_remove)
            contentDescription = "Remove $label"
            setOnClickListener {
                if (m.isVideo) video = null else photo = null
                showError(binding.errMedia, null)
                renderMedia()
                maybeSendAfterUploads()
            }
        }
        remove.addView(AppCompatImageView(ctx).apply {
            setImageResource(R.drawable.ic_cx_x)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
        }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._8sdp), px(com.intuit.sdp.R.dimen._8sdp), Gravity.CENTER))
        tile.addView(remove, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._13sdp), px(com.intuit.sdp.R.dimen._13sdp), Gravity.TOP or Gravity.END).apply {
            topMargin = px(com.intuit.sdp.R.dimen._4sdp)
            marginEnd = px(com.intuit.sdp.R.dimen._4sdp)
        })
        return tile
    }

    /** Same S3 upload as Contact Us. The file copy runs off the main thread (videos are big). */
    private fun upload(m: Media) {
        val act = activity ?: return
        val ctx = act.applicationContext
        val login = me()
        val s3 = login?.S3Details
        viewLifecycleOwner.lifecycleScope.launch {
            val file: File? = withContext(Dispatchers.IO) {
                try { MediaUtils.uriToFile(m.uri, act) } catch (e: Exception) { null }
            }
            if (file == null || s3 == null) {
                onUploadFailed(m)
                return@launch
            }
            val key = "report_${System.currentTimeMillis()}_${if (m.isVideo) "v" else "p"}"
            val client = AmazonS3Client(BasicAWSCredentials(s3.ACCESS_KEY ?: "", s3.SECRET_KEY ?: ""))
            val tu = TransferUtility.builder().context(ctx).s3Client(client).build()
            tu.upload(s3.BUCKET_NAME ?: "", key, file).setTransferListener(object : TransferListener {
                override fun onStateChanged(id: Int, state: TransferState) {
                    if (state == TransferState.COMPLETED) {
                        m.url = "${login?.AWS_CDN_URL}/$key"
                        renderMedia()
                        maybeSendAfterUploads()
                    } else if (state == TransferState.FAILED) {
                        onUploadFailed(m)
                    }
                }
                override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) = Unit
                override fun onError(id: Int, ex: Exception) {
                    Log.e(TAG, "upload failed: ${ex.message}")
                    onUploadFailed(m)
                }
            })
        }
    }

    private fun onUploadFailed(m: Media) {
        m.failed = true
        if (_binding == null) return
        if (m.isVideo) { if (video === m) video = null } else { if (photo === m) photo = null }
        renderMedia()
        showError(binding.errMedia, "Couldn't upload the ${if (m.isVideo) "video" else "photo"}. Please add it again.")
        if (sendWhenUploaded) {
            sendWhenUploaded = false
            setSending(false)
        }
    }

    private fun uploading() = listOfNotNull(photo, video).any { it.url == null && !it.failed }

    private fun maybeSendAfterUploads() {
        if (sendWhenUploaded && !uploading()) {
            sendWhenUploaded = false
            send()
        }
    }

    // ── Send ──────────────────────────────────────────────────────────────────────────────

    private fun onSend() {
        if (sending) return
        hideKeyboard()
        val okType = problem != null
        styleTiles(error = !okType)
        showError(binding.errType, if (okType) null else "Choose what went wrong.")
        val okWhere = place != null
        showError(binding.errWhere, if (okWhere) null else "Choose where it happened.")
        binding.boxWhere.setBackgroundResource(if (okWhere) R.drawable.bg_help_field else R.drawable.bg_help_field_error)
        val okMessage = validateMessage()
        if (!okType || !okWhere || !okMessage) {
            val first = listOf(binding.errType to binding.grid, binding.errWhere to binding.boxWhere,
                binding.errMessage to binding.boxMessage).firstOrNull { it.first.isVisible }?.second
            first?.let { v -> binding.scroll.post { binding.scroll.smoothScrollTo(0, (v.top - px(com.intuit.sdp.R.dimen._40sdp)).coerceAtLeast(0)) } }
            return
        }
        setSending(true)
        if (uploading()) {
            sendWhenUploaded = true
            return
        }
        send()
    }

    private fun setSending(on: Boolean) {
        sending = on
        val b = _binding ?: return
        b.btnSend.isEnabled = !on
        b.btnSend.alpha = if (on) 0.75f else 1f
        b.pbSend.isVisible = on
        b.ivSend.isVisible = !on
        b.tvSend.text = if (on) "Sending\u2026" else "Report problem"
    }

    private fun appVersion(): String = try {
        val ctx = requireContext()
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        "${info.versionName} (${info.versionCode})"
    } catch (e: Exception) { "" }

    private fun deviceInfo(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"

    private fun send() {
        val login = me()
        val p = problem ?: return setSending(false)
        val where = place ?: return setSending(false)
        val message = binding.etMessage.text?.toString()?.trim().orEmpty()
        val photoUrl = photo?.url
        val videoUrl = video?.url
        val shareDevice = binding.swDevice.isChecked
        val version = appVersion()
        val device = if (shareDevice) deviceInfo() else null
        val username = login?.username.orEmpty()
        // contact-us stores only message / phone / imageUrl: everything else also goes in the text.
        val full = buildString {
            append("[Report a problem] ").append(p.label).append(" \u00B7 ").append(where)
            append("\n\n").append(message).append("\n\n")
            gift?.let { append(it).append("\n") }
            if (videoUrl != null) append("Video: ").append(videoUrl).append("\n")
            append("User: @").append(username)
            if (shareDevice) {
                if (version.isNotEmpty()) append(" \u00B7 App ").append(version)
                append(" \u00B7 ").append(device)
            }
        }
        viewModel.hitContactUsDataApi(
            token = "Bearer " + login?.authToken,
            request = ContactUsRequest(
                message = full,
                imageUrl = photoUrl,
                category = "Report a problem",
                imageUrls = listOfNotNull(photoUrl),
                username = username,
                appVersion = if (shareDevice) version else null,
                problemType = p.label,
                place = where,
                videoUrl = videoUrl,
                deviceInfo = device
            )
        )
    }

    private fun setObserver() {
        viewModel.getContactUsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        Toast.makeText(requireContext(), "Thanks! Your report has been sent.", Toast.LENGTH_SHORT).show()
                        findNavController().popBackStack()
                    } else {
                        setSending(false)
                        Toast.makeText(requireContext(), it.data?.message?.takeIf { m -> m.isNotBlank() }
                            ?: "Couldn't send. Please try again.", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.LOADING -> Unit
                Status.ERROR -> {
                    Log.e(TAG, "report failed: ${it.message}")
                    setSending(false)
                    Toast.makeText(requireContext(), "Couldn't send. Check your internet and try again.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
