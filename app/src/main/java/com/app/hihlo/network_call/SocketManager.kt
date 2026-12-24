package com.app.hihlo.network_call

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.app.hihlo.preferences.IS_LOGIN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.engineio.client.transports.WebSocket
import com.app.hihlo.ui.chat.ChatReceipts
import com.app.hihlo.ui.chat.SocketChat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * The app's single Socket.IO connection. It is open while a logged-in user has the app on
 * screen. The server reads the login token from the handshake as auth { "token": ... }.
 *
 * Call from the main thread; socket callbacks are moved to the main thread here.
 */
object SocketManager {
    const val SOCKET_URL = "https://hihlo.com"

    private const val TAG = "SocketManager"
    private const val LOGGED_IN = "2"
    private const val SERVER_CLOSE_RETRY_MS = 3_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var socket: Socket? = null
    private var connectedToken: String? = null
    private var lastStatus: String? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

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
        _connected.value = false
    }

    /** App left the screen: a message that is being sent gets its answer first, then it closes. */
    fun closeInBackground() {
        if (!SocketChat.isSending) {
            disconnect()
            return
        }
        SocketChat.scope.launch {
            SocketChat.awaitSent()
            val visible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (!visible) disconnect()
        }
    }

    suspend fun awaitConnected(timeoutMs: Long): Boolean {
        if (connected.value) return true
        socket?.connect()
        return withTimeoutOrNull(timeoutMs) { connected.first { it } } == true
    }

    fun emit(event: String, data: JSONObject) {
        socket?.emit(event, data)
    }

    private fun open(appContext: Context, token: String) {
        val options = IO.Options().apply {
            forceNew = true
            auth = mapOf("token" to token)
            transports = arrayOf(WebSocket.NAME)
        }
        val newSocket = IO.socket(SOCKET_URL, options)
        newSocket.on(Socket.EVENT_CONNECT) {
            onStatus(appContext, newSocket, "Socket connected: $SOCKET_URL", isConnected = true)
        }
        newSocket.on(Socket.EVENT_CONNECT_ERROR) { args ->
            onStatus(appContext, newSocket, "Socket error: ${reason(args)}")
        }
        newSocket.on(Socket.EVENT_DISCONNECT) { args ->
            onStatus(appContext, newSocket, "Socket disconnected: ${reason(args)}")
            // The library reconnects by itself, except when the server closed the connection.
            if (args.firstOrNull() == "io server disconnect") {
                mainHandler.postDelayed({ if (newSocket === socket) newSocket.connect() }, SERVER_CLOSE_RETRY_MS)
            }
        }
        // Chat events: one listener each for the life of this socket, removed by off() on close.
        onChatEvent(newSocket, "message_sent", SocketChat::onMessageSent)
        onChatEvent(newSocket, "new_message", SocketChat::onNewMessage)
        onChatEvent(newSocket, "message_error", SocketChat::onMessageError)
        onChatEvent(newSocket, "messages_read", SocketChat::onMessagesRead)
        onChatEvent(newSocket, "message_deleted", SocketChat::onMessageDeleted)
        onChatEvent(newSocket, "message_edited", SocketChat::onMessageEdited)
        onChatEvent(newSocket, "message_forwarded", SocketChat::onMessageForwarded)
        onChatEvent(newSocket, "typing_start") { ChatReceipts.onSocketTyping(it, typing = true) }
        onChatEvent(newSocket, "typing_stop") { ChatReceipts.onSocketTyping(it, typing = false) }
        socket = newSocket
        connectedToken = token
        newSocket.connect()
    }

    private fun onChatEvent(source: Socket, event: String, handle: (JSONObject) -> Unit) {
        source.on(event) { args ->
            val data = args.firstOrNull() as? JSONObject ?: return@on
            mainHandler.post { if (source === socket) handle(data) }
        }
    }

    private fun onStatus(appContext: Context, source: Socket, status: String, isConnected: Boolean = false) {
        mainHandler.post {
            if (source === socket) {
                if (isConnected) SocketChat.onConnected()
                _connected.value = isConnected
            }
            // Skip late events of a closed socket, and the same error on every retry.
            if (source !== socket || status == lastStatus) return@post
            lastStatus = status
            Log.d(TAG, status)
        }
    }

    /** Server refusals arrive as { "message": ... }, network failures as an exception. */
    private fun reason(args: Array<Any?>): String = when (val first = args.firstOrNull()) {
        is JSONObject -> first.optString("message", first.toString())
        is Throwable -> first.cause?.message ?: first.message ?: first.javaClass.simpleName
        null -> "unknown"
        else -> first.toString()
    }

    private fun login(context: Context) =
        if (Preferences.getStringPreference(context, IS_LOGIN) != LOGGED_IN) null
        else Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload

    private fun loginToken(context: Context): String? =
        login(context)?.authToken?.takeIf { it.isNotBlank() }

    /** Id of the logged-in user, null when nobody is. */
    fun loginId(context: Context): String? =
        login(context)?.userId?.toString()?.takeIf { it.isNotBlank() && it != "0" }
}
