package com.app.hihlo.ui.signUpToHome

import android.content.Intent
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.base.BaseNewFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.app.hihlo.databinding.FragmentGetStartedBinding
import com.app.hihlo.preferences.FCM_TOKEN
import com.app.hihlo.preferences.IS_LOGIN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.LOGIN_TYPE
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.signUpToHome.adapter.AccountCarouselAdapter
import com.app.hihlo.utils.AccountSessionManager
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.utils.logD
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.startScreen
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.math.abs

class GetStartedFragment :
    BaseNewFragment<FragmentGetStartedBinding, SignUpToHomeViewModel>(R.layout.fragment_get_started) {

    val mViewModel: SignUpToHomeViewModel by activityViewModels()
    private var carouselAdapter: AccountCarouselAdapter? = null
    private var snapHelper: LinearSnapHelper? = null
    private var currentSnappedPosition = 0

    // Google Sign-In
    private lateinit var googleSignInClient: GoogleSignInClient
    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore
    private val RC_SIGN_IN = 1002

    override fun onInitDataBinding(viewBinding: FragmentGetStartedBinding) {
        setupGoogleSignIn()
        observeGoogleSignUp()
        observeGoogleLoginCheck()
        setupSavedAccounts(viewBinding)

        viewBinding.btnGetStarted.setOnClickListener {
            findNavController().navigate(R.id.registrationFragment)
        }

        // Directly trigger Google OAuth — no navigation to RegistrationFragment
        viewBinding.btnGoogleGetStarted.setOnClickListener {
            signInWithGoogle()
        }

        viewBinding.tvAlreadyHaveAccount.setOnClickListener {
            findNavController().navigate(R.id.signinFragment)
        }
        viewBinding.layoutAlreadyHaveAccount.setOnClickListener {
            findNavController().navigate(R.id.signinFragment)
        }

        viewBinding.tvSignUp.setOnClickListener {
            findNavController().navigate(R.id.registrationFragment)
        }

        viewBinding.tvSwitchAccount.setOnClickListener {
            findNavController().navigate(R.id.signinFragment)
        }

        viewBinding.btnLogIn.setOnClickListener {
            val selectedAccount = carouselAdapter?.getItem(currentSnappedPosition)
                ?: AccountSessionManager.getSavedSessions(requireContext()).firstOrNull()
            if (selectedAccount != null) {
                performQuickLogin(selectedAccount)
            } else {
                findNavController().navigate(R.id.signinFragment)
            }
        }
    }

    private fun setupGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(requireActivity(), gso)
        firebaseAuth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()
    }

    private fun signInWithGoogle() {
        googleSignInClient.signOut()
        ProcessDialog.showDialog(requireActivity(), true)
        val signInIntent = googleSignInClient.signInIntent
        startActivityForResult(signInIntent, RC_SIGN_IN)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RC_SIGN_IN) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            try {
                val account = task.getResult(ApiException::class.java)
                if (account != null) {
                    firebaseAuthWithGoogle(account.idToken!!)
                } else {
                    ProcessDialog.dismissDialog(true)
                    showToast("Sign-in canceled")
                }
            } catch (e: ApiException) {
                ProcessDialog.dismissDialog(true)
                showToast("Google sign in failed")
            }
        }
    }

    private fun firebaseAuthWithGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        firebaseAuth.signInWithCredential(credential)
            .addOnCompleteListener(requireActivity()) { task ->
                if (task.isSuccessful) {
                    val name = firebaseAuth.currentUser?.displayName
                    val email = firebaseAuth.currentUser?.email
                    val socialId = firebaseAuth.currentUser?.uid
                    val photoUrl = firebaseAuth.currentUser?.photoUrl

                    val loginReq = SocialLoginRequest(
                        name = name,
                        email = email,
                        social_id = socialId,
                        social_type = "G",
                        profile_image = photoUrl.toString(),
                        deviceToken = Preferences.getStringPreference(requireContext(), FCM_TOKEN),
                        deviceType = "A"
                    )
                    
                    mViewModel.tempSocialSignUpRequest = SocialSignUpRequest(
                        name = name,
                        email = email,
                        social_id = socialId,
                        social_type = "G",
                        profile_image = photoUrl.toString(),
                        deviceToken = Preferences.getStringPreference(requireContext(), FCM_TOKEN),
                        deviceType = "A"
                    )
                    
                    mViewModel.socialLoginCheckApi(loginReq)
                } else {
                    ProcessDialog.dismissDialog(true)
                    showToast("Authentication Failed")
                }
            }
    }


    private fun observeGoogleLoginCheck() {
        mViewModel.socialLoginCheckResponse.observe(this) {
            if (it?.peekContent() != null) {
                val response = it.peekContent()
                if ((response?.error == false && response.payload != null) ||
                    com.app.hihlo.utils.AccountApi.isHeldAccount(response)) {
                    // Exists! Log them in directly to Home
                    showToast(response?.message ?: "")
                    Preferences.setStringPreference(requireContext(), IS_LOGIN, "2")
                    Preferences.setStringPreference(requireContext(), LOGIN_TYPE, "G")
                    Preferences.setCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA, response!!)
                    AccountSessionManager.saveSession(requireContext(), response!!)
                    updateUserOnFirebase(response?.payload)
                    
                    startScreen(HomeActivity())
                    requireActivity().finish()
                } else {
                    // Doesn't exist or error! Fallback to Sign Up process
                    mViewModel.tempSocialSignUpRequest?.let { req ->
                        mViewModel.socialSignUpApi(req)
                    }
                }
                mViewModel.socialLoginCheckResponse.value = null
            }
        }
    }
    
    private fun observeGoogleSignUp() {
        mViewModel.socialSignUpResponse.observe(this) {
            if (it?.peekContent() != null) {
                showToast(it.peekContent().message ?: "")
                Preferences.setStringPreference(requireContext(), IS_LOGIN, "2")
                Preferences.setStringPreference(requireContext(), LOGIN_TYPE, "G")
                Preferences.setCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA,
                    it.peekContent()
                )
                AccountSessionManager.saveSession(requireContext(), it.peekContent())
                updateUserOnFirebase(it.peekContent().payload)
                if (it.peekContent().payload?.city.isNullOrBlank()) {
                    val bundle = Bundle()
                    val userDetails = it.peekContent().payload?.toUserDetailsX()
                    bundle.putString("from", "social")
                    bundle.putParcelable("userDetail", userDetails)
                    findNavController().navigate(R.id.editProfileNewFragment, bundle)
                } else {
                    startScreen(HomeActivity())
                    requireActivity().finish()
                }
                mViewModel.socialSignUpResponse.value = null
            }
        }
    }

    private fun updateUserOnFirebase(payload: LoginPayload?) {
        val dataHashMap = hashMapOf(
            "userId" to payload?.userId,
            "name" to payload?.fullName,
            "email" to payload?.email,
            "status" to "online",
            "mobileNumber" to "",
            "device_platform" to "android",
            "fcm_token" to Preferences.getStringPreference(requireContext(), FCM_TOKEN),
            "createdAt" to com.app.hihlo.utils.ChatUtils.getUidLoggedIn(),
            "profilePicture" to ""
        )
        firestore.collection("Users").document(payload?.userId.toString()).set(dataHashMap)
            .addOnSuccessListener { logD("Firebase SignUp Success") }
            .addOnFailureListener { error -> logD("Firebase SignUp Error = $error") }
    }

    fun LoginPayload.toUserDetailsX(): UserDetailsX {
        return UserDetailsX(
            id = this.userId,
            name = if (this.name?.isNotEmpty() == true && this.name != "") this.name else this.fullName,
            username = this.username,
            email = this.email,
            phone = this.phone,
            dob = this.dob,
            city = this.city,
            country = this.country,
            about = null,
            profileImage = this.profileImage,
            profile_image = this.profileImage,
            isCreator = this.isCreator,
            role = if (this.isCreator == 1) "Creator" else "User",
            followers_count = null,
            following_count = null,
            gender = null,
            interest_name = null,
            is_verified = null,
            posts_count = null,
            blockStatus = null,
            reels_count = null,
            is_following = null,
            is_seen = null,
            user_live_status = null,
            creatorStatus = null,
            isStoryUploaded = null,
            is_story_uploaded = null,
            story = null,
            myStory = null,
            notificationSettings = null
        )
    }

    override fun onResume() {
        super.onResume()
        if (Preferences.getStringPreference(requireContext(), IS_LOGIN) == "2") {
            val intent = Intent(requireContext(), HomeActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
            startActivity(intent)
            requireActivity().finish()
            return
        }
        setupSavedAccounts(getViewDataBinding())
    }

    private fun setupSavedAccounts(binding: FragmentGetStartedBinding) {
        val savedAccounts = AccountSessionManager.getSavedSessions(requireContext())

        if (savedAccounts.isNotEmpty()) {
            binding.layoutAccountSwitcher.visibility = View.VISIBLE
            binding.layoutDefaultGetStarted.visibility = View.GONE

            val rv = binding.vpAccountCarousel as RecyclerView
            val lm = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            rv.layoutManager = lm

            carouselAdapter = AccountCarouselAdapter(
                accountList = AccountSessionManager.getSavedSessions(requireContext()),
                onItemClick = { account -> performQuickLogin(account) },
                onRemoveClick = { account, _ ->
                    val dialog = android.app.Dialog(requireContext())
                    val dialogView = layoutInflater.inflate(R.layout.dialog_remove_account_snapchat, null)
                    dialog.setContentView(dialogView)
                    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
                    dialog.window?.setLayout(
                        (resources.displayMetrics.widthPixels * 0.88).toInt(),
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    )

                    dialogView.findViewById<android.view.View>(R.id.btnYes).setOnClickListener {
                        dialog.dismiss()
                        AccountSessionManager.removeSession(requireContext(), account.payload?.userId)
                        val updatedList = AccountSessionManager.getSavedSessions(requireContext())
                        if (updatedList.isEmpty()) {
                            binding.layoutAccountSwitcher.visibility = android.view.View.GONE
                            binding.layoutDefaultGetStarted.visibility = android.view.View.VISIBLE
                        } else {
                            carouselAdapter?.updateList(updatedList)
                            binding.dotsIndicator.visibility = if (updatedList.size > 1) android.view.View.VISIBLE else android.view.View.GONE
                        }
                    }

                    dialogView.findViewById<android.view.View>(R.id.btnCancel).setOnClickListener {
                        dialog.dismiss()
                    }

                    dialog.show()
                }
            )
            rv.adapter = carouselAdapter

            if (snapHelper == null) {
                snapHelper = LinearSnapHelper()
                snapHelper!!.attachToRecyclerView(rv)
            }

            binding.dotsIndicator.attachToRecyclerView(rv)
            binding.dotsIndicator.visibility = if (savedAccounts.size > 1) View.VISIBLE else View.GONE

            // Apply peek transform after first layout
            rv.post { applyPeekTransform(rv) }

            // Apply the grayscale+scale peek effect on every scroll frame
            rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    applyPeekTransform(recyclerView)
                }

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        val snap = snapHelper!!.findSnapView(lm) ?: return
                        currentSnappedPosition = lm.getPosition(snap)
                    }
                }
            })

        } else {
            binding.layoutAccountSwitcher.visibility = View.GONE
            binding.layoutDefaultGetStarted.visibility = View.VISIBLE
        }
    }

    /**
     * For each visible child of the RecyclerView:
     *  - Measure its distance from the center
     *  - Scale it down proportionally (1.0 at center, MIN_SCALE at edges)
     *  - Desaturate + dim it proportionally
     */
    private fun applyPeekTransform(rv: RecyclerView) {
        val rvCenter = rv.paddingStart + (rv.width - rv.paddingStart - rv.paddingEnd) / 2f
        val cardWidth = (rv.width - rv.paddingStart - rv.paddingEnd).toFloat().coerceAtLeast(1f)
        val MIN_SCALE = 0.82f
        val MIN_ALPHA = 0.55f

        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i) ?: continue
            val childCenter = child.left + child.width / 2f
            val distFromCenter = abs(rvCenter - childCenter)
            val fraction = (distFromCenter / cardWidth).coerceIn(0f, 1f)

            val scale = MIN_SCALE + (1f - MIN_SCALE) * (1f - fraction)
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = MIN_ALPHA + (1f - MIN_ALPHA) * (1f - fraction)

            if (fraction < 0.02f) {
                child.setLayerType(View.LAYER_TYPE_NONE, null)
            } else {
                val cm = ColorMatrix()
                cm.setSaturation(1f - fraction)
                val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
                child.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
            }
        }
    }

    private fun performQuickLogin(account: LoginResponse) {
        AccountSessionManager.activateSession(requireContext(), account)
        val intent = Intent(requireContext(), HomeActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
        startActivity(intent)
        requireActivity().finish()
    }

    override fun getViewModel(): SignUpToHomeViewModel {
        return mViewModel
    }
}