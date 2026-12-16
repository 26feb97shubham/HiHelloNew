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
 *    after the upload with toggle-comment-status. The new id is read from the upload reply;
 *    if the reply has none (or the server answered 5xx / timed out after the file arrived),
 *    the newest own post / clip id in the profile API that is above the one seen just before
 *    the upload is used. If nothing works the owner gets a toast to use the post menu.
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

    private val lastPending = java.util.concurrent.ConcurrentHashMap<String, Pending>()

    /**
     * One upload whose caption page switch was ON. [newestBefore] = highest id of my own
     * posts / clips just before the upload (null if that lookup failed); it lets us find the
     * new item when the upload reply carries no id, or never came (5xx / timeout).
     */
    class Pending internal constructor(
        val token: String,
        val kind: String,
        val newestBefore: Int?,
    ) {
        @Volatile internal var handled = false
    }

    /**
     * Called by ApiRepository right before add-post / post-reels / Thought. Returns null when
     * the switch is off (nothing to do, no extra call). Never throws.
     */
    suspend fun beforeUpload(token: String, kind: String): Pending? {
        val off = runningUpload ?: uploadDraft
        if (!off) return null
        if (runningUpload == null) uploadDraft = false
        // A newer upload of the same kind: an older late lookup must not grab its item.
        lastPending[kind]?.handled = true
        return Pending(token, kind, newestOwnId(token, kind)).also { lastPending[kind] = it }
    }

    /**
     * After the upload answered: turn comments off on the new post / clip with
     * toggle-comment-status. The id comes from the reply; if the reply has none, from my own
     * profile list (the newest item above [Pending.newestBefore]). Never throws.
     */
    suspend fun applyAfterUpload(
        pending: Pending?,
        response: com.app.hihlo.model.common_response.CommonResponse
    ) {
        pending ?: return
        if (response.status != 1) return
        pending.handled = true
        val id = newItemId(response.payload) ?: run {
            Log.w(TAG, "upload reply has no id (${response.payload}), looking in profile")
            findNewOwnItem(pending)
        }
        if (id == null) {
            failed("couldn't find the new ${pending.kind} id")
            return
        }
        turnOffNew(pending, id)
    }

    /**
     * The upload call threw (5xx / no answer). The server often saves the post anyway
     * (long videos), so look for it a little later and turn comments off if it appeared.
     */
    fun uploadThrew(pending: Pending?, error: Throwable) {
        pending ?: return
        if (pending.handled || pending.newestBefore == null) return
        // Only answers that come after the file reached the server (gateway 5xx, read
        // timeout); a dropped connection is retried by the upload manager itself.
        val unclear = (error is retrofit2.HttpException && error.code() in 500..599) ||
                error is java.net.SocketTimeoutException
        if (!unclear) return
        scope.launch {
            for (wait in longArrayOf(30_000L, 60_000L, 120_000L)) {
                kotlinx.coroutines.delay(wait)
                if (pending.handled) return@launch
                val id = findNewOwnItem(pending) ?: continue
                if (pending.handled) return@launch
                pending.handled = true
                Log.i(TAG, "upload answer was unclear, found new ${pending.kind} $id")
                turnOffNew(pending, id)
                return@launch
            }
            Log.w(TAG, "upload answer was unclear and no new ${pending.kind} appeared")
        }
    }

    private suspend fun turnOffNew(pending: Pending, id: Int) {
        for (attempt in 1..3) {
            try {
                val res = ApiRepository().updateCommentSettingApi(pending.token, pending.kind, id, true)
                Log.d(TAG, "after upload: toggle-comment-status ${pending.kind} $id -> ${res.status} ${res.message}")
                if (res.isSuccess()) {
                    recent[key(pending.kind, id)] = true
                    com.app.hihlo.HiHloApplication.appContext?.let { prefs(it).edit().putBoolean(key(pending.kind, id), true).apply() }
                    return
                }
            } catch (e: Exception) {
                Log.e(TAG, "after upload: toggle-comment-status ${pending.kind} $id failed ($attempt)", e)
            }
            kotlinx.coroutines.delay(2_000L * attempt)
        }
        failed("toggle-comment-status refused for ${pending.kind} $id")
    }

    /** The upload is live but comments stay on: say so, so the owner can use the menu. */
    private fun failed(why: String) {
        Log.w(TAG, "comments not turned off after upload: $why")
        val ctx = com.app.hihlo.HiHloApplication.appContext ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(
                ctx,
                "Uploaded, but commenting couldn't be turned off. Turn it off from the post's menu.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    /** Highest id among my newest posts (or clips), from the profile API. */
    private suspend fun newestOwnId(token: String, kind: String): Int? = try {
        val p = ApiRepository().getProfileApi(token, "1", "10").payload
        val list = if (kind == KIND_REEL) p.reels.data else p.posts.data
        list.mapNotNull { it.id }.maxOrNull() ?: 0
    } catch (e: Exception) {
        Log.w(TAG, "profile lookup failed", e)
        null
    }

    /** The item uploaded now: the newest own id above the one seen before the upload. */
    private suspend fun findNewOwnItem(pending: Pending): Int? {
        val before = pending.newestBefore ?: return null
        val now = newestOwnId(pending.token, pending.kind) ?: return null
        return now.takeIf { it > before }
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
