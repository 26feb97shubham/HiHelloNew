package com.app.hihlo.ui.chat.view_model

import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.hihlo.model.coin_details.CoinDetailsResponse
import com.app.hihlo.model.common_response.CommonResponse
import com.app.hihlo.enum.MediaType
import com.app.hihlo.model.block_user.request.BlockUserRequest
import com.app.hihlo.model.chat.MessageStatus
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.model.chat.typingBubble
import com.app.hihlo.network_call.SocketManager
import com.app.hihlo.ui.chat.ChatHistory
import com.app.hihlo.ui.chat.ChatReceipts
import com.app.hihlo.ui.chat.ReplyTo
import com.app.hihlo.ui.chat.SentGift
import com.app.hihlo.model.generate_agora_token.response.AgoraTokenResponse
import com.app.hihlo.model.post_comments.response.PostCommentsResponse
import com.app.hihlo.model.predefined_chats.PredefinedChatsResponse
import com.app.hihlo.model.save_recent_chat.request.SaveRecentChatRequest
import com.app.hihlo.model.save_recent_chat.response.SaveRecentChatResponse
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.model.send_gift.SendGiftResponse
import com.app.hihlo.model.unblock_user.request.UnblockUserRequest
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.utils.ChatUtils
import com.app.hihlo.utils.StoryChat
import com.app.hihlo.model.chat_conversation.SocketMessage
import com.app.hihlo.ui.chat.SocketChat
import com.app.hihlo.ui.chat.SocketText
import com.app.hihlo.HiHloApplication
import com.app.hihlo.utils.network_utils.Resources
import com.app.hihlo.utils.network_utils.SingleLiveEvent
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

class ChatViewModel : ViewModel() {
    companion object {
        const val UNDO_MS = 5_000L
        private const val FIRESTORE_WAIT_MS = 3_000L
    }

    val isChatDeleted = MutableLiveData(false)
    var creator = MutableLiveData("0")


    private val readMessagesLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getReadMessagesLiveData(): LiveData<Resources<CommonResponse>> {
        return readMessagesLiveData
    }
    fun hitReadMessagesApi(token: String, toUserId: String?=null, anotherUserId: String?=null) {

        try {
            readMessagesLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    readMessagesLiveData.postValue(
                        Resources.success(
                            ApiRepository().readMessagesApi(token, toUserId, anotherUserId)
                        )
                    )
                } catch (ex: Exception) {
                    readMessagesLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    private val getCoinDetailsLiveData = SingleLiveEvent<Resources<CoinDetailsResponse>>()

    fun getCoinDetailsLiveData(): LiveData<Resources<CoinDetailsResponse>> {
        return getCoinDetailsLiveData
    }
    fun hitCoinDetailsApi(token: String) {

        try {
            getCoinDetailsLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    getCoinDetailsLiveData.postValue(
                        Resources.success(
                            ApiRepository().coinDetailsApi(token)
                        )
                    )
                } catch (ex: Exception) {
                    getCoinDetailsLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    private val getSendGiftLiveData = SingleLiveEvent<Resources<SendGiftResponse>>()

    fun getSendGiftLiveData(): LiveData<Resources<SendGiftResponse>> {
        return getSendGiftLiveData
    }
    fun hitSendGiftApi(token: String, request: SendGiftRequest) {

        try {
            getSendGiftLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    getSendGiftLiveData.postValue(
                        Resources.success(
                            ApiRepository().sendGiftApi(token, request)
                        )
                    )
                } catch (ex: Exception) {
                    getSendGiftLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }



    private val blockUserLiveData = SingleLiveEvent<Resources<PostCommentsResponse>>()

    fun getBlockUserLiveData(): LiveData<Resources<PostCommentsResponse>> {
        return blockUserLiveData
    }
    fun hitBlockUserApi(token:String, request:BlockUserRequest) {

        try {
            blockUserLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    blockUserLiveData.postValue(
                        Resources.success(
                            ApiRepository().blockUserApi(token, request)
                        )
                    )
                } catch (ex: Exception) {
                    blockUserLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    private val unblockUserLiveData = SingleLiveEvent<Resources<PostCommentsResponse>>()

    fun getUnblockUserLiveData(): LiveData<Resources<PostCommentsResponse>> {
        return unblockUserLiveData
    }
    fun hitUnblockUserApi(token:String, request: UnblockUserRequest) {

        try {
            unblockUserLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    unblockUserLiveData.postValue(
                        Resources.success(
                            ApiRepository().unblockUserApi(token, request)
                        )
                    )
                } catch (ex: Exception) {
                    unblockUserLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }



    private val saveRecentChatLiveData = SingleLiveEvent<Resources<SaveRecentChatResponse>>()

    fun getSaveRecentChatLiveData(): LiveData<Resources<SaveRecentChatResponse>> {
        return saveRecentChatLiveData
    }
    fun hitSaveRecentChatDataApi(token: String,
                                request: SaveRecentChatRequest) {

        try {
            saveRecentChatLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    saveRecentChatLiveData.postValue(
                        Resources.success(
                            ApiRepository().saveRecentChatApi(token, request
                            )
                        )
                    )
                } catch (ex: Exception) {
                    saveRecentChatLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }
    private val generateAgoraTokenLiveDate = SingleLiveEvent<Resources<AgoraTokenResponse>>()
    fun getGenerateAgoraTokenLiveData(): LiveData<Resources<AgoraTokenResponse>> {
        return generateAgoraTokenLiveDate
    }

    fun hitGenerateAgoraTokenDataApi(token: String, channelName: String, calleeId: String, uid:String, callType: String , sender_id: String) {

        try {
            generateAgoraTokenLiveDate.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    generateAgoraTokenLiveDate.postValue(
                        Resources.success(
                            ApiRepository().generateAgoraToken(token, channelName, calleeId, uid, callType, sender_id)
                        )
                    )
                } catch (ex: Exception) {
                    generateAgoraTokenLiveDate.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    private val predefinedChatLiveData = SingleLiveEvent<Resources<PredefinedChatsResponse>>()

    fun getPredefinedChatLiveData(): LiveData<Resources<PredefinedChatsResponse>> {
        return predefinedChatLiveData
    }
    fun hitPredefinedChatsApi(token: String) {

        try {
            predefinedChatLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    predefinedChatLiveData.postValue(
                        Resources.success(
                            ApiRepository().getPredefinedChatsApi(token
                            )
                        )
                    )
                } catch (ex: Exception) {
                    predefinedChatLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    val name = MutableLiveData<String>()
    val message = MutableLiveData<String>()
    val imageUrl = MutableLiveData<String>()
    val firestore = FirebaseFirestore.getInstance()

    fun sendMessage(
        sender: String,
        receiver: String,
        friendName: String,
        friendImage: String,
        messageType: String,
        message: String,
        pinned: String,
        archived: String,
        url: String,
        duration: String?,
        repliedMessage: String?=null,
        gift: SentGift? = null,
    ) = viewModelScope.launch(Dispatchers.IO) {
        Log.i("TAG", "sendMessage: "+repliedMessage)
        try {
            if (message.isEmpty() && messageType== MediaType.TEXT.name) {
                Log.e("ChatAppViewModel", "Message is null or empty")
                return@launch
            }

            val currentUid = sender
            if (currentUid.isEmpty()) {
                Log.e("Firestore", "UID is null or empty. Aborting sendMessage.")
                return@launch
            }

            val messageId = UUID.randomUUID().toString()
            // The same in the message and in both Chats rows: the ticks compare them.
            val time = ChatUtils.getTime()
            val hashMap = hashMapOf<String, Any>(
                "sender" to sender,
                "receiver" to receiver,
//                if (messageType== MediaType.AUDIO.name) "url" to url else "message" to "message",
//                if (messageType== MediaType.TEXT.name) "url" to "url" else "message" to message,
                if (message.isEmpty()) "url" to url else "message" to message,
                "time" to time,
                "statusSent" to MessageStatus.SENT.name,
                "messageType" to messageType,
                "messageId" to messageId,
            )
            if (duration?.isNotEmpty() == true) {
                hashMap["duration"] = duration
            }
            if (messageType == MediaType.REPLY.name) {
                hashMap["repliedMessage"] = repliedMessage.toString()
            }
            gift?.let { hashMap.putAll(it.fields()) }

            firestore.collection("Messages")
                .document(sender + "_" + receiver)
                .collection("chats")
                .document(messageId)
                .set(hashMap)
                .addOnCompleteListener { taskmessage ->
                    Log.i("TAG", "sendMessage message: $taskmessage")
                    this@ChatViewModel.message.value = ""
                    firestore.collection("Messages")
                        .document(receiver + "_" + sender)
                        .collection("chats")
                        .document(messageId)
                        .set(hashMap)
                        .addOnCompleteListener { _ -> }

                    // all work for recent list
                    val setHashap = hashMapOf<String, Any>(
                        "friendId" to receiver,
                        "time" to time,
                        "sender" to currentUid,
                        "message" to message,
                        "friendImage" to friendImage,
                        "name" to friendName,
                        "person" to "you",
                        "pinned" to pinned,
                        "archived" to archived,
                        "messageType" to messageType,
                    )
                    if (messageType == MediaType.REPLY.name) {
                        setHashap["repliedMessage"] = repliedMessage.toString()
                    }

                    firestore.collection("recentChats")
                        .document(currentUid)
                        .collection("chats")
                        .document(receiver)
                        .set(setHashap)

                    // Updating friend's recent chat
                    val chatDocRef = firestore.collection("recentChats")
                        .document(receiver)
                        .collection("chats")
                        .document(currentUid)

                    chatDocRef.get().addOnSuccessListener { documentSnapshot ->
                        if (documentSnapshot.exists()) {
                            chatDocRef
                                .update(
                                    "message", message,
                                    "time", time,
                                    "person", name.value ?: "",
                                    "friendImage", imageUrl.value ?: "",
                                    "name", name.value ?: "",
                                    "messageType", messageType,
                                ).addOnSuccessListener {
                                    Log.d("Firestore", "Chat updated successfully")
                                }.addOnFailureListener { e ->
                                    Log.e("Firestore", "Error updating chat", e)
                                }
                        } else {
                            val setHashmap = hashMapOf<String, Any>(
                                "message" to message,
                                "time" to time,
                                "person" to name.value.toString(),
                                "friendImage" to imageUrl.value.toString(),
                                "name" to name.value.toString(),
                                "friendId" to currentUid,
                                "sender" to receiver,
                                "pinned" to "0",
                                "archived" to "0",
                                "messageType" to messageType
                            )
                            chatDocRef.set(setHashmap).addOnSuccessListener {
                                Log.d("Firestore", "New chat document created successfully")
                            }.addOnFailureListener { e ->
                                Log.e("Firestore", "Error creating chat document", e)
                            }
                        }
                    }.addOnFailureListener { e ->
                        Log.e("Firestore", "Error checking document existence", e)
                    }

                    // firestore.collection("Users").document(receiver)
                    //     .addSnapshotListener { value, error ->
                    //         if (error != null) {
                    //             return@addSnapshotListener
                    //         }
                    //         Log.i("TAG", "sendMessage 1: $value       $error")
                    //         if (value != null && value.exists()) {
                    //             Log.i("TAG", "sendMessage: preference token " + Preferences.getStringPreference(MyApplication.appContext, FCM_TOKEN))
                    //             val token = value.getString("fcm_token")
                    //
                    //             if (message.isNotEmpty() && receiver.isNotEmpty()) {
                    //                 Log.i("TAG", "sendMessage fb console token: " + token)
                    //                 PushNotification(
                    //                     MessageData(
                    //                         token ?: "",
                    //                         data = mapOf(
                    //                             "title" to friendName,
                    //                             "message" to message,
                    //                             "receiver" to sender,
                    //                             "friendImage" to friendImage,
                    //                             "friendName" to friendName,
                    //                             "messageId" to messageId,
                    //                         )
                    //                     )
                    //                 ).also {
                    //                     // sendNotification(it)
                    //                 }
                    //             } else {
                    //                 Log.i("TAG", "sendMessage 3: " + value)
                    //             }
                    //         }
                    //
                    //         if (taskmessage.isSuccessful) {
                    //             this@ChatViewModel.message.value = ""
                    //         }
                    //     }
                }

        } catch (e: Exception) {
            e.printStackTrace()
            Log.i("TAG", "sendMessage error: $e")
            return@launch
        }
    }

    fun startMessagesListener(friendId: String, userId: String) {
        this.friendId = friendId
        this.userId = userId
        watchTyping()
        // remove old listener if exists
        messagesListener?.remove()

        messagesListener = firestore.collection("Messages")
            .document("${userId}_${friendId}")
            .collection("chats")
            .orderBy("time", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, exception ->
                firestoreLoaded.complete(Unit)
                if (exception != null) {
                    Log.e("MessageRepo", "Error fetching messages: ${exception.message}")
                    return@addSnapshotListener
                }

                val messagesList = snapshot?.documents?.mapNotNull { document ->
                    document.toObject(Messages::class.java)?.apply {
                        date = ChatUtils.getDay(time ?: "", "yyyy-MM-dd HH:mm:ss")
                    }
                } ?: emptyList()
                firestoreMessages = messagesList
                messagesList.forEach { live.remove(SocketText.serverId(it)) }
                publishMessages()
                markSeen()
            }
    }
    private var messagesListener: ListenerRegistration? = null

    fun stopMessagesListener() {
        messagesListener?.remove()
        messagesListener = null
    }

    // ── Ticks and typing (ChatReceipts) ───────────────────────────────────────────────────────

    private var friendId = ""
    private var userId = ""
    private var onScreen = false
    private var typingJob: Job? = null
    private var friendTyping = false
    /** Their messages up to here are marked as seen. */
    private var seenUpTo: String? = null

    /** Only a chat that is on screen, and not a request I have not replied to, marks "seen". */
    fun setChatOnScreen(friendId: String, visible: Boolean) {
        onScreen = visible
        ChatReceipts.onChatVisible(friendId, visible)
        markSeen()
    }

    private fun markSeen() {
        if (!onScreen) return
        (firestoreMessages + live.values).filter { it.sender == friendId }.mapNotNull(SocketText::serverId).maxOrNull()
            ?.let { SocketChat.sendRead(friendId.toIntOrNull() ?: 0, it) }
        val theirs = firestoreMessages.filter { it.sender == friendId }
        val newest = theirs.lastOrNull()?.let { "${theirs.size} ${it.messageId}" } ?: return
        if (newest != seenUpTo) ChatReceipts.markSeen(userId, friendId) { seenUpTo = newest }
    }

    private fun watchTyping() {
        if (typingJob != null) return
        typingJob = viewModelScope.launch {
            launch {
                ChatReceipts.typing.map { friendId in it }.distinctUntilChanged().collect {
                    friendTyping = it
                    publishMessages()
                }
            }
            // Back online: what was seen meanwhile is reported now.
            launch { SocketManager.connected.filter { it }.collect { markSeen() } }
        }
    }

    // ── Text messages over the socket ─────────────────────────────────────────────────────────
    // The chat shows Firestore (photos, voice notes, gifts, calls and a copy of the texts) plus
    // what is not there: texts from the server's history, texts that just came over the socket and
    // texts still being sent. A saved text has the same id in both.

    private var firestoreMessages: List<Messages> = emptyList()
    /** Messages of the server that Firestore does not have, by server id. */
    private val live = LinkedHashMap<Long, Messages>()
    /** When the server saved the messages in [live]. */
    private val serverTimes = HashMap<Long, String?>()
    private val sending = LinkedHashMap<String, Messages>()
    private var socketMessagesJob: Job? = null
    private val history = ChatHistory { page ->
        friendId.toIntOrNull()?.let { SocketChat.historyPage(it, page) }
            ?.also { it.messages.orEmpty().filter { message -> message.isEdited == 1 }.forEach(::keepEdit) }
    }
    /** Edited messages by server id; Firestore may still have their old text. */
    private val edits = HashMap<Long, SocketMessage>()
    private var olderJob: Job? = null
    private val firestoreLoaded = CompletableDeferred<Unit>()
    /** Server ids of messages deleted while this chat is open; Firestore may still have them. */
    private val deleted = HashSet<Long>()

    /** A text that was not sent, to put back in the message box. */
    data class UnsentText(val text: String, val replyTo: Messages?)

    private val unsentTextLiveData = SingleLiveEvent<UnsentText>()
    fun getUnsentTextLiveData(): LiveData<UnsentText> = unsentTextLiveData

    /** My edit of [message] to [text] was not saved. */
    data class FailedEdit(val message: Messages, val text: String)

    private val failedEditLiveData = SingleLiveEvent<FailedEdit>()
    fun getFailedEditLiveData(): LiveData<FailedEdit> = failedEditLiveData

    private fun keepEdit(message: SocketMessage) {
        edits[message.id] = message
    }

    private fun withEdit(message: Messages): Messages {
        val edit = SocketText.serverId(message)?.let { edits[it] } ?: return message
        return SocketText.withEdit(message, edit)
    }

    private fun publishMessages() {
        val saved = (firestoreMessages + live.values)
            .filterNot { it.messageId in hidden }
            .filterNot { message -> SocketText.serverId(message)?.let { it in deleted || history.isDeleted(it) } == true }
            .map { withSeen(withEdit(it)) }
            .sortedWith(compareBy({ it.time.orEmpty() }, { SocketText.serverId(it) ?: 0L }))
        val messages = saved + sending.values
        _messagesFlow.value = if (friendTyping) messages + typingBubble(friendId, messages.lastOrNull()?.date) else messages
    }

    /** Blue ticks on my texts up to the last one they have read. */
    private fun withSeen(message: Messages): Messages {
        val id = SocketText.serverId(message) ?: return message
        val seen = message.sender == userId && id <= SocketChat.readUpTo(friendId.toIntOrNull() ?: 0)
        return if (seen && message.statusSent != MessageStatus.SEEN.name) message.copy(statusSent = MessageStatus.SEEN.name)
            else message
    }

    /** Shows this person's server messages for as long as the chat exists. */
    fun startSocketMessages(friendId: Int, userId: String) {
        if (socketMessagesJob != null) return
        this.friendId = friendId.toString()
        this.userId = userId
        socketMessagesJob = viewModelScope.launch {
            launch {
                SocketChat.messages.collect { message ->
                    val mine = message.senderId.toString() == userId
                    val inThisChat = if (mine) message.conversationId == SocketChat.knownConversationId(friendId)
                        else message.senderId == friendId
                    if (inThisChat && !mine) ChatReceipts.hideTyping(friendId.toString())
                    if (inThisChat) showSaved(message, userId, friendId.toString(), quote = null)
                    if (inThisChat && !mine) markSeen()
                }
            }
            launch {
                SocketChat.deleted.collect { id ->
                    deleted += id
                    live.remove(id)
                    publishMessages()
                }
            }
            launch {
                SocketChat.edited.collect {
                    keepEdit(it)
                    publishMessages()
                }
            }
            launch { SocketChat.readChanged.collect { publishMessages() } }
            launch {
                SocketChat.cleared.filter { it == friendId }.collect {
                    // Firestore's copies go away by themselves.
                    live.keys.removeAll { id -> SocketChat.isCleared(friendId, serverTimes[id]) }
                    publishMessages()
                }
            }
            launch {
                val newest = history.loadNewest()
                // Everything at once, so the chat does not grow in two steps when it opens.
                withTimeoutOrNull(FIRESTORE_WAIT_MS) { firestoreLoaded.await() }
                showHistory(newest)
            }
            // Back online: what was missed meanwhile.
            launch { SocketManager.connected.drop(1).filter { it }.collect { showHistory(history.loadNewest()) } }
        }
    }

    /** The person scrolled up to the oldest messages. */
    fun loadOlderMessages() {
        if (olderJob?.isActive == true) return
        olderJob = viewModelScope.launch {
            // Texts that Firestore has are on screen already: go on until there is something new.
            do {
                val older = history.loadOlder()
            } while (older.isNotEmpty() && !showHistory(older))
        }
    }

    /** False when all of [messages] were on screen already. */
    private fun showHistory(messages: List<SocketMessage>): Boolean {
        val friend = friendId.toIntOrNull() ?: return false
        val shown = firestoreMessages.mapNotNullTo(HashSet()) { SocketText.serverId(it) }
        val new = messages.filter { it.id !in shown && it.id !in live && !SocketChat.isInDeletedChat(friend, it) }
        new.forEach {
            val quote = it.replyMessage?.takeIf { text -> it.replyToMessageId != null && text.isNotBlank() }
            serverTimes[it.id] = it.createdAt
            live[it.id] = SocketText.toChatMessage(it, userId, friendId, quote)
        }
        // Also without new ones: the history says which messages were deleted.
        publishMessages()
        markSeen()
        return new.isNotEmpty()
    }

    private fun showSaved(message: SocketMessage, userId: String, friendId: String, quote: String?, replyTo: Messages? = null): Messages {
        val repliedText = quote ?: message.replyToMessageId?.let { id ->
            (firestoreMessages + live.values).firstOrNull { SocketText.serverId(it) == id }?.message
        }
        val saved = SocketText.toChatMessage(message, userId, friendId, repliedText)
            .let { if (replyTo == null) it else ReplyTo.answering(it, replyTo) }
        if (firestoreMessages.none { it.messageId == saved.messageId }) {
            serverTimes[message.id] = message.createdAt
            live[message.id] = saved
        }
        publishMessages()
        return saved
    }

    /**
     * Sends a text over the socket. The bubble shows at once, without a tick until the server
     * has saved it.
     */
    fun sendText(
        token: String,
        userId: String,
        userName: String,
        userImage: String,
        friendId: String,
        friendName: String,
        friendImage: String,
        text: String,
        /** The message this text answers. */
        replyTo: Messages?,
        /** recent-chats id of a message request that this reply accepts. */
        requestChatId: String? = null,
    ) {
        val friend = friendId.toIntOrNull() ?: return
        val localId = SocketText.SENDING + UUID.randomUUID()
        sending[localId] = SocketText.sending(localId, userId, friendId, text, replyTo)
        publishMessages()
        SocketChat.scope.launch {
            val message = try {
                SocketChat.sendText(friend, text, replyTo?.let(SocketText::serverId))
            } catch (e: SocketChat.SendException) {
                sending.remove(localId)
                publishMessages()
                Toast.makeText(HiHloApplication.appContext, e.message, Toast.LENGTH_SHORT).show()
                unsentTextLiveData.value = UnsentText(text, replyTo)
                return@launch
            }
            sending.remove(localId)
            val saved = showSaved(message, userId, friendId, quote = null, replyTo)
            // Own coroutine: Firestore waits for its server when the phone is offline.
            launch {
                try {
                    StoryChat.writeFirestore(
                        sender = userId,
                        receiver = friendId,
                        friendName = friendName,
                        friendImage = friendImage,
                        myName = userName,
                        myImage = userImage,
                        messageType = saved.messageType.orEmpty(),
                        message = saved.message.orEmpty(),
                        messageId = saved.messageId.orEmpty(),
                        time = saved.time.orEmpty(),
                        repliedMessage = saved.repliedMessage.orEmpty(),
                        replyTo = replyTo
                    )
                } catch (e: Exception) {
                    Log.e("ChatViewModel", "message not kept in Firestore", e)
                }
            }
            if (requestChatId != null) acceptRequest(token, requestChatId)
            // Keeps the Chats / Requests tabs of both people up to date.
            try {
                saveRecentChatLiveData.value = Resources.success(
                    ApiRepository().saveRecentChatApi(token, SaveRecentChatRequest(toUserId = friendId, message = text))
                )
            } catch (e: Exception) {
                Log.e("ChatViewModel", "save-recent-chat failed", e)
            }
        }
    }

    private suspend fun acceptRequest(token: String, chatId: String) {
        handleMessageRequestLiveData.value = try {
            Resources.success(ApiRepository().handleMessageRequestApi(token, chatId, "accept"))
        } catch (e: Exception) {
            Log.e("ChatViewModel", "request not accepted", e)
            Resources.error(e.localizedMessage, null)
        }
    }

    private val _messagesFlow = MutableStateFlow<List<Messages>>(emptyList())
    val messagesFlow: StateFlow<List<Messages>> = _messagesFlow.asStateFlow()


    // ── Delete with Undo ──────────────────────────────────────────────────────────────────────

    /** A message that is gone from the screen and gets deleted at [endsAt], unless it is undone. */
    class PendingDelete(val message: Messages, val everyone: Boolean) {
        val endsAt = SystemClock.elapsedRealtime() + UNDO_MS
    }

    private val _pendingDelete = MutableStateFlow<PendingDelete?>(null)
    val pendingDelete: StateFlow<PendingDelete?> = _pendingDelete.asStateFlow()
    /** Ids of messages that are being deleted. */
    private val hidden = HashSet<String>()
    private var undoTimer: Job? = null

    fun deleteWithUndo(message: Messages, everyone: Boolean) {
        val id = message.messageId?.takeIf { it.isNotBlank() } ?: return
        finishDelete()
        hidden += id
        _pendingDelete.value = PendingDelete(message, everyone)
        publishMessages()
        undoTimer = viewModelScope.launch {
            delay(UNDO_MS)
            finishDelete()
        }
    }

    fun undoDelete() {
        val undone = _pendingDelete.value ?: return
        undoTimer?.cancel()
        _pendingDelete.value = null
        hidden -= undone.message.messageId.orEmpty()
        publishMessages()
    }

    /** No more Undo: deletes the waiting message. */
    fun finishDelete() {
        val delete = _pendingDelete.value ?: return
        _pendingDelete.value = null
        deleteMessage(delete.message, delete.everyone)
        undoTimer?.cancel()
    }

    /** My reaction on both people's Firestore copies; the same emoji again takes it back. */
    fun react(message: Messages, emoji: String) {
        val messageId = message.messageId?.takeIf { it.isNotBlank() } ?: return
        val value: Any = if (message.reactions[userId] == emoji) FieldValue.delete() else emoji
        fun save(copy: String) = firestore.collection("Messages").document(copy).collection("chats").document(messageId)
            .update(FieldPath.of("reactions", userId), value)
        save("${userId}_$friendId").addOnFailureListener { e ->
            Log.e("Firestore", "Reaction not saved", e)
            Toast.makeText(HiHloApplication.appContext, "Couldn't react to this message.", Toast.LENGTH_SHORT).show()
        }
        // They may have deleted their copy, which is fine.
        save("${friendId}_$userId").addOnFailureListener { e -> Log.e("Firestore", "Reaction not sent", e) }
    }

    /** Unsends my message ([everyone]), or removes a message only from my own chat. */
    private fun deleteMessage(message: Messages, everyone: Boolean) {
        val friend = friendId
        val me = userId
        val messageId = message.messageId?.takeIf { it.isNotBlank() } ?: return
        SocketChat.scope.launch {
            val serverId = SocketText.serverId(message)
            try {
                if (serverId != null) SocketChat.deleteMessage(friend.toIntOrNull() ?: return@launch, serverId, everyone)
            } catch (e: SocketChat.SendException) {
                Toast.makeText(HiHloApplication.appContext, e.message, Toast.LENGTH_SHORT).show()
                hidden -= messageId
                publishMessages()
                return@launch
            }
            // Firestore keeps one copy of the chat for each person.
            val copies = if (everyone) listOf("${me}_$friend", "${friend}_$me") else listOf("${me}_$friend")
            copies.forEach { copy ->
                firestore.collection("Messages").document(copy).collection("chats").document(messageId).delete()
                    .addOnFailureListener { e -> Log.e("Firestore", "Failed to delete message", e) }
            }
        }
    }

    /** Changes the text of my message; the bubble changes once the server has saved it. */
    fun editMessage(message: Messages, text: String) {
        val friend = friendId
        val me = userId
        val messageId = message.messageId ?: return
        val serverId = SocketText.serverId(message) ?: return
        SocketChat.scope.launch {
            val saved = try {
                SocketChat.editMessage(friend.toIntOrNull() ?: return@launch, serverId, text)
            } catch (e: SocketChat.SendException) {
                Toast.makeText(HiHloApplication.appContext, e.message, Toast.LENGTH_SHORT).show()
                failedEditLiveData.value = FailedEdit(message, text)
                return@launch
            }
            // Both people's Firestore copies. A text that is only in the server's history has none.
            listOf("${me}_$friend", "${friend}_$me").forEach { copy ->
                firestore.collection("Messages").document(copy).collection("chats").document(messageId)
                    .update("message", saved.message.orEmpty(), "editedAt", SocketText.editTime(saved))
                    .addOnFailureListener { e -> Log.e("Firestore", "Failed to edit message", e) }
            }
        }
    }

    fun deleteChat(sender: String, receiver: String, token: String) {
        val chatId = sender + "_" + receiver
        val chatRef = firestore.collection("Messages").document(chatId).collection("chats")

        chatRef.get().addOnSuccessListener { documents ->
            val batch = firestore.batch()

            for (document in documents) {
                batch.delete(document.reference) // Add all deletes to the batch
            }

            // Commit the batch to delete all messages in one call
            batch.commit().addOnSuccessListener {
                live.clear()
                receiver.toIntOrNull()?.let(SocketChat::onChatDeleted)
                // Now delete the chat document after messages are removed
                firestore.collection("Messages").document(chatId).delete()
                    .addOnSuccessListener {
                        isChatDeleted.value = true
                        Toast.makeText(
                            HiHloApplication.appContext?.applicationContext,
                            "Chat deleted successfully",
                            Toast.LENGTH_SHORT
                        ).show()
                        hitSaveRecentChatDataApi("Bearer $token", SaveRecentChatRequest(toUserId = receiver, message = " "))
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(
                            HiHloApplication.appContext?.applicationContext,
                            "Failed to delete chat",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
            }.addOnFailureListener { e ->
                Toast.makeText(
                    HiHloApplication.appContext?.applicationContext,
                    "Failed to delete messages",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }.addOnFailureListener { e ->
            Toast.makeText(
                HiHloApplication.appContext?.applicationContext,
                "Failed to fetch messages",
                Toast.LENGTH_SHORT
            ).show()
        }
    }








    private val handleMessageRequestLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getHandleMessageRequestLiveData(): LiveData<Resources<CommonResponse>> {
        return handleMessageRequestLiveData
    }
    fun hitHandleMessageRequestDataApi(token: String, chatId: String, action: String) {

        try {
            handleMessageRequestLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    handleMessageRequestLiveData.postValue(
                        Resources.success(
                            ApiRepository().handleMessageRequestApi(token, chatId, action
                            )
                        )
                    )
                } catch (ex: Exception) {
                    handleMessageRequestLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }
    /*fun getPaidChatDetail(userid: String){
        firestore.collection("Users").document(userid).get()
            .addOnSuccessListener { snapshot ->
                if (snapshot != null && snapshot.exists()) {
                    paid.value = snapshot.getString("paid")
                    creator.value = snapshot.getString("creator")
                    Log.d("Firestore", "Updated Total Number: $paid $creator")
                }
            }
    }*/

    private val predefinedChatOfUserLiveData = SingleLiveEvent<Resources<PredefinedChatsResponse>>()

    fun getPredefinedChatOfUserLiveData(): LiveData<Resources<PredefinedChatsResponse>> {
        return predefinedChatOfUserLiveData
    }
    fun hitPredefinedChatsOfUserApi(token: String) {

        try {
            predefinedChatOfUserLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    predefinedChatOfUserLiveData.postValue(
                        Resources.success(
                            ApiRepository().getPredefinedChatsOfUserApi(token
                            )
                        )
                    )
                } catch (ex: Exception) {
                    predefinedChatOfUserLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }



    private val deletePredefinedChatLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getDeletePredefinedChatLiveData(): LiveData<Resources<CommonResponse>> {
        return deletePredefinedChatLiveData
    }
    fun hitDeletePredefinedChatApi(token: String, id: String) {

        try {
            deletePredefinedChatLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    deletePredefinedChatLiveData.postValue(
                        Resources.success(
                            ApiRepository().deletePreDefinedChatApi(token, id
                            )
                        )
                    )
                } catch (ex: Exception) {
                    deletePredefinedChatLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    private val addPredefinedChatLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getAddPredefinedChatLiveData(): LiveData<Resources<CommonResponse>> {
        return addPredefinedChatLiveData
    }
    fun hitAddPredefinedChatApi(token: String, preDefinedChat: String) {

        try {
            addPredefinedChatLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    addPredefinedChatLiveData.postValue(
                        Resources.success(
                            ApiRepository().addPreDefinedChatApi(token, preDefinedChat
                            )
                        )
                    )
                } catch (ex: Exception) {
                    addPredefinedChatLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    private val editPredefinedChatLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getEditPredefinedChatLiveData(): LiveData<Resources<CommonResponse>> {
        return editPredefinedChatLiveData
    }
    fun hitEditPredefinedChatApi(token: String, preDefinedChatId: String, preDefinedChat: String) {

        try {
            editPredefinedChatLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    editPredefinedChatLiveData.postValue(
                        Resources.success(
                            ApiRepository().editPreDefinedChatApi(token, preDefinedChatId, preDefinedChat
                            )
                        )
                    )
                } catch (ex: Exception) {
                    editPredefinedChatLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

}