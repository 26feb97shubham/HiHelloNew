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
import java.io.File

/**
 * Runs one post / reel / story upload at a time outside any screen, so the
 * user goes back to Home straight after tapping Upload (like Instagram)
 * while Home shows the progress on the "My Story" avatar.
 *
 * A job can have two phases: [Phase.CONVERTING] (a video is rendered with
 * its edits, see [VideoExporter]) and then [Phase.UPLOADING].
 *
 * The job keeps going while the app is open, on any screen. It is not a
 * foreground service, so it stops if Android kills the app process.
 */
object BackgroundUploadManager {

    private const val TAG = "BackgroundUpload"

    /** Result of the API call made by an upload. */
    data class Outcome(val success: Boolean, val message: String?)

    enum class Phase { CONVERTING, UPLOADING }

    sealed class State {
        object Idle : State()
        data class Active(val uploadType: String, val phase: Phase, val percent: Int) : State()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableLiveData<State>(State.Idle)
    val state: LiveData<State> get() = _state

    @Volatile
    private var running = false

    val isUploading: Boolean get() = running

    /**
     * A video edit captured by an editor screen that has already closed, waiting
     * for the screen that receives its result to start the upload with it.
     */
    @Volatile
    private var pendingExport: VideoExportSpec? = null

    fun setPendingExport(spec: VideoExportSpec?) {
        pendingExport = spec
    }

    fun takePendingExport(): VideoExportSpec? {
        val spec = pendingExport
        pendingExport = null
        return spec
    }

    /** Upload only, no conversion. See the other [start]. */
    fun start(
        context: Context,
        uploadType: String,
        call: suspend (onProgress: (Int) -> Unit) -> Outcome
    ): Boolean = start(context, uploadType, null) { _, onProgress -> call(onProgress) }

    /**
     * Starts a job. [uploadType] is "post", "reel" or "status".
     * If [convert] is given it runs first (phase CONVERTING) and its file is
     * passed to [upload]; otherwise [upload] gets null.
     * Returns false, and does nothing, if another job is still running.
     */
    fun start(
        context: Context,
        uploadType: String,
        convert: (suspend (onProgress: (Int) -> Unit) -> File)?,
        upload: suspend (convertedFile: File?, onProgress: (Int) -> Unit) -> Outcome
    ): Boolean {
        if (running) return false
        running = true

        val appContext = context.applicationContext
        val firstPhase = if (convert != null) Phase.CONVERTING else Phase.UPLOADING
        _state.value = State.Active(uploadType, firstPhase, 0)

        scope.launch {
            var failedWhileConverting = false
            val outcome = try {
                val converted: File? = if (convert != null) {
                    failedWhileConverting = true
                    val file = convert { percent ->
                        _state.postValue(
                            State.Active(uploadType, Phase.CONVERTING, percent.coerceIn(0, 100))
                        )
                    }
                    failedWhileConverting = false
                    _state.postValue(State.Active(uploadType, Phase.UPLOADING, 0))
                    file
                } else {
                    null
                }

                upload(converted) { percent ->
                    // Keep the ring just short of full until the server answers.
                    _state.postValue(
                        State.Active(uploadType, Phase.UPLOADING, percent.coerceIn(0, 99))
                    )
                }
            } catch (ex: Exception) {
                val msg = if (ex is retrofit2.HttpException) {
                    ex.response()?.errorBody()?.string() ?: ex.message()
                } else {
                    ex.localizedMessage
                }
                Log.e(TAG, "Job failed ($uploadType): $msg", ex)
                Outcome(
                    false,
                    if (failedWhileConverting) "Video conversion failed. Please try again." else null
                )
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
