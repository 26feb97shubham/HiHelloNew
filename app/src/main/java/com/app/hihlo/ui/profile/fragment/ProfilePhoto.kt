package com.app.hihlo.ui.profile.fragment

import android.Manifest
import android.app.Activity.RESULT_OK
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import com.amazonaws.ClientConfiguration
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.R
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.yalantis.ucrop.UCrop
import java.io.File

/**
 * New profile picture: camera or gallery, crop, upload, then [onUploaded] with its address.
 * Create it with the fragment (it registers for results); the loader stays until [hideLoader].
 */
class ProfilePhoto(private val fragment: Fragment, private val onUploaded: (url: String) -> Unit) {

    private var cameraFile: File? = null

    private val gallery = fragment.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val picked = it.data?.data
        if (it.resultCode == RESULT_OK && picked != null) crop(picked)
    }

    private val camera = fragment.registerForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = cameraFile
        cameraFile = null
        if (taken && file != null && file.length() > 0L) crop(Uri.fromFile(file))
    }

    private val permission = fragment.registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) openCamera() else toast("Camera permission is needed")
    }

    private val cropper = fragment.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = it.data?.takeIf { _ -> it.resultCode == RESULT_OK }?.let(UCrop::getOutput)?.path?.let(::File)
        if (file != null && file.exists()) upload(file)
    }

    fun fromGallery() = gallery.launch(Intent(Intent.ACTION_PICK).apply { type = "image/*" })

    fun fromCamera() {
        val granted = ContextCompat.checkSelfPermission(fragment.requireContext(), Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) openCamera() else permission.launch(Manifest.permission.CAMERA)
    }

    fun hideLoader() = ProcessDialog.dismissDialog(true)

    private fun openCamera() {
        val context = fragment.requireContext()
        try {
            val folder = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(folder, "profile_camera_${System.currentTimeMillis()}.jpg")
            cameraFile = file
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.provider", file))
        } catch (_: Exception) {
            toast("Can't open the camera")
        }
    }

    private fun crop(picture: Uri) {
        val context = fragment.context ?: return
        val cropped = Uri.fromFile(File(context.cacheDir, "cropped_${System.currentTimeMillis()}.jpg"))
        cropper.launch(
            UCrop.of(picture, cropped)
                .withOptions(UCrop.Options().apply { setPhotoPage("Profile photo", R.font.roboto_regular, R.font.roboto_bold) })
                .getIntent(context)
        )
    }

    private fun upload(file: File) {
        val context = fragment.context ?: return
        val login = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload
        val key = "${System.currentTimeMillis()}"
        ProcessDialog.showDialog(context, true)
        var failed = false
        fun fail() {
            if (failed) return
            failed = true
            hideLoader()
            toast(ProfileSaver.FAILED)
        }
        try {
            val s3 = login?.S3Details
            val client = AmazonS3Client(
                BasicAWSCredentials(s3?.ACCESS_KEY ?: "", s3?.SECRET_KEY ?: ""),
                ClientConfiguration().apply {
                    connectionTimeout = 120_000
                    socketTimeout = 120_000
                    maxErrorRetry = 5
                }
            )
            val app = context.applicationContext
            TransferNetworkLossHandler.getInstance(app)
            TransferUtility.builder().context(app).s3Client(client).build()
                .upload(s3?.BUCKET_NAME ?: "", key, file)
                .setTransferListener(object : TransferListener {
                    override fun onStateChanged(id: Int, state: TransferState) {
                        when (state) {
                            TransferState.COMPLETED ->
                                if (fragment.view == null) hideLoader() else onUploaded("${login?.AWS_CDN_URL}/$key")
                            TransferState.FAILED, TransferState.CANCELED -> fail()
                            else -> Unit
                        }
                    }

                    override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) = Unit

                    override fun onError(id: Int, ex: Exception) = fail()
                })
        } catch (_: Exception) {
            fail()
        }
    }

    private fun toast(text: String) {
        fragment.context?.let { Toast.makeText(it, text, Toast.LENGTH_SHORT).show() }
    }
}
