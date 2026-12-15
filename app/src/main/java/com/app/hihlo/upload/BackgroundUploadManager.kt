package com.app.hihlo.upload

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.app.hihlo.utils.LiveDataEvent
import com.app.hihlo.utils.RTVariable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Runs post / reel / story uploads outside any screen, so the user goes back
 * to Home straight after tapping Upload (like Instagram) while Home shows the
 * progress on the "My Story" avatar.
 *
 * A job can have two phases: [Phase.CONVERTING] (a video is rendered with
 * its edits, see [VideoExporter]) and then [Phase.UPLOADING].
 *
 * Reliability (uploads used to go missing):
 *  - Jobs are queued. Starting a second upload while one is running used to
 *    be refused with a short toast, so the second post/story was lost.
 *  - While a job runs, [UploadService] keeps the app process alive as a
 *    foreground service with a progress notification. Before, switching to
 *    another app (for example a call) let Android kill the process and the
 *    upload silently disappeared.
 *  - Network drops while the file is being sent are retried (after waiting
 *    for the connection to come back). A request is never retried once the
 *    whole file reached the server, so a slow server answer can't create a
 *    duplicate post.
 *  - A failure is shown as a notification as well as a toast, so it is seen
 *    even when the app is in the background.
 */
object BackgroundUploadManager {

    private const val TAG = "BackgroundUpload"

    /** Thought (text-only) post: add-post with assetType "T" + caption, no media. */
    const val TYPE_THOUGHT = "thought"
    private const val MAX_ATTEMPTS = 3

    /**
     * Result of the API call made by an upload. [maybeSaved]: the whole file
     * reached the server but its answer was an error or never came, so the
     * post may still show up (the server often keeps working after its
     * gateway gives up on a long video).
     */
    data class Outcome(
        val success: Boolean,
        val message: String?,
        val maybeSaved: Boolean = false
    )

    enum class Phase { CONVERTING, UPLOADING }

    /** Local media shown in the "Adding to story" preview while it uploads. */
    data class Preview(val path: String, val isVideo: Boolean)

    sealed class State {
        object Idle : State()
        data class Active(
            val uploadType: String,
            val phase: Phase,
            val percent: Int,
            val preview: Preview? = null,
            /** Jobs waiting after this one. */
            val queued: Int = 0
        ) : State()
    }

    /** Sent once when a job ends. */
    data class Finished(val uploadType: String, val success: Boolean, val message: String)

    /**
     * Screen that wants to show the result itself (Home shows the
     * "Upload Done" card). Returns true when it showed it; otherwise a toast is used.
     */
    @Volatile
    var finishedListener: ((Finished) -> Boolean)? = null

    private val _finishedEvents = MutableLiveData<LiveDataEvent<Finished>>()

    /** Every finished job, for screens that refresh after an upload (Profile). */
    val finishedEvents: LiveData<LiveDataEvent<Finished>> get() = _finishedEvents

    private class Job(
        val uploadType: String,
        val convert: (suspend (onProgress: (Int) -> Unit) -> File)?,
        val upload: suspend (convertedFile: File?, onProgress: (Int) -> Unit) -> Outcome,
        val preview: Preview?,
        /** Caption page "Turn off commenting" switch at the time the job was queued. */
        val commentsOff: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableLiveData<State>(State.Idle)
    val state: LiveData<State> get() = _state

    /** Only touched on the main thread. */
    private val queue = ArrayDeque<Job>()

    @Volatile
    private var running = false

    @Volatile
    private var current: State.Active? = null

    val isUploading: Boolean get() = running

    /** When the running job started (elapsedRealtime), for "17s" on the upload screen. */
    @Volatile
    var jobStartedAt: Long = 0L
        private set

    val currentState: State.Active? get() = current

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
        preview: Preview? = null,
        call: suspend (onProgress: (Int) -> Unit) -> Outcome
    ): Boolean = start(context, uploadType, null, preview) { _, onProgress -> call(onProgress) }

    /**
     * Queues a job. [uploadType] is "post", "reel", "status" or [TYPE_THOUGHT].
     * If [convert] is given it runs first (phase CONVERTING) and its file is
     * passed to [upload]; otherwise [upload] gets null.
     * Always returns true: a job started while another runs waits its turn.
     */
    fun start(
        context: Context,
        uploadType: String,
        convert: (suspend (onProgress: (Int) -> Unit) -> File)?,
        preview: Preview? = null,
        upload: suspend (convertedFile: File?, onProgress: (Int) -> Unit) -> Outcome
    ): Boolean {
        val appContext = context.applicationContext
        val job = Job(
            uploadType, convert, upload, preview,
            commentsOff = com.app.hihlo.utils.CommentsOff.takeDraft() && uploadType != "status"
        )
        if (Looper.myLooper() == Looper.getMainLooper()) {
            enqueue(appContext, job)
        } else {
            mainHandler.post { enqueue(appContext, job) }
        }
        return true
    }

    private fun enqueue(appContext: Context, job: Job) {
        queue.addLast(job)
        if (running) {
            current?.let { publish(appContext, it.copy(queued = queue.size)) }
            Toast.makeText(
                appContext,
                "Added to the queue. It will upload after the current one.",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            runNext(appContext)
        }
    }

    private fun publish(appContext: Context, active: State.Active) {
        current = active
        if (Looper.myLooper() == Looper.getMainLooper()) {
            _state.value = active
        } else {
            _state.postValue(active)
        }
        UploadService.update(appContext, active)
    }

    private fun runNext(appContext: Context) {
        val job = queue.removeFirstOrNull()
        if (job == null) {
            running = false
            current = null
            _state.value = State.Idle
            UploadService.stop(appContext)
            return
        }
        running = true
        jobStartedAt = android.os.SystemClock.elapsedRealtime()
        val firstPhase = if (job.convert != null) Phase.CONVERTING else Phase.UPLOADING
        val firstState = State.Active(job.uploadType, firstPhase, 0, job.preview, queue.size)
        current = firstState
        _state.value = firstState
        UploadService.start(appContext, firstState)

        scope.launch {
            val outcome = runJob(appContext, job)
            mainHandler.post {
                if (outcome.success || outcome.maybeSaved) {
                    // Home polls this flag and reloads the feed and stories.
                    RTVariable.IS_MEDIA_UPLOADED = true
                }
                if (outcome.maybeSaved) {
                    // Reload again once the server has had time to finish.
                    mainHandler.postDelayed({ RTVariable.IS_MEDIA_UPLOADED = true }, 60_000L)
                }
                val text: String = if (outcome.success) {
                    when (job.uploadType) {
                        "reel" -> "Your Clip Uploaded Successfully"
                        "status" -> "Your Story Uploaded Successfully"
                        TYPE_THOUGHT -> "Your Thought Uploaded Successfully"
                        else -> "Your Post Uploaded Successfully"
                    }
                } else {
                    outcome.message?.takeIf { it.isNotBlank() }
                        ?: "Upload failed. Please try again."
                }
                val finished = Finished(job.uploadType, outcome.success, text)
                _finishedEvents.value = LiveDataEvent(finished)
                val shown = try {
                    finishedListener?.invoke(finished) == true
                } catch (e: Exception) {
                    Log.e(TAG, "finishedListener failed", e)
                    false
                }
                if (!shown) {
                    Toast.makeText(appContext, text, Toast.LENGTH_LONG).show()
                }
                if (!outcome.success) {
                    UploadService.notifyFailed(appContext, job.uploadType, text)
                }
                runNext(appContext)
            }
        }
    }

    private suspend fun runJob(appContext: Context, job: Job): Outcome {
        // Jobs run one at a time, so the add-post / post-reels call of this job reads it.
        com.app.hihlo.utils.CommentsOff.runningUpload = job.commentsOff
        try {
            return runJobInner(appContext, job)
        } finally {
            com.app.hihlo.utils.CommentsOff.runningUpload = null
        }
    }

    private suspend fun runJobInner(appContext: Context, job: Job): Outcome {
        var failedWhileConverting = false
        var preview = job.preview
        // Set once the whole file of any attempt reached the server.
        var bodyFullySent = false
        var storiesBefore: StoryUploadVerifier.Snapshot? = null
        return try {
            val converted: File? = if (job.convert != null) {
                failedWhileConverting = true
                val file = job.convert.invoke { percent ->
                    publish(
                        appContext,
                        State.Active(
                            job.uploadType, Phase.CONVERTING, percent.coerceIn(0, 100),
                            preview, queuedCount()
                        )
                    )
                }
                failedWhileConverting = false
                preview = Preview(file.absolutePath, true)
                publish(
                    appContext,
                    State.Active(job.uploadType, Phase.UPLOADING, 0, preview, queuedCount())
                )
                file
            } else {
                null
            }

            // Stories: remember what the server has now, to check later
            // whether the story was saved if its answer is an error.
            storiesBefore = if (job.uploadType == "status") {
                StoryUploadVerifier.snapshot(appContext)
            } else {
                null
            }

            var attempt = 1
            while (true) {
                var bodySent = false
                try {
                    return job.upload(converted) { percent ->
                        if (percent >= 100) {
                            bodySent = true
                            bodyFullySent = true
                        }
                        // Keep the ring just short of full until the server answers.
                        publish(
                            appContext,
                            State.Active(
                                job.uploadType, Phase.UPLOADING, percent.coerceIn(0, 99),
                                preview, queuedCount()
                            )
                        )
                    }
                } catch (ex: IOException) {
                    val retryable = isNetworkError(ex) && !bodySent && attempt < MAX_ATTEMPTS
                    Log.w(TAG, "Attempt $attempt failed ($retryable): ${ex.message}", ex)
                    if (!retryable) throw ex
                    attempt++
                    waitForNetwork(appContext)
                    delay(2_000L * attempt)
                    publish(
                        appContext,
                        State.Active(job.uploadType, Phase.UPLOADING, 0, preview, queuedCount())
                    )
                }
            }
            @Suppress("UNREACHABLE_CODE")
            throw IllegalStateException("unreachable")
        } catch (ex: Exception) {
            val detail = if (ex is retrofit2.HttpException) {
                try {
                    ex.response()?.errorBody()?.string()
                } catch (_: Exception) {
                    null
                } ?: ex.message()
            } else {
                ex.localizedMessage
            }
            Log.e(TAG, "Job failed (${job.uploadType}): $detail", ex)
            // A Thought is only text, so a 5xx is a real refusal, not a slow save of a big
            // file: show what the server said (e.g. a caption length limit) instead of
            // "it may still appear".
            val serverSays = if (ex is retrofit2.HttpException) serverMessage(detail) else null
            if (job.uploadType == TYPE_THOUGHT && ex is retrofit2.HttpException) {
                Outcome(
                    false,
                    serverSays ?: "Couldn't post your Thought (HTTP ${ex.code()}). Please try again."
                )
            } else if (!failedWhileConverting && bodyFullySent && isUnclearAnswer(ex)) {
                unclearOutcome(appContext, job, preview, storiesBefore, ex)
            } else {
                Outcome(false, userMessage(ex, failedWhileConverting) ?: serverSays)
            }
        }
    }

    /**
     * The file reached the server but the answer was a 5xx or never came.
     * add-story / add-post save the media before answering, and a long video
     * takes longer than the server's gateway waits (it then sends 502/504),
     * so the post is often saved anyway. Stories are checked with the server;
     * posts and reels have no such API, so the feed is just reloaded later.
     */
    private fun isUnclearAnswer(ex: Exception): Boolean = when (ex) {
        is retrofit2.HttpException -> ex.code() in 500..599
        is IOException -> isNetworkError(ex)
        else -> false
    }

    private suspend fun unclearOutcome(
        appContext: Context,
        job: Job,
        preview: Preview?,
        storiesBefore: StoryUploadVerifier.Snapshot?,
        ex: Exception
    ): Outcome {
        if (job.uploadType == "status") {
            publish(
                appContext,
                State.Active(job.uploadType, Phase.UPLOADING, 99, preview, queuedCount())
            )
            if (StoryUploadVerifier.waitForNewStory(appContext, storiesBefore)) {
                Log.i(TAG, "Server answered ${describe(ex)} but the story was saved")
                return Outcome(true, null)
            }
        }
        val what = when (job.uploadType) {
            "status" -> "story"
            "reel" -> "video"
            TYPE_THOUGHT -> "thought"
            else -> "post"
        }
        return Outcome(
            success = false,
            message = "The server took too long to confirm your $what. " +
                    "It may still appear in a minute; if not, please upload it again.",
            maybeSaved = true
        )
    }

    /** The "message" (or "error") of a JSON error body, if there is a readable one. */
    private fun serverMessage(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return try {
            val json = org.json.JSONObject(body)
            listOf("message", "error", "msg").firstNotNullOfOrNull { key ->
                json.optString(key).takeIf { it.isNotBlank() && it != "null" && it != "true" && it != "false" }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun describe(ex: Exception): String =
        if (ex is retrofit2.HttpException) "HTTP ${ex.code()}" else ex.javaClass.simpleName

    // Read from a background thread; a slightly stale size is fine for display.
    private fun queuedCount(): Int = queue.size

    private fun isNetworkError(ex: IOException): Boolean =
        ex is UnknownHostException ||
                ex is ConnectException ||
                ex is SocketException ||
                ex is InterruptedIOException || // includes SocketTimeoutException
                ex is SSLException ||
                ex.message?.contains("stream was reset", ignoreCase = true) == true ||
                ex.message?.contains("unexpected end of stream", ignoreCase = true) == true

    /** Waits up to a minute for an internet connection. */
    private suspend fun waitForNetwork(appContext: Context) {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        repeat(30) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) return
            delay(2_000)
        }
    }

    private fun userMessage(ex: Exception, failedWhileConverting: Boolean): String? {
        if (failedWhileConverting) return "Video conversion failed. Please try again."
        return when (ex) {
            is UploadFileException -> ex.message
            is retrofit2.HttpException -> when (ex.code()) {
                413 -> "This file is too large for the server. Please pick a smaller one."
                401 -> "Session expired. Please log in again."
                in 500..599 -> "Server error while uploading. Please try again."
                else -> null
            }
            is UnknownHostException, is ConnectException ->
                "No internet connection. Upload failed, please try again."
            is InterruptedIOException ->
                "The network is too slow. Upload failed, please try again."
            is IOException -> "Network error. Upload failed, please try again."
            else -> null
        }
    }
}

/** The media picked for upload can't be read any more. Not retried. */
class UploadFileException(message: String) : Exception(message)
