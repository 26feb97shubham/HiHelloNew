package com.app.hihlo.ui.profile.fragment

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.ColorDrawable
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.DialogDeleteLinkBinding
import com.app.hihlo.databinding.ItemLinkRowBinding
import com.app.hihlo.databinding.ItemLinksHeadingBinding
import com.app.hihlo.databinding.SheetProfileLinksBinding
import com.app.hihlo.utils.ProfileLinkItem
import com.app.hihlo.utils.SocialLinkPrefs
import com.app.hihlo.utils.SolidSheet
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.intuit.sdp.R as Sdp

/**
 * Links of my own profile (Ajay screenshots 2026-12-26): "Your links" with a pencil, "Add more"
 * with a plus, and one page to add, change or delete a link. "Other" has a photo and a name.
 * Links are kept on the phone (SocialLinkPrefs): the backend has no field for them.
 */
class ProfileLinksSheet : BottomSheetDialogFragment() {

    companion object {
        /** Fragment result: a link was added, changed or deleted. */
        const val CHANGED = "profileLinksChanged"
        private const val TAG = "ProfileLinksSheet"
        private const val ARG_USER = "user"
        private const val ARG_SCREEN = "screen"
        private const val ARG_NAV_BAR = "navBar"
        private const val SHEET_COLOR = 0xFF111111.toInt()
        private const val PHOTO_SIZE = 384

        /** [screen] is the height of the window, [navBar] the system buttons in it. */
        fun show(manager: FragmentManager, userId: String, screen: Int, navBar: Int) {
            if (userId.isBlank() || manager.isStateSaved || manager.findFragmentByTag(TAG) != null) return
            ProfileLinksSheet().apply {
                arguments = bundleOf(ARG_USER to userId, ARG_SCREEN to screen, ARG_NAV_BAR to navBar)
            }.show(manager, TAG)
        }
    }

    private enum class Page { LIST, FORM }

    private var _binding: SheetProfileLinksBinding? = null
    private val userId get() = requireArguments().getString(ARG_USER).orEmpty()
    private val adapter = LinksAdapter()
    private var page = Page.LIST
    private var platform = LinkPlatform.OTHER
    /** The link in the form; null while a new one is written. */
    private var editing: ProfileLinkItem? = null
    /** Photo picked in this form, written to the phone on Save. */
    private var newPhoto: Bitmap? = null
    private var busy = false

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && page == Page.FORM) readPhoto(uri)
    }

    /** Back in the form goes to the list; in the list it closes the sheet. */
    private val pageBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = openList()
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        SheetProfileLinksBinding.inflate(inflater, container, false).also { _binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = _binding ?: return
        binding.links.adapter = adapter
        binding.links.itemAnimator = null
        binding.back.setOnClickListener { openList() }
        binding.save.setOnClickListener { save() }
        binding.delete.setOnClickListener { confirmDelete() }
        binding.addPhoto.setOnClickListener {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.linkInput.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) save()
            action == EditorInfo.IME_ACTION_DONE
        }
        (dialog as? BottomSheetDialog)?.onBackPressedDispatcher?.addCallback(viewLifecycleOwner, pageBack)
        adapter.show(SocialLinkPrefs.loadLinks(requireContext(), userId))
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog ?: return
        // The form gets shorter with the keyboard; the sheet itself stays where it is.
        @Suppress("DEPRECATION")
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        SolidSheet.apply(dialog, SHEET_COLOR, resources.getDimension(Sdp.dimen._15sdp), expand = false, dim = 0.6f)
        val navBar = requireArguments().getInt(ARG_NAV_BAR)
        // One height for every page, so the sheet never jumps; a low screen gets what fits.
        val height = minOf(
            resources.getDimensionPixelSize(Sdp.dimen._410sdp) + navBar,
            requireArguments().getInt(ARG_SCREEN) * 9 / 10
        )
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.updateLayoutParams { this.height = height }
        dialog.behavior.apply {
            maxHeight = height
            isFitToContents = true
            peekHeight = height
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        applyPage()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // -- Pages --------------------------------------------------------------------------------

    private fun openList() {
        page = Page.LIST
        applyPage()
    }

    private fun openForm(kind: LinkPlatform, link: ProfileLinkItem?) {
        val binding = _binding ?: return
        platform = kind
        editing = link
        newPhoto = null
        val isOther = kind == LinkPlatform.OTHER
        binding.title.text = if (link == null) "Add link" else "Edit link"
        binding.platform.isVisible = !isOther
        binding.platformIcon.setImageResource(kind.icon)
        binding.platformName.text = kind.label
        binding.other.isVisible = isOther
        binding.nameInput.setText(if (isOther) link?.title.orEmpty() else "")
        binding.linkInput.setText(link?.url.orEmpty().removePrefix("https://"))
        binding.linkInput.hint = kind.hint
        binding.linkNote.text = kind.note
        binding.linkLabel.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = resources.getDimensionPixelSize(if (isOther) Sdp.dimen._13sdp else Sdp.dimen._12sdp)
        }
        binding.delete.isVisible = link != null
        showPhoto()
        binding.form.scrollTo(0, 0)
        page = Page.FORM
        applyPage()
        // The cursor stands in the first box. The keyboard comes by itself only where it covers nothing.
        startTyping(if (isOther) binding.nameInput else binding.linkInput, withKeyboard = link == null && !isOther)
    }

    private fun startTyping(input: EditText, withKeyboard: Boolean) {
        input.requestFocus()
        input.setSelection(input.length())
        if (!withKeyboard) return
        input.post {
            val window = dialog?.window ?: return@post
            if (page == Page.FORM) WindowInsetsControllerCompat(window, input).show(WindowInsetsCompat.Type.ime())
        }
    }

    private fun applyPage() {
        val binding = _binding ?: return
        val form = page == Page.FORM
        binding.listHeader.isVisible = !form
        binding.pageHeader.isVisible = form
        binding.headerLine.isVisible = form
        binding.links.isVisible = !form
        binding.form.isVisible = form
        if (!form) hideKeyboard()
        pageBack.isEnabled = form
        // A dragged form would lose what is typed.
        (dialog as? BottomSheetDialog)?.behavior?.isDraggable = !form
    }

    private fun hideKeyboard() {
        val window = dialog?.window ?: return
        window.currentFocus?.clearFocus()
        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
    }

    // -- Photo of "Other" ---------------------------------------------------------------------

    private fun readPhoto(uri: Uri) {
        val resolver = requireContext().applicationContext.contentResolver
        viewLifecycleOwner.lifecycleScope.launch {
            val photo = withContext(Dispatchers.IO) {
                runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val scale = PHOTO_SIZE.toFloat() / minOf(info.size.width, info.size.height)
                        if (scale < 1f) {
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt().coerceAtLeast(1),
                                (info.size.height * scale).toInt().coerceAtLeast(1)
                            )
                        }
                    }
                }.getOrNull()
            }
            if (photo == null) return@launch toast("Couldn't open this photo.")
            if (page != Page.FORM) return@launch
            newPhoto = ThumbnailUtils.extractThumbnail(photo, PHOTO_SIZE, PHOTO_SIZE)
            showPhoto()
        }
    }

    private fun showPhoto() {
        val binding = _binding ?: return
        val photo = newPhoto ?: editing?.photo(requireContext())
        val padding = if (photo == null) resources.getDimensionPixelSize(Sdp.dimen._15sdp) else 0
        binding.photo.setPadding(padding, padding, padding, padding)
        if (photo == null) binding.photo.setImageResource(R.drawable.ic_cx_photo) else binding.photo.showRound(photo)
        binding.photoText.text = if (photo == null) "Add photo" else "Change photo"
    }

    // -- Changes ------------------------------------------------------------------------------

    private fun save() {
        val binding = _binding ?: return
        if (busy) return
        val kind = platform
        val old = editing
        val name = binding.nameInput.text.toString().trim()
        if (kind == LinkPlatform.OTHER && name.isEmpty()) return toast("Write a name.")
        val typed = binding.linkInput.text.toString().trim()
        if (typed.isEmpty()) return toast("Paste your link.")
        val url = kind.toUrl(typed) ?: return toast(
            if (kind.hosts.isEmpty()) "Enter a valid link." else "Enter a valid ${kind.label} link."
        )
        val title = when {
            kind == LinkPlatform.OTHER -> name
            old != null && old.title.isNotBlank() -> old.title
            else -> kind.label
        }
        val base = old ?: ProfileLinkItem()
        val photo = newPhoto
        val context = requireContext().applicationContext
        busy = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val photoUri = if (photo == null) base.customImageUri else withContext(Dispatchers.IO) {
                    runCatching { writePhoto(context, photo) }.getOrNull()
                } ?: return@launch toast("Couldn't save the photo.")
                change { links ->
                    val link = base.copy(url = url, title = title, iconType = kind.key, customImageUri = photoUri)
                    if (links.any { it.id == link.id }) links.map { if (it.id == link.id) link else it } else links + link
                }
                if (photo != null) deletePhoto(context, old?.customImageUri)
            } finally {
                busy = false
            }
        }
    }

    private fun writePhoto(context: Context, photo: Bitmap): String {
        val folder = File(context.filesDir, "profile_links").apply { mkdirs() }
        val file = File(folder, "${System.currentTimeMillis()}.png")
        file.outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.toUri().toString()
    }

    /** Only copies made by [writePhoto]. */
    private fun deletePhoto(context: Context, uri: String?) {
        val file = File(uri?.toUri()?.takeIf { it.scheme == "file" }?.path ?: return)
        if (file.parentFile == File(context.filesDir, "profile_links")) file.delete()
    }

    private fun confirmDelete() {
        val link = editing ?: return
        hideKeyboard()
        val binding = DialogDeleteLinkBinding.inflate(layoutInflater)
        val popup = Dialog(requireContext())
        popup.requestWindowFeature(Window.FEATURE_NO_TITLE)
        popup.setContentView(binding.root)
        popup.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(resources.getDimensionPixelSize(Sdp.dimen._240sdp), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        binding.cancel.setOnClickListener { popup.dismiss() }
        binding.confirm.setOnClickListener {
            popup.dismiss()
            change { links -> links.filterNot { it.id == link.id } }
            deletePhoto(requireContext(), link.customImageUri)
        }
        popup.show()
    }

    private fun change(edit: (List<ProfileLinkItem>) -> List<ProfileLinkItem>) {
        val links = edit(SocialLinkPrefs.loadLinks(requireContext(), userId))
        SocialLinkPrefs.saveLinks(requireContext(), userId, links)
        adapter.show(links)
        setFragmentResult(CHANGED, bundleOf())
        openList()
    }

    private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    // -- List ---------------------------------------------------------------------------------

    private sealed interface Row {
        data class Heading(val text: String) : Row
        data class Saved(val link: ProfileLinkItem, val last: Boolean) : Row
        data class Add(val platform: LinkPlatform, val last: Boolean) : Row
    }

    private inner class LinksAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows: List<Row> = emptyList()
        private var hasSaved = false

        inner class HeadingHolder(val binding: ItemLinksHeadingBinding) : RecyclerView.ViewHolder(binding.root)
        inner class LinkHolder(val binding: ItemLinkRowBinding) : RecyclerView.ViewHolder(binding.root)

        fun show(links: List<ProfileLinkItem>) {
            hasSaved = links.isNotEmpty()
            val used = links.map { LinkPlatform.of(it) }.toSet() - LinkPlatform.OTHER
            val left = LinkPlatform.entries - used
            rows = buildList {
                if (hasSaved) add(Row.Heading("Your links"))
                links.forEachIndexed { i, link -> add(Row.Saved(link, i == links.lastIndex)) }
                if (hasSaved) add(Row.Heading("Add more"))
                left.forEachIndexed { i, platform -> add(Row.Add(platform, i == left.lastIndex)) }
            }
            notifyDataSetChanged()
        }

        override fun getItemCount() = rows.size

        override fun getItemViewType(position: Int) = if (rows[position] is Row.Heading) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 0) HeadingHolder(ItemLinksHeadingBinding.inflate(inflater, parent, false))
            else LinkHolder(ItemLinkRowBinding.inflate(inflater, parent, false))
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Heading -> (holder as HeadingHolder).binding.heading.text = row.text
                is Row.Saved -> (holder as LinkHolder).binding.showSaved(row)
                is Row.Add -> (holder as LinkHolder).binding.showAdd(row)
            }
        }

        private fun ItemLinkRowBinding.showSaved(row: Row.Saved) {
            val link = row.link
            val kind = LinkPlatform.of(link)
            setHeight(Sdp.dimen._42sdp)
            icon.showIcon(kind, link)
            name.text = link.title.ifBlank { kind.label }
            name.setTypeface(ResourcesCompat.getFont(root.context, R.font.app_font_bold))
            url.isVisible = true
            url.text = link.shownUrl()
            action.setImageResource(R.drawable.ic_qr_pencil)
            action.contentDescription = "Edit link"
            action.alpha = 1f
            line.isVisible = !row.last
            root.setOnClickListener { openForm(kind, link) }
        }

        private fun ItemLinkRowBinding.showAdd(row: Row.Add) {
            // Lower rows once there are saved links, as in his second screenshot.
            setHeight(if (hasSaved) Sdp.dimen._35sdp else Sdp.dimen._40sdp)
            icon.showIcon(row.platform, null)
            name.text = row.platform.label
            name.setTypeface(ResourcesCompat.getFont(root.context, R.font.app_font_regular))
            url.isVisible = false
            action.setImageResource(R.drawable.ic_link_plus)
            action.contentDescription = "Add link"
            line.isVisible = !row.last
            root.setOnClickListener { openForm(row.platform, null) }
        }

        private fun ItemLinkRowBinding.setHeight(dimen: Int) =
            root.updateLayoutParams { height = resources.getDimensionPixelSize(dimen) }

        private fun ImageView.showIcon(kind: LinkPlatform, link: ProfileLinkItem?) {
            val photo = link?.photo(context)
            if (photo != null) showRound(photo) else setImageResource(kind.icon)
        }
    }
}

/** What can be linked, in the order of the sheet. [base] turns a bare username into a link. */
internal enum class LinkPlatform(
    val key: String,
    val label: String,
    val icon: Int,
    val hint: String,
    val note: String = "Paste your profile link.",
    val hosts: List<String> = emptyList(),
    private val base: String = ""
) {
    INSTAGRAM("instagram", "Instagram", R.drawable.ic_link_instagram, "instagram.com/username",
        hosts = listOf("instagram.com", "instagr.am"), base = "instagram.com/"),
    YOUTUBE("youtube", "YouTube", R.drawable.ic_link_youtube, "youtube.com/@username",
        hosts = listOf("youtube.com", "youtu.be"), base = "youtube.com/@"),
    FACEBOOK("facebook", "Facebook", R.drawable.ic_link_facebook, "facebook.com/username",
        hosts = listOf("facebook.com", "fb.com", "fb.me", "fb.watch"), base = "facebook.com/"),
    WHATSAPP("whatsapp", "WhatsApp", R.drawable.ic_link_whatsapp, "wa.me/919876543210",
        note = "Paste your WhatsApp link.", hosts = listOf("wa.me", "whatsapp.com"), base = "wa.me/"),
    X("x", "X", R.drawable.ic_link_x, "x.com/username",
        hosts = listOf("x.com", "twitter.com"), base = "x.com/"),
    TELEGRAM("telegram", "Telegram", R.drawable.ic_link_telegram, "t.me/username",
        hosts = listOf("t.me", "telegram.me", "telegram.dog"), base = "t.me/"),
    LINKEDIN("linkedin", "LinkedIn", R.drawable.ic_link_linkedin, "linkedin.com/in/username",
        hosts = listOf("linkedin.com", "lnkd.in"), base = "linkedin.com/in/"),
    WEBSITE("web", "Website", R.drawable.ic_link_website, "www.example.com", note = "Paste your website link."),
    OTHER("other", "Other", R.drawable.ic_link_other, "www.example.com", note = "Paste any link.");

    /** The link to keep, or null when [typed] is not a link of this platform. */
    fun toUrl(typed: String): String? {
        val hasScheme = typed.startsWith("http://", true) || typed.startsWith("https://", true)
        if (!hasScheme && base.isNotEmpty()) {
            if (this == WHATSAPP) {
                // wa.me takes the full number, digits only.
                val number = typed.filterNot { it in "+ -()" }
                if (number.length in 8..15 && number.all { it.isDigit() }) return "https://$base$number"
            }
            val username = typed.removePrefix("@")
            if (this != WHATSAPP && hosts.none { username.startsWith(it, true) || username.startsWith("www.", true) } &&
                username.matches(Regex("[A-Za-z0-9._-]+"))
            ) return "https://$base$username"
        }
        val url = if (hasScheme) typed else "https://$typed"
        if (!Patterns.WEB_URL.matcher(url).matches()) return null
        val host = url.toUri().host?.lowercase() ?: return null
        if (hosts.isEmpty()) return url
        val ours = hosts.any { host == it || host.endsWith(".$it") }
        // Only the site itself is nobody's profile.
        val hasPath = url.toUri().let { !it.path.isNullOrBlank() && it.path != "/" || it.query != null }
        return url.takeIf { ours && hasPath }
    }

    companion object {
        /** Links saved before this sheet can be of a kind it has no row for: those count as "Other". */
        fun of(link: ProfileLinkItem): LinkPlatform =
            if (link.customImageUri != null) OTHER else entries.firstOrNull { it.key == link.iconType } ?: OTHER
    }
}

/** instagram.com/name, without https://www. */
private fun ProfileLinkItem.shownUrl() =
    url.removePrefix("https://").removePrefix("http://").removePrefix("www.").removeSuffix("/")

private fun ProfileLinkItem.photo(context: Context): Bitmap? {
    val uri = customImageUri?.toUri() ?: return null
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
}

private fun ImageView.showRound(photo: Bitmap) {
    val side = minOf(photo.width, photo.height)
    val square = if (photo.width == photo.height) photo else ThumbnailUtils.extractThumbnail(photo, side, side)
    setImageDrawable(RoundedBitmapDrawableFactory.create(resources, square).apply { isCircular = true })
}
