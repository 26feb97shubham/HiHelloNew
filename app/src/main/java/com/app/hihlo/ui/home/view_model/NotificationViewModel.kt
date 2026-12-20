package com.app.hihlo.ui.home.view_model

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.hihlo.model.common_response.CommonResponse
import com.app.hihlo.model.notification.response.GetNotificationActorsResponse
import com.app.hihlo.model.notification.response.GetNotificationListResponse
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.utils.network_utils.Resources
import com.app.hihlo.utils.network_utils.SingleLiveEvent
import kotlinx.coroutines.launch

class NotificationViewModel: ViewModel() {

    private val notificationActorsLiveData =
        SingleLiveEvent<Resources<GetNotificationActorsResponse>>()

    fun getNotificationActorsLiveData(): LiveData<Resources<GetNotificationActorsResponse>> =
        notificationActorsLiveData

    fun hitNotificationActorsApi(
        token: String,
        reelOrPostId: Int,
        notificationType: String,
        limit: Int = 20,
        offset: Int = 0,
        page: Int = 0
    ) {
        notificationActorsLiveData.postValue(Resources.loading(null))
        viewModelScope.launch {
            try {
                notificationActorsLiveData.postValue(
                    Resources.success(
                        ApiRepository().getNotificationActorsApi(
                            token, reelOrPostId, notificationType, limit, offset, page
                        )
                    )
                )
            } catch (ex: Exception) {
                notificationActorsLiveData.postValue(
                    Resources.error(ex.localizedMessage, null)
                )
            }
        }
    }

    private val notificationListLiveDate = SingleLiveEvent<Resources<GetNotificationListResponse>>()

    fun getNotificationLiveData(): LiveData<Resources<GetNotificationListResponse>> {
        return notificationListLiveDate
    }
    fun hitNotificationListDataApi(token: String, limit: String, page: String) {

        try {
            notificationListLiveDate.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    notificationListLiveDate.postValue(
                        Resources.success(
                            ApiRepository().getNotificationListApi(token, limit, page
                            )
                        )
                    )
                } catch (ex: Exception) {
                    notificationListLiveDate.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }


    private val readNotificationLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getReadNotificationLiveData(): LiveData<Resources<CommonResponse>> {
        return readNotificationLiveData
    }
    fun hitReadNotificationDataApi(token: String) {

        try {
            readNotificationLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    readNotificationLiveData.postValue(
                        Resources.success(
                            ApiRepository().notificationReadApi(token
                            )
                        )
                    )
                } catch (ex: Exception) {
                    readNotificationLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }



    private val deleteNotificationLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getDeleteNotificationLiveData(): LiveData<Resources<CommonResponse>> {
        return deleteNotificationLiveData
    }
    fun hitDeleteNotificationDataApi(
        token: String,
        items: List<com.app.hihlo.model.notification.request.DeleteNotificationRequest.Item>? = null,
    ) {

        try {
            deleteNotificationLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    deleteNotificationLiveData.postValue(
                        Resources.success(
                            ApiRepository().notificationDeleteApi(token, items
                            )
                        )
                    )
                } catch (ex: Exception) {
                    deleteNotificationLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

    private val followUserLiveData = SingleLiveEvent<Resources<CommonResponse>>()
    fun getFollowUserLiveData(): LiveData<Resources<CommonResponse>> = followUserLiveData

    fun hitFollowUserDataApi(token: String, request: com.app.hihlo.model.follow.request.FollowRequest) {
        try {
            followUserLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    followUserLiveData.postValue(
                        Resources.success(ApiRepository().getFollowUserApi(token, request))
                    )
                } catch (ex: Exception) {
                    followUserLiveData.postValue(Resources.error(ex.localizedMessage, null))
                }
            }
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

    private val unfollowUserLiveData = SingleLiveEvent<Resources<CommonResponse>>()
    fun getUnfollowUserLiveData(): LiveData<Resources<CommonResponse>> = unfollowUserLiveData

    fun hitUnfollowUserDataApi(token: String, request: com.app.hihlo.model.follow.request.FollowRequest) {
        try {
            unfollowUserLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    unfollowUserLiveData.postValue(
                        Resources.success(ApiRepository().getUnfollowUserApi(token, request))
                    )
                } catch (ex: Exception) {
                    unfollowUserLiveData.postValue(Resources.error(ex.localizedMessage, null))
                }
            }
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }
}