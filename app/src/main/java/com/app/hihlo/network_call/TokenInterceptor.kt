package com.app.hihlo.network_call

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.app.hihlo.preferences.FCM_TOKEN
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.SignupFlowActivity
import com.app.hihlo.utils.AgoraUtils.isAppOnForeground
import com.app.hihlo.HiHloApplication
import okhttp3.Interceptor
import okhttp3.Response
import org.json.JSONObject

class TokenInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        val path = request.url.encodedPath
        val isChat = path.endsWith("/chat/conversations") || path.endsWith("/chat/conversations-list")
        if (isChat && response.code in listOf(400, 402, 403, 404)) {
            // The list loads by itself in the background, and a failed send shows its own message.
            Log.e("TokenInterceptor", "${request.method} $path: ${response.code}")
        } else if (response.code == 404||response.code == 402 || response.code==400|| response.code==403) {
            val responseBody = response.peekBody(Long.MAX_VALUE)
            val rawJson = responseBody.string()

            val message = try {
                val jsonObject = JSONObject(rawJson)
                jsonObject.optString("message", "Something went wrong")
            } catch (e: Exception) {
                "Something went wrong"
            }

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(HiHloApplication.appContext, message, Toast.LENGTH_LONG).show()
            }
        }else if (response.code == 401/*||response.code == 500*/){
            val requestUrl = request.url.toString()
            if (requestUrl.contains("coin-details") || requestUrl.contains("status")) {
                Log.e("TokenInterceptor", "Ignoring 401 from: $requestUrl")
                return response
            }
            if (isAppOnForeground(HiHloApplication.appContext!!)){
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(HiHloApplication.appContext, "Session expired. Please log in.", Toast.LENGTH_SHORT).show()
                }
                Preferences.removeAllPreferencesExcept(HiHloApplication.appContext!!, listOf(FCM_TOKEN, com.app.hihlo.preferences.SAVED_ACCOUNTS_LIST))
                Preferences.setStringPreference(HiHloApplication.appContext!!, com.app.hihlo.preferences.IS_LOGIN, "0")
                val intent = Intent(HiHloApplication.appContext, SignupFlowActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
                HiHloApplication.appContext?.startActivity(intent)
            }
        }
        else if ((response.code==502||response.code==429) && !isMediaUpload(request.url.encodedPath)){
            // Media uploads show their own message (BackgroundUploadManager):
            // a 502 there often means the server is still saving the video.
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(HiHloApplication.appContext, "There is some technical glitch. Internet connection may be interrupted. Please try again later!", Toast.LENGTH_LONG).show()
            }
        }


        if (response.code == 500) {
            Log.e("TokenInterceptor", "Server error 500 occurred")
        }

        return response
    }

    private fun isMediaUpload(path: String): Boolean =
        path.endsWith("/add-story") || path.endsWith("/add-post") || path.endsWith("/post-reels")
}
