package com.app.hihlo.ui.reels.view_model

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.hihlo.model.common_response.CommonResponse
import com.app.hihlo.model.add_post.request.AddPostRequest
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.utils.network_utils.Resources
import com.app.hihlo.utils.network_utils.SingleLiveEvent
import kotlinx.coroutines.launch
import java.io.File

class AddReelViewModel : ViewModel() {
    private val addReelLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getAddReelLiveData(): LiveData<Resources<CommonResponse>> {
        return addReelLiveData
    }

    /*fun hitAddReelApi(token: String, request: AddPostRequest) {

        try {
            addReelLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    addReelLiveData.postValue(
                        Resources.success(
                            ApiRepository().addReelApi(token, request)
                        )
                    )
                } catch (ex: Exception) {
                    addReelLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }*/

    fun hitAddReelApiMultipart(
        token: String,
        assetType: String,
        caption: String,
        thumbnail: File,
        mediaFiles: List<File>,
        onProgress: ((Int) -> Unit)? = null
    ) {
        addReelLiveData.postValue(Resources.loading(null))
        viewModelScope.launch {
            try {
                addReelLiveData.postValue(
                    Resources.success(
                        ApiRepository().addReelApiMultiPart(
                            token,
                            assetType,
                            caption,
                            thumbnail,
                            mediaFiles,
                            onProgress
                        )
                    )
                )
            } catch (ex: Exception) {
                val msg = if (ex is retrofit2.HttpException) {
                    ex.response()?.errorBody()?.string() ?: ex.message()
                } else ex.localizedMessage
                Log.e("Reel>>>", "Upload failed: $msg")
                addReelLiveData.postValue(Resources.error(msg, null))
                //addReelLiveData.postValue(Resources.error(ex.localizedMessage, null))
            }
        }
    }

    private val addPostLiveData = SingleLiveEvent<Resources<CommonResponse>>()

    fun getAddPostLiveData(): LiveData<Resources<CommonResponse>> {
        return addPostLiveData
    }

    fun hitAddPostApiMultipart(
        token: String,
        assetType: String,
        caption: String,
        postHeightSize: Int,
        thumbnailUrl: File,
        mediaFiles: List<File>,
        onProgress: ((Int) -> Unit)? = null
    ) {
        addPostLiveData.postValue(Resources.loading(null))
        viewModelScope.launch {
            try {
                addPostLiveData.postValue(
                    Resources.success(
                        ApiRepository().addPostApiMultiPart(
                            token,
                            assetType,
                            caption,
                            postHeightSize,
                            thumbnailUrl,
                            mediaFiles,
                            onProgress
                        )
                    )
                )
            } catch (ex: Exception) {
                addPostLiveData.postValue(Resources.error(ex.localizedMessage, null))
            }
        }
    }

    /*fun hitAddPostApi(token: String, request: AddPostRequest) {

        try {
            addPostLiveData.postValue(Resources.loading(null))
            viewModelScope.launch {
                try {
                    addPostLiveData.postValue(
                        Resources.success(
                            ApiRepository().addPostApi(token, request)
                        )
                    )
                } catch (ex: Exception) {
                    addPostLiveData.postValue(Resources.error(ex.localizedMessage, null))

                }
            }

        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }*/
}