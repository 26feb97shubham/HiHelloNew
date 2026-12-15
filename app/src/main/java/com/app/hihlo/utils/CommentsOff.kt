package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import com.app.hihlo.R
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.RequestBody

/**
 * "Turn off commenting" (Ajay 2026-12-15), like Instagram:
 *  - Own post / Thought / clip three-line menu: "Turn off commenting" <-> "Turn on commenting".
 *  - Caption page of every upload (Post, Clip / Video, Thought; not Story, whose replies are
 *    DMs): a "Turn off commenting" switch, sent with the upload.
 *  - When off, the comment button and count are hidden on that post / clip for everyone
 *    (Instagram does the same), and the comment sheet, if opened from elsewhere, shows
 *    "Comments are turned off" with no input box.
 *
 * BACKEND (not live yet, so [API_READY] = false). What the backend team must add:
 *  1. POST update-comment-setting  (Authorization: Bearer token, JSON body)
 *       {"targetType": "POST" | "REEL", "targetId": 123, "isCommentOff": 1 | 0}
 *     Only the owner may change it. Reply {status: 1, message, payload: {isCommentOff}}.
 *  2. add-post (Post, Thought) and post-reels (Clip) accept a multipart field
 *       isCommentOff = "1" | "0"   (default 0)
 *  3. Every post / reel in home, reels, profile, other-profile and post-detail responses
 *     carries "isCommentOff": 0 | 1.
 *  4. comment-on-post / reply-on-post-comments / post-comments / reply-on-comments refuse a
 *     new comment while isCommentOff = 1 (e.g. status 0, "Comments are turned off").
 *
 * Until then the menu toggle is kept on this phone (per post / clip) so the owner sees it
 * work, and the upload switch is not sent. Flip [API_READY] to true once 1-3 are live.
 */
object CommentsOff {
    private const val TAG = "CommentsOff"

    /** true once the backend has update-comment-setting + the isCommentOff upload field. */
    const val API_READY = false

    const val KIND_POST = "POST"
    const val KIND_REEL = "REEL"

    private const val PREFS = "comments_off_local"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Changes made in this app session; they beat a feed item loaded before the tap. */
    private val recent = HashMap<String, Boolean>()

    private fun key(kind: String, id: Int) = "${kind}_$id"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Are comments off for this post / clip? This session's own toggle wins, then the
     * server's isCommentOff ([server], null = not sent; the phone copy then follows it),
     * then what was set on this phone.
     */
    fun isOff(context: Context?, kind: String, id: Int?, server: Int?): Boolean {
        if (id == null || id == 0) return server == 1
        val k = key(kind, id)
        recent[k]?.let { return it }
        if (server != null) {
            val off = server == 1
            if (context != null && prefs(context).getBoolean(k, false) != off) {
                prefs(context).edit().apply { if (off) putBoolean(k, true) else remove(k) }.apply()
            }
            return off
        }
        return context != null && prefs(context).getBoolean(k, false)
    }

    private fun setLocal(context: Context, kind: String, id: Int, off: Boolean) {
        val k = key(kind, id)
        recent[k] = off
        prefs(context).edit().apply { if (off) putBoolean(k, true) else remove(k) }.apply()
    }

    /**
     * Owner flips commenting from the three-line menu. The UI changes at once; with the API
     * live the server is told and a failure rolls it back. [done] gets the state now in
     * force (main thread).
     */
    fun toggle(context: Context, kind: String, id: Int, currentlyOff: Boolean, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        val wantOff = !currentlyOff
        setLocal(app, kind, id, wantOff)
        done(wantOff)
        if (!API_READY) return
        val token = Preferences.getCustomModelPreference<LoginResponse>(app, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" } ?: return
        scope.launch {
            val ok = try {
                val res = ApiRepository().updateCommentSettingApi(token, kind, id, wantOff)
                Log.d(TAG, "update-comment-setting $kind $id off=$wantOff -> ${res.status} ${res.message}")
                res.isSuccess()
            } catch (e: Exception) {
                Log.e(TAG, "update-comment-setting $kind $id failed", e)
                false
            }
            if (!ok) withContext(Dispatchers.Main) {
                setLocal(app, kind, id, currentlyOff)
                android.widget.Toast.makeText(app, "Couldn't update commenting. Please try again.",
                    android.widget.Toast.LENGTH_SHORT).show()
                done(currentlyOff)
            }
        }
    }

    /**
     * The own-menu row action: flips the state, shows the snackbar from the reference
     * ("Commenting turned off" / "Commenting turned on", Undo) and calls [redraw] with the
     * new state so the screen hides / shows the comment button.
     */
    fun toggleFromMenu(
        activity: android.app.Activity,
        kind: String,
        id: Int?,
        currentlyOff: Boolean,
        redraw: (Boolean) -> Unit
    ) {
        if (id == null || id == 0) return
        toggle(activity, kind, id, currentlyOff) { off ->
            redraw(off)
            if (off != currentlyOff) {
                PostOptionsMenu.snackbar(
                    activity,
                    if (off) "Commenting turned off" else "Commenting turned on",
                    onUndo = { toggle(activity, kind, id, off) { back -> redraw(back) } }
                )
            }
        }
    }

    // ------------------------------------------------------------------ upload switch

    /** Value of the caption page switch, taken by the upload when it is queued. */
    @Volatile
    var uploadDraft: Boolean = false

    /** Value of the upload that is running now (set by BackgroundUploadManager). */
    @Volatile
    internal var runningUpload: Boolean? = null

    /** Called by BackgroundUploadManager when a job is queued: the draft goes with that job. */
    fun takeDraft(): Boolean = uploadDraft.also { uploadDraft = false }

    /** The isCommentOff multipart field for add-post / post-reels, or null (not sent). */
    fun uploadPart(): RequestBody? {
        if (!API_READY) return null
        val off = runningUpload ?: uploadDraft
        return MultipartUtils.text(if (off) "1" else "0")
    }

    /**
     * Wires the shared caption page row (layout row_turn_off_commenting): starts OFF, the
     * whole row toggles the switch, and the value goes to [uploadDraft].
     */
    fun bindCaptionRow(row: View?) {
        row ?: return
        val sw = row.findViewById<SwitchCompat>(R.id.switchCommentsOff) ?: return
        uploadDraft = false
        sw.isChecked = false
        sw.setOnCheckedChangeListener { _, checked -> uploadDraft = checked }
        row.setOnClickListener { sw.toggle() }
        row.findViewById<TextView>(R.id.tvCommentsOff)?.setOnClickListener { sw.toggle() }
    }
}
