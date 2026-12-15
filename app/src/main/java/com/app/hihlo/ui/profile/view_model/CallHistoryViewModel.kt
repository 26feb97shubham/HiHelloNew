package com.app.hihlo.ui.profile.view_model

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.hihlo.model.call_history.CallHistoryResponse
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.utils.network_utils.Resources
import com.app.hihlo.utils.network_utils.SingleLiveEvent
import kotlinx.coroutines.launch

/** Switch for the Call History API. Flip to true once backend ships GET call-history. */
object CallHistoryApi {
    const val READY = false
}

class CallHistoryViewModel : ViewModel() {
    private val callHistory = SingleLiveEvent<Resources<CallHistoryResponse>>()
    fun callHistoryLiveData(): LiveData<Resources<CallHistoryResponse>> = callHistory

    fun load(token: String, type: String = "all", page: Int = 1) {
        if (!CallHistoryApi.READY) return
        callHistory.postValue(Resources.loading(null))
        viewModelScope.launch {
            try {
                callHistory.postValue(Resources.success(ApiRepository().getCallHistoryApi(token, type, page)))
            } catch (ex: Exception) {
                callHistory.postValue(Resources.error(ex.localizedMessage, null))
            }
        }
    }
}
