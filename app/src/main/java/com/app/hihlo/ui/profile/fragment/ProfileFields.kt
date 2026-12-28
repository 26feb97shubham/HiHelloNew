package com.app.hihlo.ui.profile.fragment

import android.app.Dialog
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.ui.profile.fragment.ProfileSaver.cleanUsername
import com.app.hihlo.utils.network_utils.ProcessDialog

/**
 * Opens the page or sheet of each profile field, the same ones for Edit profile and Account
 * Settings. [save] gets the profile with only that field changed and answers null or a message.
 * Create it with the fragment: the picture registers for results.
 */
class ProfileFields(
    private val fragment: Fragment,
    private val user: () -> UserDetailsX?,
    private val checkUsername: suspend (String) -> Int?,
    private val save: (changed: UserDetailsX, done: (error: String?) -> Unit) -> Unit
) {
    private val photo = ProfilePhoto(fragment) { url -> savePhoto(url) }

    private val context get() = fragment.requireContext()
    private val scope get() = fragment.viewLifecycleOwner.lifecycleScope

    /** The open sheet, so a second quick tap doesn't open another one. */
    private var sheet: Dialog? = null

    fun openName() = with { ProfileFieldEditor.name(context, it.name.orEmpty(), saves { u, v -> u.copy(name = v) }) }

    fun openUsername() = with {
        ProfileFieldEditor.username(context, scope, cleanUsername(it.username), checkUsername,
            saves { u, v -> u.copy(username = cleanUsername(v)) })
    }

    fun openBio() = with { ProfileFieldEditor.bio(context, it.about.orEmpty(), saves { u, v -> u.copy(about = v) }) }

    fun openPhone() = with { ProfileFieldEditor.phone(context, it.phone.orEmpty(), saves { u, v -> u.copy(phone = v) }) }

    fun openEmail() = with { ProfileFieldEditor.email(context, it.email.orEmpty(), saves { u, v -> u.copy(email = v) }) }

    fun openGender() = withSheet {
        ProfileEditSheets.gender(context, scope, it.gender.orEmpty(), saves { u, v -> u.copy(gender = v) })
    }

    fun openDob() = withSheet {
        ProfileEditSheets.dateOfBirth(context, it.dob.orEmpty(), saves { u, v -> u.copy(dob = v) })
    }

    fun openCity() = withSheet {
        ProfileEditSheets.city(context, scope, it.city.orEmpty(), saves { u, v -> u.copy(city = v) })
    }

    fun openTopic() = withSheet {
        ProfileEditSheets.topic(context, scope, it.interest_name.orEmpty(), saves { u, v -> u.copy(interest_name = v) })
    }

    fun openPhoto() = withSheet {
        ProfileEditSheets.photo(
            context,
            onCamera = photo::fromCamera,
            onGallery = photo::fromGallery,
            onRemove = if (it.profile_image.isNullOrBlank()) null else ({
                ProcessDialog.showDialog(context, true)
                savePhoto("")
            })
        )
    }

    private fun savePhoto(url: String) {
        val now = user() ?: return photo.hideLoader()
        save(now.copy(profile_image = url)) { problem ->
            photo.hideLoader()
            if (problem != null) fragment.context?.let { Toast.makeText(it, problem, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun saves(change: (UserDetailsX, String) -> UserDetailsX): SaveValue = { value, done ->
        val now = user()
        if (now == null) done(ProfileSaver.FAILED) else save(change(now, value), done)
    }

    private fun with(open: (UserDetailsX) -> Unit) {
        user()?.let(open)
    }

    private fun withSheet(open: (UserDetailsX) -> Dialog) {
        val now = user() ?: return
        if (sheet?.isShowing == true) return
        val opened = open(now)
        sheet = opened
        fragment.viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = opened.dismiss()
        })
    }
}
