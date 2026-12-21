package com.app.hihlo.ui.signUpToHome

import android.util.Log
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.app.hihlo.Global
import com.app.hihlo.R
import com.app.hihlo.base.BaseViewModel
import com.app.hihlo.model.city_list.response.CityListResponse
import com.app.hihlo.model.gender_list.GenderListResponse
import com.app.hihlo.model.interest_list.response.InterestListResponse
import com.app.hihlo.ui.signUpToHome.SignUpRequest
import com.app.hihlo.utils.AppValidator
import com.app.hihlo.utils.LiveDataEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SignUpToHomeViewModel : BaseViewModel() {

    companion object {
        const val TAG = "SignUpToHomeViewModel"
    }

    val mDeviceTokenLiveData = MutableLiveData<String>()
    val mEmailIdLiveData = MutableLiveData<String>()
    val mPasswordLiveData = MutableLiveData<String>()
    val mTermsCheckedLiveData = MutableLiveData<Boolean>(true)
    val mNameLiveData = MutableLiveData<String>()
    val mUserNameLiveData = MutableLiveData<String>()
    val mMobileNumberLiveData = MutableLiveData<String>()
    val mConfirmPasswordLiveData = MutableLiveData<String>()
    val mOtpLiveData = MutableLiveData<String>()
    val mPurposeLiveData = MutableLiveData<String>()
    val resendOtpText = MutableLiveData<String>()
    val mSearchLiveData = MutableLiveData<String>()


    val checkUserNameResponse = MutableLiveData<LiveDataEvent<CheckUserNameResponse>>()
    val socialSignUpResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()
    val sendEmailOtpResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()
    val verifyEmailOtpResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()
    val interestListResponse = MutableLiveData<LiveDataEvent<InterestListResponse>>()
    val genderListResponse = MutableLiveData<LiveDataEvent<GenderListResponse>>()
    val cityListResponse = MutableLiveData<LiveDataEvent<CityListResponse>>()
    val loginResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()
    val socialLoginResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()
    val forgotPasswordResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()
    val resetPasswordResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()


    val registerUserResponse = MutableLiveData<LiveDataEvent<LoginResponse>>()

    /** usernameAvailable for [username] (1 = free, 2/3 = taken), null if the call failed. */
    suspend fun usernameAvailable(username: String): Int? = try {
        withContext(Dispatchers.IO) {
            apiService.checkUsernameApi(checkUserNameRequest = CheckUserNameRequest(username = username))
        }.payload.usernameAvailable
    } catch (e: Exception) {
        null
    }

    fun checkUsernameApi() {
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.checkUsernameApi(
                        checkUserNameRequest = CheckUserNameRequest(
                            username = mUserNameLiveData.value ?: ""
                        )
                    )
                }
                checkUserNameResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                onError(e)
            }
        }
    }

    fun sendSignUpEmailApi() {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.sendMailOtpApi(
                        sendEmailOtpRequest = SendEmailOtpRequest(
                            email = mEmailIdLiveData.value ?: "",
                            username = mUserNameLiveData.value ?: "",
                            purpose = "signup",
                        )
                    )
                }
                showLoading(false)
                sendEmailOtpResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                onError(e)
            } finally {
                showLoading(false)
            }
        }
    }

    
    val socialLoginCheckResponse = androidx.lifecycle.MutableLiveData<com.app.hihlo.utils.LiveDataEvent<com.app.hihlo.ui.signUpToHome.LoginResponse?>>()
    var tempSocialSignUpRequest: SocialSignUpRequest? = null

    fun socialLoginCheckApi(socialLoginRequest: SocialLoginRequest) {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    apiService.socialLoginApi(socialLoginRequest)
                }
                showLoading(false)
                socialLoginCheckResponse.postValue(com.app.hihlo.utils.LiveDataEvent(response))
            } catch (e: Exception) {
                showLoading(false)
                // Deactivated / delete-pending account: the server may refuse but still send the
                // token; then log in (Reactivate / Restore screen) instead of trying sign-up.
                val held = com.app.hihlo.utils.AccountApi.heldLoginFromError(e)
                socialLoginCheckResponse.postValue(com.app.hihlo.utils.LiveDataEvent(
                    held ?: com.app.hihlo.ui.signUpToHome.LoginResponse(error = true, message = e.message)))
            }
        }
    }

    fun socialSignUpApi(socialSignUpRequest: SocialSignUpRequest) {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.socialSignUpApi(
                        socialSignUpRequest = socialSignUpRequest
                    )
                }
                showLoading(false)
                socialSignUpResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                onError(e)
            } finally {
                showLoading(false)
            }
        }
    }

    fun sendEmailApi(purpose: String) {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.sendMailOtpApi(
                        sendEmailOtpRequest = SendEmailOtpRequest(
                            email = mEmailIdLiveData.value ?: "",
                            username = mUserNameLiveData.value ?: "",
                            purpose = purpose
                        )
                    )
                }
                showLoading(false)
                sendEmailOtpResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                onError(e)
            } finally {
                showLoading(false)
            }
        }
    }

    fun verifyEmailOtpApi() {
        if (isValidOtp()) {
            showLoading(true)
            viewModelScope.launch {
                try {
                    val response = withContext(Dispatchers.IO) {
                        apiService.verifyEmailOtpApi(
                            verifyEmailOtpRequest = VerifyEmailOtpRequest(
                                email = mEmailIdLiveData.value ?: "",
                                otp = mOtpLiveData.value ?: "",
                                purpose = mPurposeLiveData.value ?: "signup",
                            )
                        )
                    }
                    showLoading(false)
                    verifyEmailOtpResponse.postValue(LiveDataEvent(response))
                } catch (e: Exception) {
                    onError(e)
                } finally {
                    showLoading(false)
                }
            }
        }
    }

    private fun isValidOtp(): Boolean {
        if (mEmailIdLiveData.value.isNullOrEmpty()) {
            showToast(Global.baseActivity.getString(R.string.please_enter_email_id))
            return false
        }

        if (!AppValidator.isValidEmail(mEmailIdLiveData.value!!)) {
            showToast(Global.baseActivity.getString(R.string.please_enter_valid_email_id))
            return false
        }
        if ((mOtpLiveData.value?.length ?: 0) != 4) {
            showToast("Please enter the 4-digit OTP")
            return false
        }
        /*if (mPasswordLiveData.value.isNullOrEmpty()) {
            showToast(Global.baseActivity.getString(R.string.please_enter_password))
            return false
        }*/
        return true
    }

    fun getInterestListApi() {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.getInterestListApi()
                }
                showLoading(false)
                interestListResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                onError(e)
            } finally {
                showLoading(false)
            }
        }
    }

    fun getGenderListApi() {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.getGenderListApi()
                }
                showLoading(false)
                genderListResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                onError(e)
            } finally {
                showLoading(false)
            }
        }
    }

    private var cityListJob: kotlinx.coroutines.Job? = null

    fun getCityListApi(page: Int, isLoading: Boolean) {
        cityListJob?.cancel()
        showLoading(isLoading)
        cityListJob = viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.getCityListApi(
                        search = mSearchLiveData.value ?: "",
                        page = page
                    )
                }
                showLoading(false)
                cityListResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    onError(e)
                }
            } finally {
                showLoading(false)
            }
        }
    }

    fun registerUserApi(signUpRequest: SignUpRequest) {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.registerUserApi(
                        signUpRequest = SignUpRequest(
                            name = signUpRequest.name ?: "",
                            username = signUpRequest.username ?: "",
                            email = signUpRequest.email ?: "",
                            phoneNumber = signUpRequest.phoneNumber ?: "",
                            gender_id = signUpRequest.gender_id ?: "",
                            dob = signUpRequest.dob ?: "",
                            password = signUpRequest.password ?: "",
                            deviceType = signUpRequest.deviceType ?: "",
                            deviceToken = signUpRequest.deviceToken ?: "",
                            confirmPassword = signUpRequest.password ?: "",
                            city = signUpRequest.city ?: "",
                            interest_id = signUpRequest.interest_id ?: ""
                        )
                    )
                }
                showLoading(false)
                registerUserResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                Log.e("SIGNUP_API_DEBUG", "Registration API failed")
                Log.e("SIGNUP_API_DEBUG", "Exception type: ${e.javaClass.name}")
                Log.e("SIGNUP_API_DEBUG", "Error message: ${e.message}", e)
                onError(e)
            } finally {
                showLoading(false)
            }
        }
    }

    fun loginApi() {
        if (isValidLogin()) {
            showLoading(true)
            val input = mEmailIdLiveData.value?.trim() ?: ""
            // Detect if input is an email or a user ID / username
            val isEmail = android.util.Patterns.EMAIL_ADDRESS.matcher(input).matches()
            viewModelScope.launch {
                try {
                    val response = withContext(Dispatchers.IO) {
                        apiService.loginApi(
                            loginRequest = LoginRequest(
                                email = if (isEmail) input else null,
                                username = if (!isEmail) input else null,
                                password = mPasswordLiveData.value ?: "",
                                deviceToken = mDeviceTokenLiveData.value ?: "",
                                deviceType = "A",
                            )
                        )
                    }
                    showLoading(false)
                    loginResponse.postValue(LiveDataEvent(response))
                } catch (e: Exception) {
                    // Deactivated / delete-pending account refused with a token: still log in so
                    // the Reactivate / Restore screen opens (Ajay 2026-12-21).
                    val held = com.app.hihlo.utils.AccountApi.heldLoginFromError(e)
                    if (held != null) loginResponse.postValue(LiveDataEvent(held)) else onError(e)
                } finally {
                    showLoading(false)
                }
            }
        }
    }

    private fun isValidLogin(): Boolean {
        val input = mEmailIdLiveData.value?.trim() ?: ""
        if (input.isEmpty()) {
            showToast("Please enter your Email or User ID")
            return false
        }

        // Only validate email format if the input contains '@' (i.e. it looks like an email)
        if (input.contains("@") && !android.util.Patterns.EMAIL_ADDRESS.matcher(input).matches()) {
            showToast("Please enter a valid email address")
            return false
        }

        if (mPasswordLiveData.value.isNullOrEmpty()) {
            showToast(Global.baseActivity.getString(R.string.please_enter_password))
            return false
        }

        if (mTermsCheckedLiveData.value == false){
            showToast("Please accept terms & conditions and Policy")
            return false
        }
        return true
    }

    fun socialLoginApi(socialLoginRequest: SocialLoginRequest) {
        showLoading(true)
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    apiService.socialLoginApi(
                        socialLoginRequest = socialLoginRequest
                    )
                }
                showLoading(false)
                loginResponse.postValue(LiveDataEvent(response))
            } catch (e: Exception) {
                val held = com.app.hihlo.utils.AccountApi.heldLoginFromError(e)
                if (held != null) loginResponse.postValue(LiveDataEvent(held)) else onError(e)
            } finally {
                showLoading(false)
            }
        }
    }

    fun forgotPasswordApi() {
        if (isValidForgotPassword()) {
            showLoading(true)
            viewModelScope.launch {
                try {
                    val response = withContext(Dispatchers.IO) {
                        apiService.sendMailOtpApi(
                            sendEmailOtpRequest = SendEmailOtpRequest(
                                email = mEmailIdLiveData.value ?: "",
                                username = null,
                                purpose = "forgot_password",
                            )
                        )
                    }
                    showLoading(false)
                    forgotPasswordResponse.postValue(LiveDataEvent(response))
                } catch (e: Exception) {
                    onError(e)
                } finally {
                    showLoading(false)
                }
            }
        }
    }

    private fun isValidForgotPassword(): Boolean {
        if (mEmailIdLiveData.value.isNullOrEmpty()) {
            showToast(Global.baseActivity.getString(R.string.please_enter_email_id))
            return false
        }

        if (!AppValidator.isValidEmail(mEmailIdLiveData.value!!)) {
            showToast(Global.baseActivity.getString(R.string.please_enter_valid_email_id))
            return false
        }
        return true
    }

    fun resetPasswordApi() {
        if (isValidResetPassword()) {
            showLoading(true)
            viewModelScope.launch {
                try {
                    val response = withContext(Dispatchers.IO) {
                        apiService.resetPasswordApi(
                            resetPasswordRequest = ResetPasswordRequest(
                                email = mEmailIdLiveData.value ?: "",
                                newPassword = mPasswordLiveData.value ?: "",
                                confirmPassword = mConfirmPasswordLiveData.value ?: ""
                            )
                        )
                    }
                    showLoading(false)
                    resetPasswordResponse.postValue(LiveDataEvent(response))
                } catch (e: Exception) {
                    onError(e)
                } finally {
                    showLoading(false)
                }
            }
        }
    }

    private fun isValidResetPassword(): Boolean {
        if (mPasswordLiveData.value.isNullOrEmpty()) {
            showToast("Please enter new password")
            return false
        }

        if (!AppValidator.isValidPassword(mPasswordLiveData.value!!)) {
            showToast("Please enter valid password")
            return false
        }
        if (mConfirmPasswordLiveData.value.isNullOrEmpty()) {
            showToast("Please enter new confirm password")
            return false
        }

        if (mPasswordLiveData.value != mConfirmPasswordLiveData.value) {
            showToast("New Password and new confirm password not matched")
            return false
        }
        return true
    }


    private fun isValidSignUp(): Boolean {
        if (mNameLiveData.value.isNullOrEmpty()) {
            showToast(Global.baseActivity.getString(R.string.please_enter_your_name))
            return false
        }

        if (!AppValidator.isValidName(mNameLiveData.value!!)) {
            showToast("lease enter a valid user name")
            return false
        }

        if (mUserNameLiveData.value.isNullOrEmpty()) {
            showToast("Please enter your user name")
            return false
        }

        if (mEmailIdLiveData.value.isNullOrEmpty()) {
            showToast(Global.baseActivity.getString(R.string.please_enter_email_id))
            return false
        }

        if (!AppValidator.isValidEmail(mEmailIdLiveData.value!!)) {
            showToast(Global.baseActivity.getString(R.string.please_enter_valid_email_id))
            return false
        }

        if (mMobileNumberLiveData.value.isNullOrEmpty()) {
            showToast("Please your phone number")
            return false
        }

        if (!AppValidator.isValidMobileNumber(mMobileNumberLiveData.value!!)) {
            showToast("Please your valid phone number")
            return false
        }

        if (mPasswordLiveData.value.isNullOrEmpty()) {
            showToast(Global.baseActivity.getString(R.string.please_enter_password))
            return false
        }

        if (!AppValidator.isValidPassword(mPasswordLiveData.value!!)) {
            showToast("Please your valid password")
            return false
        }
        if (mConfirmPasswordLiveData.value.isNullOrEmpty()) {
            showToast("Please enter confirm password")
            return false
        }

        if (mPasswordLiveData.value != mConfirmPasswordLiveData.value) {
            showToast("Password and confirm password not matched")
            return false
        }
        return true
    }
}