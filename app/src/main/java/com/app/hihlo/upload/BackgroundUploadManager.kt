package com.app.hihlo.upload

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.app.hihlo.utils.RTVariable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Runs one post / reel / story upload at a time outside any screen, so the
 * user can go back to Home straight after tapping Upload (like Instagram)
 * while Home shows the progress on the "My Story" avatar.
 *
 * The upload keeps going while the app is open, on any screen. It is not a
 * foreground service, so it stops if Android kills the app process.
 */
object BackgroundUploadManager {

    private const val TAG = "BackgroundUpload"

    /** Result of the API call made by [start]. */
    data class Outcome(val success: Boolean, val message: String?)

    sealed class State {
        object Idle : State()
        data class Uploading(val uploadType: String, val percent: Int) : State()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableLiveData<State>(State.Idle)
    val state: LiveData<State> get() = _state

    @Volatile
    private var running = false

    val isUploading: Boolean get() = running

    /**
     * Starts an upload. [uploadType] is "post", "reel" or "status".
     * [call] gets a progress callback (0-100) and must return the API outcome.
     * Returns false, and does nothing, if another upload is still running.
     */
    fun start(
        context: Context,
        uploadType: String,
        call: suspend (onProgress: (Int) -> Unit) -> Outcome
    ): Boolean {
        if (running) return false
        running = true

        val appContext = context.applicationContext
        _state.value = State.Uploading(uploadType, 0)

        scope.launch {
            val outcome = try {
                call { percent ->
                    // Keep the bar just short of full until the server answers.
                    _state.postValue(State.Uploading(uploadType, percent.coerceIn(0, 99)))
                }
            } catch (ex: Exception) {
                val msg = if (ex is retrofit2.HttpException) {
                    ex.response()?.errorBody()?.string() ?: ex.message()
                } else {
                    ex.localizedMessage
                }
                Log.e(TAG, "Upload failed ($uploadType): $msg", ex)
                Outcome(false, null)
            }

            mainHandler.post {
                running = false
                _state.value = State.Idle

                if (outcome.success) {
                    // Home polls this flag and reloads the feed and stories.
                    RTVariable.IS_MEDIA_UPLOADED = true
                }

                val text: String = if (outcome.success) {
                    when (uploadType) {
                        "reel" -> "Your Video Uploaded Successfully"
                        "status" -> "Your Story Uploaded Successfully"
                        else -> "Your Post Uploaded Successfully"
                    }
                } else {
                    outcome.message?.takeIf { it.isNotBlank() }
                        ?: "Upload failed. Please try again."
                }
                Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show()
            }
        }
        return true
    }
}
