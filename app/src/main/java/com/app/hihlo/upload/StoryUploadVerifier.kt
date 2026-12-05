package com.app.hihlo.upload

import android.content.Context
import android.util.Log
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.delay

/**
 * Checks with the server whether a story really got saved.
 *
 * Why: add-story saves the video and only then answers. For a long (1 min)
 * video that takes longer than the server's gateway waits, so the app gets a
 * 5xx (e.g. 504) or a timeout although the story was saved. The app used to
 * show "Server error" and not refresh the story row.
 *
 * We take a snapshot of the user's stories (story-upload-status) before the
 * upload and, after an unclear failure, poll until a newer story shows up.
 */
internal object StoryUploadVerifier {

    private const val TAG = "StoryUploadVerifier"

    /** Waits between checks, about 1 min 40 s in total. */
    private val POLL_DELAYS_MS = longArrayOf(3_000, 5_000, 8_000, 12_000, 15_000, 20_000, 20_000, 20_000)

    data class Snapshot(val count: Int, val maxId: Int)

    suspend fun snapshot(appContext: Context): Snapshot? = try {
        val token = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(appContext, LOGIN_DATA)
            ?.payload?.authToken
        val response = RetrofitBuilder.apiService.getStoryUploadStatus(token)
        val payload = response.payload
        if (response.status == 1 && response.code == 200 && payload != null) {
            Snapshot(
                count = payload.uploadedStoryCount,
                maxId = payload.stories.maxOfOrNull { it.id } ?: 0
            )
        } else {
            null
        }
    } catch (e: Exception) {
        Log.w(TAG, "snapshot failed: ${e.message}")
        null
    }

    /**
     * True when a story newer than [before] appears within about a minute and
     * a half. [before] null means we have nothing to compare with: false.
     */
    suspend fun waitForNewStory(appContext: Context, before: Snapshot?): Boolean {
        if (before == null) return false
        for (wait in POLL_DELAYS_MS) {
            delay(wait)
            val now = snapshot(appContext) ?: continue
            Log.d(TAG, "before=$before now=$now")
            if (now.maxId > before.maxId || now.count > before.count) return true
        }
        return false
    }
}
