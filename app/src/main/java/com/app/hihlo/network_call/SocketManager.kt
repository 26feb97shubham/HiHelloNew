package com.app.hihlo.network_call

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.app.hihlo.preferences.IS_LOGIN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import io.socket.client.IO
import io.socket.client.Socket
import org.json.JSONObject

/**
 * The app's single Socket.IO connection. It is open while a logged-in user has the app on
 * screen. The server reads the login token from the handshake as auth { "token": ... }.
 *
 * Call from the main thread; socket callbacks are moved to the main thread here.
 */
object SocketManager {
    const val SOCKET_URL = "https://hihlo.com"

    /** Testing only: show the socket status as a Toast. Set to false before going live. */
    private const val SHOW_STATUS_TOAST = true

    private const val TAG = "SocketManager"
    private const val LOGGED_IN = "2"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var socket: Socket? = null
    private var connectedToken: String? = null
    private var lastStatus: String? = null

    /**
     * Matches the connection to the saved login: connects after login, reconnects with the new
     * token after an account switch, closes after logout. Does nothing if already up to date.
     */
    fun sync(context: Context) {
        val appContext = context.applicationContext
        val token = loginToken(appContext)
        if (token == null) {
            disconnect()
            return
        }
        val current = socket
        if (current != null && token == connectedToken) {
            // No-op while connected or while the library is already retrying.
            current.connect()
            return
        }
        disconnect()
        open(appContext, token)
    }

    /** Closes on purpose (background or logout), so no Toast is shown. */
    fun disconnect() {
        socket?.apply {
            off()
            disconnect()
        }
        socket = null
        connectedToken = null
        lastStatus = null
    }

    private fun open(appContext: Context, token: String) {
        val options = IO.Options().apply {
            forceNew = true
            auth = mapOf("token" to token)
        }
        val newSocket = IO.socket(SOCKET_URL, options)
        newSocket.on(Socket.EVENT_CONNECT) {
            onStatus(appContext, newSocket, "Socket connected: $SOCKET_URL")
        }
        newSocket.on(Socket.EVENT_CONNECT_ERROR) { args ->
            onStatus(appContext, newSocket, "Socket error: ${reason(args)}")
        }
        newSocket.on(Socket.EVENT_DISCONNECT) { args ->
            onStatus(appContext, newSocket, "Socket disconnected: ${reason(args)}")
        }
        socket = newSocket
        connectedToken = token
        newSocket.connect()
    }

    private fun onStatus(appContext: Context, source: Socket, status: String) {
        mainHandler.post {
            // Skip late events of a closed socket, and the same error on every retry.
            if (source !== socket || status == lastStatus) return@post
            lastStatus = status
            Log.d(TAG, status)
            if (SHOW_STATUS_TOAST) {
                Toast.makeText(appContext, status, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Server refusals arrive as { "message": ... }, network failures as an exception. */
    private fun reason(args: Array<Any?>): String = when (val first = args.firstOrNull()) {
        is JSONObject -> first.optString("message", first.toString())
        is Throwable -> first.cause?.message ?: first.message ?: first.javaClass.simpleName
        null -> "unknown"
        else -> first.toString()
    }

    private fun loginToken(context: Context): String? {
        if (Preferences.getStringPreference(context, IS_LOGIN) != LOGGED_IN) return null
        return Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }
    }
}
