package com.app.hihlo.ui.chat.bottom_sheet

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.DialogDeleteQuickReplyBinding
import com.app.hihlo.databinding.ItemQuickReplyBinding
import com.app.hihlo.databinding.SheetQuickReplyBinding
import com.app.hihlo.ui.chat.QuickReplies
import com.app.hihlo.ui.chat.QuickReply
import com.app.hihlo.utils.SolidSheet
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

/**
 * Quick reply of a chat (Ajay screenshots 2026-12-25): the saved replies, a tap picks one; plus
 * opens "Edit messages", and from there one reply is added, changed or deleted.
 */
class QuickReplySheet : BottomSheetDialogFragment() {

    companion object {
        /** Fragment result: the message that was picked. */
        const val RESULT = "quickReply"
        const val PICKED = "picked"
        private const val TAG = "QuickReplySheet"
        private const val ARG_HEIGHT = "height"
        private const val ARG_NAV_BAR = "navBar"
        private const val SHEET_COLOR = 0xFF111111.toInt()

        /** [height] is from under the chat header to the end of the screen, [navBar] the system buttons in it. */
        fun show(manager: FragmentManager, height: Int, navBar: Int) {
            if (manager.isStateSaved || manager.findFragmentByTag(TAG) != null) return
            QuickReplySheet().apply {
                arguments = bundleOf(ARG_HEIGHT to height, ARG_NAV_BAR to navBar)
            }.show(manager, TAG)
        }
    }

    private enum class Page { LIST, EDIT, FORM }

    private var _binding: SheetQuickReplyBinding? = null
    private var replies: List<QuickReply> = emptyList()
    private val adapter = RepliesAdapter()
    private var page = Page.LIST
    /** The reply in the form; null while a new one is written. */
    private var editing: QuickReply? = null
    private var busy = false

    /** Back goes to the page before; from the list it closes the sheet. */
    private val pageBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = goBack()
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        SheetQuickReplyBinding.inflate(inflater, container, false).also { _binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = _binding ?: return
        binding.replies.adapter = adapter
        binding.replies.itemAnimator = null
        binding.openEdit.setOnClickListener { open(Page.EDIT) }
        binding.back.setOnClickListener { goBack() }
        binding.addNew.setOnClickListener { openForm(null) }
        binding.save.setOnClickListener { save() }
        binding.delete.setOnClickListener { confirmDelete() }
        (dialog as? BottomSheetDialog)?.onBackPressedDispatcher?.addCallback(viewLifecycleOwner, pageBack)
        showReplies(QuickReplies.saved(requireContext()))
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                showReplies(QuickReplies.refresh(requireContext()))
            } catch (e: QuickReplies.SaveException) {
                // What this phone has stays on the screen.
                if (replies.isEmpty()) toast(e.message)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog ?: return
        // The form gets shorter with the keyboard; the sheet itself stays where it is.
        @Suppress("DEPRECATION")
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        SolidSheet.apply(dialog, SHEET_COLOR, resources.getDimension(com.intuit.sdp.R.dimen._15sdp), expand = false, dim = 0.53f)
        val height = requireArguments().getInt(ARG_HEIGHT)
        val navBar = requireArguments().getInt(ARG_NAV_BAR)
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.updateLayoutParams { this.height = height }
        dialog.behavior.apply {
            maxHeight = height
            isFitToContents = true
            peekHeight = navBar + minOf(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._299sdp), (height - navBar) * 2 / 3)
        }
        keepNavBarSolid(dialog, navBar)
        applyPage()
    }

    /** While the sheet is half open its list runs on below the screen: it must not show behind the system buttons. */
    private fun keepNavBarSolid(dialog: BottomSheetDialog, navBar: Int) {
        val container = dialog.findViewById<FrameLayout>(com.google.android.material.R.id.container) ?: return
        if (navBar <= 0 || container.findViewWithTag<View>(TAG) != null) return
        val cover = View(requireContext()).apply {
            tag = TAG
            setBackgroundColor(SHEET_COLOR)
            isClickable = true
        }
        container.addView(cover, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, navBar, Gravity.BOTTOM))
        dialog.behavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(sheet: View, state: Int) = Unit

            // Goes down with the sheet when it is closed.
            override fun onSlide(sheet: View, offset: Float) {
                val room = (sheet.parent as View).height - navBar
                cover.translationY = (sheet.top - room).coerceIn(0, navBar).toFloat()
            }
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ── Pages ─────────────────────────────────────────────────────────────────────────────────

    private fun open(next: Page) {
        page = next
        applyPage()
    }

    private fun goBack() {
        when (page) {
            Page.FORM -> open(Page.EDIT)
            Page.EDIT -> open(Page.LIST)
            Page.LIST -> dismiss()
        }
    }

    private fun openForm(reply: QuickReply?) {
        val binding = _binding ?: return
        editing = reply
        binding.shortcutInput.setText(reply?.shortcut.orEmpty())
        binding.messageInput.setText(reply?.message.orEmpty())
        binding.delete.isVisible = reply != null
        binding.form.scrollTo(0, 0)
        open(Page.FORM)
        startTyping(withKeyboard = reply == null)
    }

    /**
     * The cursor stands in the first box as soon as the form opens (Ajay 2026-12-26). A new reply
     * gets the keyboard too; an existing one only on a tap, so that Delete is not covered.
     */
    private fun startTyping(withKeyboard: Boolean) {
        val input = _binding?.shortcutInput ?: return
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
        binding.listHeader.isVisible = page == Page.LIST
        binding.pageHeader.isVisible = page != Page.LIST
        binding.headerLine.isVisible = page != Page.LIST
        binding.title.text = when {
            page != Page.FORM -> "Edit messages"
            editing == null -> "Add quick reply"
            else -> "Edit quick reply"
        }
        binding.addNew.isVisible = page == Page.EDIT
        binding.save.isVisible = page == Page.FORM
        binding.replies.isVisible = page != Page.FORM
        binding.form.isVisible = page == Page.FORM
        showEmpty()
        adapter.editable = page != Page.LIST
        adapter.notifyDataSetChanged()
        if (page != Page.FORM) hideKeyboard()
        pageBack.isEnabled = page != Page.LIST
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            // A half open or dragged form would lose what is typed.
            isDraggable = page != Page.FORM
            if (page != Page.LIST) state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    private fun hideKeyboard() {
        val window = dialog?.window ?: return
        window.currentFocus?.clearFocus()
        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
    }

    private fun showReplies(list: List<QuickReply>) {
        if (list == replies && adapter.itemCount > 0) return
        replies = list
        adapter.notifyDataSetChanged()
        showEmpty()
    }

    private fun showEmpty() {
        val binding = _binding ?: return
        binding.empty.isVisible = replies.isEmpty() && page != Page.FORM
        binding.empty.text = if (page == Page.LIST) "No quick replies yet.\nTap + to add one." else "No quick replies yet."
    }

    // ── Changes ───────────────────────────────────────────────────────────────────────────────

    private fun save() {
        val binding = _binding ?: return
        val shortcut = binding.shortcutInput.text.toString().trim()
        val message = binding.messageInput.text.toString().trim()
        val old = editing
        if (message.isEmpty()) return toast("Write your message.")
        if (replies.any { it.id != old?.id && shortcut.isNotEmpty() && it.shortcut.equals(shortcut, ignoreCase = true) }) {
            return toast("You already use this shortcut.")
        }
        change {
            if (old == null) QuickReplies.add(requireContext(), shortcut, message)
            else QuickReplies.edit(requireContext(), old.id, shortcut, message)
        }
    }

    private fun confirmDelete() {
        val reply = editing ?: return
        val binding = DialogDeleteQuickReplyBinding.inflate(layoutInflater)
        val popup = Dialog(requireContext())
        popup.requestWindowFeature(Window.FEATURE_NO_TITLE)
        popup.setContentView(binding.root)
        popup.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._240sdp), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        binding.cancel.setOnClickListener { popup.dismiss() }
        binding.confirm.setOnClickListener {
            popup.dismiss()
            change { QuickReplies.delete(requireContext(), reply.id) }
        }
        popup.show()
    }

    /** Back to "Edit messages" when the server has it; otherwise the form stays as it is. */
    private fun change(send: suspend () -> List<QuickReply>) {
        if (busy) return
        setBusy(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                showReplies(send())
                if (page == Page.FORM) open(Page.EDIT)
            } catch (e: QuickReplies.SaveException) {
                toast(e.message)
            } finally {
                setBusy(false)
            }
        }
    }

    private fun setBusy(on: Boolean) {
        busy = on
        val alpha = if (on) 0.4f else 1f
        _binding?.save?.alpha = alpha
        _binding?.delete?.alpha = alpha
    }

    private fun toast(text: String?) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    private inner class RepliesAdapter : RecyclerView.Adapter<RepliesAdapter.Row>() {
        var editable = false

        inner class Row(val binding: ItemQuickReplyBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Row(ItemQuickReplyBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = replies.size

        override fun onBindViewHolder(holder: Row, position: Int) {
            val reply = replies[position]
            holder.binding.apply {
                number.text = "${position + 1}."
                shortcut.text = reply.shortcut
                shortcut.isVisible = reply.shortcut.isNotEmpty()
                message.text = reply.message
                edit.isInvisible = !editable
                edit.setOnClickListener { openForm(reply) }
                root.setOnClickListener { if (editable) openForm(reply) else pick(reply) }
            }
        }
    }

    private fun pick(reply: QuickReply) {
        setFragmentResult(RESULT, bundleOf(PICKED to reply.message))
        dismiss()
    }
}
