package com.app.hihlo.ui.chat.view_model

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.hihlo.model.common_response.CommonResponse
import com.app.hihlo.model.chat.RecentChats
import com.app.hihlo.model.get_recent_chat.response.GetRecentChatResponse
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.utils.network_utils.Resources
import com.app.hihlo.utils.network_utils.SingleLiveEvent
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch

class RecentChatListViewModel: ViewModel() {

    var chat_recentList: List<RecentChat> = emptyList()
    var chat_requestUsersList: List<RecentChat> = emptyList()
    var isLoaded: Boolean = false
    val firestore = FirebaseFirestore.getInstance()

    fun getRecentChatLists(userId: String): LiveData<List<RecentChats>> {
        val mainChatList = MutableLiveData<List<RecentChats>>()

        val uid = userId
        if (uid.isEmpty()) {
            mainChatList.value = emptyList()
            return mainChatList
        }

        firestore.collection("recentChats")
            .document(uid)
            .collection("chats")
            .orderBy("time", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, exception ->

                if (exception != null || snapshot == null || snapshot.isEmpty) {
                    mainChatList.value = emptyList()
                    return@addSnapshotListener
                }

                val chatlist = snapshot.documents
                    .mapNotNull { it.toObject(RecentChats::class.java) }
                    .filter { it.sender == uid && it.archived != "1" }
                    .sortedWith(
                        compareByDescending<RecentChats> { it.pinned == "1" }
                            .thenByDescending { it.time }
                    )

                mainChatList.value = chatlist
            }

        return mainChatList
    }



    private val recentChatLiveData = SingleLiveEvent<Resources<GetRecentChatResponse>>()

    fun getRecentChatLiveData(): LiveData<Resources<GetRecentChatResponse>> {
        return recentChatLiveData
    }
    fun hitGetRecentChatDataApi(token: String,
                                fromUserId: String? = null,
                                toUserId: String? = null,
                                type: String? = null,
    ) {
        Log.e("TTTTT", "TTTTT>>> "+fromUserId+" | "+toUserId+" | "+type)
        try {
            recentChatLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    recentChatLiveData.postValue(
                        Resources.success(
                            ApiRepository().getRecentChatApi(token, fromUserId, toUserId, type
                            )
                        )
                    )
                } catch (ex: Exception) {
                    recentChatLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }



    private val requestChatLiveData = SingleLiveEvent<Resources<GetRecentChatResponse>>()

    fun getRequestChatLiveData(): LiveData<Resources<GetRecentChatResponse>> {
        return requestChatLiveData
    }
    fun hitGetRequestChatDataApi(token: String,
                                fromUserId: String? = null,
                                toUserId: String? = null,
                                type: String? = null,
    ) {

        try {
            requestChatLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    requestChatLiveData.postValue(
                        Resources.success(
                            ApiRepository().getRecentChatApi(token, fromUserId, toUserId, type
                            )
                        )
                    )
                } catch (ex: Exception) {
                    requestChatLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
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
}
