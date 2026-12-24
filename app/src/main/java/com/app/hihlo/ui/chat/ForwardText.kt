package com.app.hihlo.ui.chat

import android.util.Log
import com.app.hihlo.HiHloApplication
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.model.save_recent_chat.request.SaveRecentChatRequest
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.StoryChat
import kotlinx.coroutines.launch

/** Forwards a text to another chat, and keeps it where the app keeps every sent text. */
object ForwardText {
    private const val TAG = "ForwardText"

    /** @throws SocketChat.SendException when it was not forwarded. */
    suspend fun send(messageId: Long, to: UserDetailsX) {
        val friendId = to.id ?: return
        val me = HiHloApplication.appContext
            ?.let { Preferences.getCustomModelPreference<LoginResponse>(it, LOGIN_DATA)?.payload } ?: return
        val message = SocketChat.forwardMessage(messageId, friendId)
        val saved = SocketText.toChatMessage(message, me.userId.toString(), friendId.toString(), quote = null)
        // Own coroutines: Firestore waits for its server when the phone is offline.
        SocketChat.scope.launch {
            try {
                StoryChat.writeFirestore(
                    sender = me.userId.toString(),
                    receiver = friendId.toString(),
                    friendName = to.name.orEmpty(),
                    friendImage = to.profileImage ?: to.profile_image.orEmpty(),
                    myName = me.name ?: me.fullName.orEmpty(),
                    myImage = me.profileImage.orEmpty(),
                    messageType = saved.messageType.orEmpty(),
                    message = saved.message.orEmpty(),
                    messageId = saved.messageId.orEmpty(),
                    time = saved.time.orEmpty(),
                    forwarded = true
                )
            } catch (e: Exception) {
                Log.e(TAG, "message not kept in Firestore", e)
            }
        }
        SocketChat.scope.launch {
            try {
                ApiRepository().saveRecentChatApi(
                    "Bearer " + me.authToken,
                    SaveRecentChatRequest(toUserId = friendId.toString(), message = saved.message.orEmpty())
                )
            } catch (e: Exception) {
                Log.e(TAG, "save-recent-chat failed", e)
            }
        }
    }
}
