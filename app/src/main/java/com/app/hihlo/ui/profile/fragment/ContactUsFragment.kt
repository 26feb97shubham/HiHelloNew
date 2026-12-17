package com.app.hihlo.ui.profile.fragment

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.util.Patterns
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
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
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentContactUsBinding
import com.app.hihlo.model.contact_us.request.ContactUsRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.view_model.ContactUsViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars
import com.bumptech.glide.Glide

/**
 * Contact Us, rebuilt to Ajay's screenshot (2026-12-17). The whole page scrolls; the bottom
 * padding follows the keyboard so the field being typed in is never hidden, on any screen size.
 *
 * Form + checks (Ajay: "saari validation"), each shown under its field in red, box edge red:
 * - Topic: one chip must be chosen.
 * - Message: required, at least [MIN_MESSAGE] letters, at most 500 (live "n / 500" counter,
 *   the box can't take more).
 * - Phone (+91): optional if a valid email is given; if typed it must be 10 digits starting 6-9.
 * - Email: optional if a valid phone is given; if typed it must be a real address format.
 *   At least one of the two is needed ("We'll reply on your email or phone").
 * - Screenshots: optional, up to 3, each uploaded to S3 right after picking (same upload as
 *   before); Send waits for uploads still running.
 * Send: one tap only (button locked + spinner while sending), keyboard closes, errors scroll
 * into view. Success = the old "Request has been sent." message and the page closes.
 *
 * Backend (POST contact-us) reads message, phone, imageUrl only. Topic, email, all screenshot
 * links, username and app version are sent as extra fields AND written into the message text,
 * so support sees them even before the backend stores those fields.
 */
class ContactUsFragment : Fragment() {

    companion object {
        private const val TAG = "ContactUs"
        private const val MAX_SHOTS = 3
        private const val MAX_MESSAGE = 500
        private const val MIN_MESSAGE = 10
    }

    private enum class Topic(val label: String, val icon: Int) {
        ACCOUNT("Account", R.drawable.ic_sp_user),
        PAYMENTS("Payments", R.drawable.ic_sd_buy_coins),
        CALLS("Calls", R.drawable.ic_cx_phone),
        BUG("Report a bug", R.drawable.ic_help_bug),
        OTHER("Other", R.drawable.ic_help_dots_circle),
    }

    /** One picked screenshot: shown at once, url set when its upload finishes. */
    private class Shot(val uri: Uri) {
        var url: String? = null
        var failed = false
    }

    private var _binding: FragmentContactUsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ContactUsViewModel by viewModels()

    private var topic: Topic? = null
    private val chipViews = ArrayList<TextView>()
    private val shots = ArrayList<Shot>()
    private var sending = false
    /** Send was tapped while a screenshot was still uploading: send when the last one is done. */
    private var sendWhenUploaded = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentContactUsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar (whole page scrolls, so pad the content, not the page).
        binding.llMain.padForSystemBars(bottom = false)
        followKeyboard()

        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        setUpChips()
        setUpFields()
        prefill()
        renderShots()
        binding.btnSend.setOnClickListener { onSend() }
        setObserver()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        chipViews.clear()
    }

    private fun px(id: Int) = resources.getDimensionPixelSize(id)
    private fun me() = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload

    // ── Keyboard ─────────────────────────────────────────────────────────────────────────

    /**
     * Bottom padding = keyboard height (or the nav bar when it is closed), so everything can be
     * scrolled above the keyboard; the focused field is scrolled into view when it opens.
     */
    private fun followKeyboard() {
        val extra = px(com.intuit.sdp.R.dimen._14sdp)
        ViewCompat.setOnApplyWindowInsetsListener(binding.scroll) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = maxOf(ime, nav))
            if (ime > 0) activity?.currentFocus?.let { f -> v.post { revealField(f) } }
            binding.llMain.updatePadding(bottom = extra)
            insets
        }
        ViewCompat.requestApplyInsets(binding.scroll)
    }

    /** Scrolls so [field]'s box (and its error line) is fully visible. */
    private fun revealField(field: View) {
        val b = _binding ?: return
        val box = (field.parent as? View)?.takeIf { it !== b.llMain } ?: field
        val r = android.graphics.Rect()
        box.getDrawingRect(r)
        b.llMain.offsetDescendantRectToMyCoords(box, r)
        val margin = px(com.intuit.sdp.R.dimen._30sdp)
        val visibleBottom = b.scroll.scrollY + b.scroll.height - b.scroll.paddingBottom
        when {
            r.bottom + margin > visibleBottom -> b.scroll.smoothScrollBy(0, r.bottom + margin - visibleBottom)
            r.top - margin < b.scroll.scrollY -> b.scroll.smoothScrollTo(0, (r.top - margin).coerceAtLeast(0))
        }
    }

    private fun hideKeyboard() {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.root.windowToken, 0)
        activity?.currentFocus?.clearFocus()
    }

    // ── Topic chips ──────────────────────────────────────────────────────────────────────

    private fun setUpChips() {
        val ctx = requireContext()
        val iconSize = px(com.intuit.sdp.R.dimen._10sdp)
        Topic.values().forEach { t ->
            val chip = AppCompatTextView(ctx).apply {
                text = t.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = ResourcesCompat.getFont(ctx, R.font.app_font_semibold)
                includeFontPadding = false
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(px(com.intuit.sdp.R.dimen._9sdp), 0, px(com.intuit.sdp.R.dimen._10sdp), 0)
                compoundDrawablePadding = px(com.intuit.sdp.R.dimen._4sdp)
                ContextCompat.getDrawable(ctx, t.icon)?.mutate()?.let {
                    it.setBounds(0, 0, iconSize, iconSize)
                    setCompoundDrawablesRelative(it, null, null, null)
                }
                compoundDrawableTintList = ColorStateList.valueOf(Color.WHITE)
                tag = t
                setOnClickListener {
                    topic = t
                    styleChips()
                    showError(binding.errTopic, null)
                }
            }
            binding.chips.addView(chip, ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, px(com.intuit.sdp.R.dimen._23sdp)))
            chipViews.add(chip)
        }
        styleChips()
    }

    private fun styleChips() {
        chipViews.forEach { c ->
            c.setBackgroundResource(if (c.tag == topic) R.drawable.bg_saved_chip_selected else R.drawable.bg_saved_chip)
        }
    }

    // ── Fields ───────────────────────────────────────────────────────────────────────────

    private fun setUpFields() {
        binding.etMessage.addTextChangedListener(afterChange {
            val n = binding.etMessage.text?.length ?: 0
            binding.tvCount.text = "$n / $MAX_MESSAGE"
            binding.tvCount.setTextColor(Color.parseColor(if (n >= MAX_MESSAGE) "#FF5C6C" else "#8E8D93"))
            if (binding.errMessage.isVisible) validateMessage()
        })
        binding.etPhone.addTextChangedListener(afterChange {
            if (binding.errPhone.isVisible) validateContact(showMissing = false)
        })
        binding.etEmail.addTextChangedListener(afterChange {
            if (binding.errEmail.isVisible) validateContact(showMissing = false)
        })
        // Check a field when leaving it (not while typing the first time).
        binding.etPhone.setOnFocusChangeListener { _, has -> if (!has && phoneText().isNotEmpty()) validateContact(showMissing = false) }
        binding.etEmail.setOnFocusChangeListener { _, has -> if (!has && emailText().isNotEmpty()) validateContact(showMissing = false) }
        binding.etEmail.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) { hideKeyboard(); true } else false
        }
        // Message box = tap opens the full-screen writer (same as the caption editor, Ajay
        // 2026-12-17): check keeps the text here, back leaves it as it was. 500 limit + counter.
        binding.etMessage.isFocusable = false
        binding.etMessage.isCursorVisible = false
        binding.etMessage.isLongClickable = false
        val openWriter = View.OnClickListener {
            val act = activity ?: return@OnClickListener
            com.app.hihlo.imageVideoConverter.StoryCaptionEditor.open(
                act, "Contact Us", binding.etMessage.text?.toString().orEmpty(),
                label = "Message",
                hint = "Tell us what happened\u2026",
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
        listOf(binding.etPhone, binding.etEmail).forEach { et ->
            et.setOnClickListener { binding.scroll.postDelayed({ revealField(et) }, 250) }
        }
    }

    private fun afterChange(block: () -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) { block() }
    }

    /** Phone and email from the profile when the user saved them. */
    private fun prefill() {
        val p = me() ?: return
        val digits = p.phone.orEmpty().filter { it.isDigit() }
        val local = if (digits.length > 10) digits.takeLast(10) else digits
        if (local.length == 10) binding.etPhone.setText(formatPhone(local))
        p.email?.trim()?.takeIf { Patterns.EMAIL_ADDRESS.matcher(it).matches() }?.let { binding.etEmail.setText(it) }
    }

    /** "98765 43210" like his screenshot. */
    private fun formatPhone(d: String) = if (d.length == 10) d.substring(0, 5) + " " + d.substring(5) else d

    private fun phoneText() = binding.etPhone.text?.toString()?.filter { it.isDigit() }.orEmpty()
    private fun emailText() = binding.etEmail.text?.toString()?.trim().orEmpty()

    private fun showError(view: TextView, text: String?, box: View? = null) {
        view.text = text.orEmpty()
        view.isVisible = text != null
        box?.setBackgroundResource(if (text != null) R.drawable.bg_help_field_error else R.drawable.bg_help_field)
    }

    private fun validateTopic(): Boolean {
        val ok = topic != null
        showError(binding.errTopic, if (ok) null else "Choose what you need help with.")
        return ok
    }

    private fun validateMessage(): Boolean {
        val text = binding.etMessage.text?.toString()?.trim().orEmpty()
        val error = when {
            text.isEmpty() -> "Please write your message."
            text.length < MIN_MESSAGE -> "Please add a little more detail (at least $MIN_MESSAGE characters)."
            text.length > MAX_MESSAGE -> "Message can be at most $MAX_MESSAGE characters."
            else -> null
        }
        showError(binding.errMessage, error, binding.boxMessage)
        return error == null
    }

    /**
     * Phone: 10 digits starting 6-9 (Indian mobile). Email: normal address format. At least one
     * of them is needed; a field that is typed must be valid.
     */
    private fun validateContact(showMissing: Boolean): Boolean {
        val phone = phoneText()
        val email = emailText()
        val phoneError = when {
            phone.isEmpty() -> null
            phone.length != 10 -> "Enter a 10-digit mobile number."
            phone.first() !in '6'..'9' -> "Enter a valid Indian mobile number."
            phone.all { it == phone.first() } -> "Enter a valid mobile number."
            else -> null
        }
        val emailError = when {
            email.isEmpty() -> null
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> "Enter a valid email address."
            else -> null
        }
        val missing = phone.isEmpty() && email.isEmpty()
        showError(binding.errPhone, phoneError ?: if (missing && showMissing) "Add your phone number or email so we can reply." else null, binding.boxPhone)
        showError(binding.errEmail, emailError, binding.boxEmail)
        if (missing && showMissing) binding.boxEmail.setBackgroundResource(R.drawable.bg_help_field_error)
        return phoneError == null && emailError == null && !missing
    }

    // ── Screenshots ──────────────────────────────────────────────────────────────────────

    private val pickShots = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_SHOTS)
    ) { uris ->
        if (_binding == null || uris.isNullOrEmpty()) return@registerForActivityResult
        val room = MAX_SHOTS - shots.size
        if (uris.size > room) {
            showError(binding.errShots, "You can add up to $MAX_SHOTS screenshots.")
        } else {
            showError(binding.errShots, null)
        }
        uris.take(room).forEach { uri ->
            val shot = Shot(uri)
            shots.add(shot)
            upload(shot)
        }
        renderShots()
    }

    private fun renderShots() {
        val b = _binding ?: return
        val row = b.shotsRow
        row.removeAllViews()
        val ctx = requireContext()
        val size = px(com.intuit.sdp.R.dimen._58sdp)
        val gap = px(com.intuit.sdp.R.dimen._6sdp)
        shots.forEach { shot ->
            val tile = FrameLayout(ctx).apply {
                setBackgroundResource(R.drawable.bg_help_add_tile)
                clipToOutline = true
            }
            tile.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                Glide.with(this).load(shot.uri).into(this)
                alpha = if (shot.url == null && !shot.failed) 0.55f else 1f
            }, FrameLayout.LayoutParams(-1, -1))
            if (shot.url == null && !shot.failed) {
                tile.addView(ProgressBar(ctx).apply {
                    indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
                }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._16sdp), px(com.intuit.sdp.R.dimen._16sdp), Gravity.CENTER))
            }
            val remove = FrameLayout(ctx).apply {
                setBackgroundResource(R.drawable.bg_help_remove)
                contentDescription = "Remove screenshot"
                setOnClickListener {
                    shots.remove(shot)
                    showError(binding.errShots, null)
                    renderShots()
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
            row.addView(tile, LinearLayout.LayoutParams(size, size).apply { marginEnd = gap })
        }
        if (shots.size < MAX_SHOTS) {
            val add = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_help_add_tile)
                contentDescription = "Add screenshot"
                setOnClickListener {
                    hideKeyboard()
                    pickShots.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            add.addView(AppCompatImageView(ctx).apply {
                setImageResource(R.drawable.ic_cx_photo)
                imageTintList = ColorStateList.valueOf(Color.parseColor("#D7D6DB"))
            }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._14sdp), px(com.intuit.sdp.R.dimen._14sdp)))
            add.addView(AppCompatTextView(ctx).apply {
                text = "Add"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = ResourcesCompat.getFont(ctx, R.font.app_font_medium)
                includeFontPadding = false
                setTextColor(Color.parseColor("#D7D6DB"))
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._5sdp) })
            row.addView(add, LinearLayout.LayoutParams(size, size))
        }
    }

    /** Same S3 upload as the old page (bucket + keys from login), one file per screenshot. */
    private fun upload(shot: Shot) {
        val ctx = requireContext().applicationContext
        val login = me()
        val s3 = login?.S3Details
        val file = try { MediaUtils.uriToFile(shot.uri, requireActivity()) } catch (e: Exception) { null }
        if (file == null || s3 == null) {
            shot.failed = true
            onUploadFailed(shot)
            return
        }
        val key = "${System.currentTimeMillis()}_${shots.indexOf(shot)}"
        val client = AmazonS3Client(BasicAWSCredentials(s3.ACCESS_KEY ?: "", s3.SECRET_KEY ?: ""))
        val tu = TransferUtility.builder().context(ctx).s3Client(client).build()
        tu.upload(s3.BUCKET_NAME ?: "", key, file).setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                if (state == TransferState.COMPLETED) {
                    shot.url = "${login?.AWS_CDN_URL}/$key"
                    renderShots()
                    maybeSendAfterUploads()
                } else if (state == TransferState.FAILED) {
                    shot.failed = true
                    onUploadFailed(shot)
                }
            }
            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) = Unit
            override fun onError(id: Int, ex: Exception) {
                Log.e(TAG, "screenshot upload failed: ${ex.message}")
                shot.failed = true
                onUploadFailed(shot)
            }
        })
    }

    private fun onUploadFailed(shot: Shot) {
        if (_binding == null) return
        shots.remove(shot)
        renderShots()
        showError(binding.errShots, "Couldn't upload a screenshot. Please add it again.")
        if (sendWhenUploaded) {
            sendWhenUploaded = false
            setSending(false)
        }
    }

    private fun uploading() = shots.any { it.url == null && !it.failed }

    private fun maybeSendAfterUploads() {
        if (sendWhenUploaded && !uploading()) {
            sendWhenUploaded = false
            send()
        }
    }

    // ── Send ─────────────────────────────────────────────────────────────────────────────

    private fun onSend() {
        if (sending) return
        hideKeyboard()
        val okTopic = validateTopic()
        val okMessage = validateMessage()
        val okContact = validateContact(showMissing = true)
        if (!okTopic || !okMessage || !okContact) {
            // Scroll to the first problem.
            val first = listOf(binding.errTopic to binding.chips, binding.errMessage to binding.boxMessage,
                binding.errPhone to binding.boxPhone, binding.errEmail to binding.boxEmail)
                .firstOrNull { it.first.isVisible }?.second
            first?.let { v -> binding.scroll.post { binding.scroll.smoothScrollTo(0, (v.top - px(com.intuit.sdp.R.dimen._40sdp)).coerceAtLeast(0)) } }
            return
        }
        setSending(true)
        if (uploading()) {
            sendWhenUploaded = true   // sends by itself once the screenshots are up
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
        b.tvSend.text = if (on) "Sending\u2026" else "Send message"
    }

    private fun appVersion(): String = try {
        val ctx = requireContext()
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        "${info.versionName} (${info.versionCode})"
    } catch (e: Exception) { "" }

    private fun send() {
        val login = me()
        val t = topic ?: return setSending(false)
        val message = binding.etMessage.text?.toString()?.trim().orEmpty()
        val phone = phoneText()
        val email = emailText()
        val urls = shots.mapNotNull { it.url }
        val username = login?.username.orEmpty()
        val version = appVersion()
        // Until the backend stores the new fields, support also gets them in the message text.
        val full = buildString {
            append("[").append(t.label).append("] ").append(message)
            append("\n\n")
            if (email.isNotEmpty()) append("Email: ").append(email).append("\n")
            if (urls.size > 1) append("Screenshots: ").append(urls.joinToString(" ")).append("\n")
            append("User: @").append(username)
            if (version.isNotEmpty()) append(" \u00B7 App ").append(version)
        }
        viewModel.hitContactUsDataApi(
            token = "Bearer " + login?.authToken,
            request = ContactUsRequest(
                message = full,
                phone = if (phone.isNotEmpty()) "+91$phone" else null,
                imageUrl = urls.firstOrNull(),
                category = t.label,
                email = email.ifEmpty { null },
                imageUrls = urls,
                username = username,
                appVersion = version
            )
        )
    }

    private fun setObserver() {
        viewModel.getContactUsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        Toast.makeText(requireContext(), "Request has been sent.", Toast.LENGTH_SHORT).show()
                        findNavController().popBackStack()
                    } else {
                        setSending(false)
                        Toast.makeText(requireContext(), it.data?.message?.takeIf { m -> m.isNotBlank() }
                            ?: "Couldn't send. Please try again.", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.LOADING -> Unit   // the button shows "Sending..."
                Status.ERROR -> {
                    Log.e(TAG, "contact-us failed: ${it.message}")
                    setSending(false)
                    Toast.makeText(requireContext(), "Couldn't send. Check your internet and try again.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
