package com.app.hihlo.ui.profile.fragment

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.cardview.widget.CardView
import com.app.hihlo.R
import com.app.hihlo.utils.DialogBack
import com.app.hihlo.utils.ProfileLinkItem
import com.app.hihlo.utils.SocialLinkPrefs
import com.bumptech.glide.Glide

/**
 * Profile links as two full pages, like Instagram (Ajay's screenshots, 2026-12-08), in the
 * app theme (pink check, not blue):
 *  - "Links": back, "Add link" row, note, saved links (tap one to edit it).
 *  - "Add link" / "Edit link": back, pink round check, URL and Title fields, Delete when editing.
 * Links are still kept on the phone (SocialLinkPrefs): the backend has no links field.
 */
object ProfileLinksScreen {

    /** Opens the Links page. [onChanged] runs after any add / edit / delete. */
    fun open(context: Context, userId: String, onChanged: () -> Unit) {
        val dialog = fullScreenDialog(context)
        val root = LayoutInflater.from(context).inflate(R.layout.screen_profile_links, null)
        dialog.setContentView(root)
        sizeWindow(dialog)

        val list = root.findViewById<LinearLayout>(R.id.linksList)
        fun render() {
            renderLinks(context, userId, list) { item ->
                openEditor(context, userId, item) {
                    render()
                    onChanged()
                }
            }
        }

        root.findViewById<View>(R.id.btnLinksBack).setOnClickListener { dialog.dismiss() }
        DialogBack.handle(dialog) { dialog.dismiss() }
        root.findViewById<View>(R.id.rowAddLink).setOnClickListener {
            openEditor(context, userId, null) {
                render()
                onChanged()
            }
        }
        render()
        dialog.show()
    }

    private fun fullScreenDialog(context: Context) =
        ComponentDialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)

    private fun sizeWindow(dialog: ComponentDialog) {
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            statusBarColor = Color.BLACK
            navigationBarColor = Color.BLACK
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    private fun renderLinks(
        context: Context,
        userId: String,
        container: LinearLayout,
        onTap: (ProfileLinkItem) -> Unit
    ) {
        container.removeAllViews()
        val inflater = LayoutInflater.from(context)
        SocialLinkPrefs.loadLinks(context, userId).forEach { item ->
            val row = inflater.inflate(R.layout.item_profile_link, container, false)
            val iconCard = row.findViewById<CardView>(R.id.iconCard)
            val ivPlatform = row.findViewById<ImageView>(R.id.ivPlatformIcon)
            val ivCustom = row.findViewById<ImageView>(R.id.ivCustomImage)
            row.findViewById<TextView>(R.id.tvLinkTitle).text =
                item.title.ifBlank { item.getDisplayDomain() }
            row.findViewById<TextView>(R.id.tvLinkUrl).text = item.getDisplayDomain()
            row.findViewById<View>(R.id.tvPrimaryBadge).visibility =
                if (item.isPrimary) View.VISIBLE else View.GONE
            if (item.customImageUri != null) {
                ivCustom.visibility = View.VISIBLE
                ivPlatform.visibility = View.GONE
                Glide.with(context).load(Uri.parse(item.customImageUri)).into(ivCustom)
                iconCard.setCardBackgroundColor(0xFF222222.toInt())
            } else {
                ivCustom.visibility = View.GONE
                ivPlatform.visibility = View.VISIBLE
                val meta = SocialLinkPrefs.getPlatformMeta(item.iconType)
                ivPlatform.setImageResource(meta.iconRes)
                ivPlatform.setColorFilter(
                    if (meta.isDarkIcon) Color.BLACK else Color.WHITE,
                    android.graphics.PorterDuff.Mode.SRC_IN
                )
                iconCard.setCardBackgroundColor(meta.bgColor)
            }
            row.setOnClickListener { onTap(item) }
            container.addView(row)
        }
    }

    /** "Add link" ([existing] null) or "Edit link". [onDone] runs after a save or delete. */
    private fun openEditor(context: Context, userId: String, existing: ProfileLinkItem?, onDone: () -> Unit) {
        val dialog = fullScreenDialog(context)
        val root = LayoutInflater.from(context).inflate(R.layout.screen_profile_add_link, null)
        dialog.setContentView(root)
        sizeWindow(dialog)
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )

        val url = root.findViewById<EditText>(R.id.etLinkUrl)
        val title = root.findViewById<EditText>(R.id.etLinkTitle)
        val save = root.findViewById<View>(R.id.btnAddLinkSave)
        val delete = root.findViewById<View>(R.id.btnDeleteLink)
        root.findViewById<TextView>(R.id.tvAddLinkTitle).text =
            if (existing == null) "Add link" else "Edit link"
        if (existing != null) {
            url.setText(existing.url)
            title.setText(existing.title)
            delete.visibility = View.VISIBLE
        }

        fun refreshSave() {
            val ok = url.text?.toString()?.trim()?.let { isValidUrl(it) } == true
            save.alpha = if (ok) 1f else 0.4f
            save.isEnabled = ok
        }
        url.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = refreshSave()
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        refreshSave()

        root.findViewById<View>(R.id.btnAddLinkBack).setOnClickListener { dialog.dismiss() }
        DialogBack.handle(dialog) { dialog.dismiss() }

        save.setOnClickListener {
            val u = url.text?.toString()?.trim().orEmpty()
            if (!isValidUrl(u)) {
                Toast.makeText(context, "Enter a valid link", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val platform = SocialLinkPrefs.detectPlatform(u)
            val t = title.text?.toString()?.trim().orEmpty()
                .ifBlank { SocialLinkPrefs.getDefaultTitleForPlatform(platform, u) }
            val links = SocialLinkPrefs.loadLinks(context, userId).toMutableList()
            if (existing == null) {
                links.add(ProfileLinkItem(url = u, title = t, iconType = platform))
            } else {
                val i = links.indexOfFirst { it.id == existing.id }
                val updated = existing.copy(url = u, title = t, iconType = platform)
                if (i >= 0) links[i] = updated else links.add(updated)
            }
            SocialLinkPrefs.saveLinks(context, userId, links)
            dialog.dismiss()
            onDone()
        }
        delete.setOnClickListener {
            if (existing == null) return@setOnClickListener
            val links = SocialLinkPrefs.loadLinks(context, userId).filterNot { it.id == existing.id }
            SocialLinkPrefs.saveLinks(context, userId, links)
            dialog.dismiss()
            onDone()
        }
        dialog.show()
        url.requestFocus()
    }

    private fun isValidUrl(raw: String): Boolean {
        if (raw.isBlank() || raw.contains(' ')) return false
        val u = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        return android.util.Patterns.WEB_URL.matcher(u).matches()
    }
}
