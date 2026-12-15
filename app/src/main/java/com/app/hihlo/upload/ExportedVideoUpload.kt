package com.app.hihlo.upload

import android.content.Context
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.RTVariable
import java.io.File

/**
 * A story / video / reel edited in ImageVideoConverter: renders the edit
 * (Converting...) and then uploads it (Uploading...) in the background, like
 * Instagram, so the user is back on Home right after tapping Share.
 * Shared by Home and Profile.
 */
object ExportedVideoUpload {

    fun start(context: Context, spec: VideoExportSpec, uploadType: String) {
        val caption = RTVariable.HEADLINE_CAPTION
        RTVariable.HEADLINE_CAPTION = ""
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)
            ?.payload?.authToken
        val userCoverPath = RTVariable.COVER_PHOTO_PATH
        RTVariable.COVER_PHOTO_PATH = ""
        val postHeightSize = UserPreference.selectedCropRatio
        val appContext = context.applicationContext

        BackgroundUploadManager.start(
            context,
            uploadType,
            { onProgress -> VideoExporter.export(appContext, spec, onProgress) },
            null,
            { converted, onProgress ->
                val videoFile = converted ?: throw IllegalStateException("No converted video")
                val files = listOf(videoFile)
                when (uploadType) {
                    "status" -> {
                        val response = ApiRepository().addStoryApiMultiPart(
                            authToken, "V", caption, files, onProgress
                        )
                        val ok = response.status == 1 && response.code == 200
                        // Story Settings > Save to phone (phone-only setting).
                        if (ok) com.app.hihlo.utils.StorySettingsPrefs.saveUploadedStoryIfWanted(appContext, videoFile, true)
                        BackgroundUploadManager.Outcome(
                            success = ok,
                            message = response.message
                        )
                    }
                    else -> {
                        val thumbnail = if (userCoverPath.isNotEmpty() && File(userCoverPath).exists()) {
                            File(userCoverPath)
                        } else {
                            MediaUtils.extractVideoThumbnail(appContext, videoFile) ?: File("")
                        }
                        val response = if (uploadType == "reel") {
                            ApiRepository().addReelApiMultiPart(
                                authToken, "V", caption, thumbnail, files, onProgress
                            )
                        } else {
                            ApiRepository().addPostApiMultiPart(
                                authToken, "V", caption, postHeightSize, thumbnail, files, onProgress
                            )
                        }
                        BackgroundUploadManager.Outcome(
                            success = response.status == 1 && response.code == 200,
                            message = response.message
                        )
                    }
                }
            }
        )
    }
}
