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
 *    DMs): a "Turn off commenting" switch.
 *  - When off, the comment button and count are hidden on that post / clip for everyone
 *    (Instagram does the same), and the comment sheet, if opened from elsewhere, shows
 *    "Comments are turned off" with no input box.
 *
 * BACKEND (live 2026-12-15):
 *  - POST toggle-comment-status {"targetType": "POST" | "REEL", "targetId": 287, "isCommentEnabled": 0 | 1}
 *  - Posts and reels in home, profile, posts and reels responses carry is_comment_enabled
 *    (read through CommentEnabledAdapter into isCommentOff, 1 = off).
 *  - add-post / post-reels have NO comment field. So the caption page switch is applied right
 *    after the upload: the new id is read from the upload reply and toggle-comment-status is
 *    called. If the reply carries no id, the switch cannot be applied (logged).
 */
object CommentsOff {
    private const val TAG = "CommentsOff"

    /** toggle-comment-status is live (2026-12-15). */
    const val API_READY = true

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

    /** add-post / post-reels have no comment field, so nothing is sent with the upload. */
    fun uploadPart(): RequestBody? = null

    /**
     * After an upload: if its caption page switch was ON, turn comments off on the new
     * post / clip with toggle-comment-status. Never throws (the upload already succeeded).
     */
    suspend fun applyAfterUpload(
        token: String,
        kind: String,
        response: com.app.hihlo.model.common_response.CommonResponse
    ) {
        val off = runningUpload ?: uploadDraft
        if (!off) return
        if (runningUpload == null) uploadDraft = false
        if (response.status != 1) return
        val id = newItemId(response.payload)
        if (id == null) {
            Log.w(TAG, "upload reply has no id, comments stay on: ${response.payload}")
            return
        }
        try {
            val res = ApiRepository().updateCommentSettingApi(token, kind, id, true)
            Log.d(TAG, "after upload: toggle-comment-status $kind $id -> ${res.status} ${res.message}")
            if (res.isSuccess()) recent[key(kind, id)] = true
        } catch (e: Exception) {
            Log.e(TAG, "after upload: toggle-comment-status $kind $id failed", e)
        }
    }

    /** The new post / reel id in an upload reply: payload.id, postId, reelId, or nested post / reel / data. */
    private fun newItemId(payload: com.google.gson.JsonElement?): Int? {
        if (payload == null || !payload.isJsonObject) return null
        val o = payload.asJsonObject
        for (k in listOf("id", "postId", "post_id", "reelId", "reel_id")) {
            val v = o.get(k) ?: continue
            if (v.isJsonPrimitive) v.asString.trim().toIntOrNull()?.let { return it }
        }
        for (k in listOf("post", "reel", "data")) {
            val inner = o.get(k) ?: continue
            newItemId(inner)?.let { return it }
        }
        return null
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
