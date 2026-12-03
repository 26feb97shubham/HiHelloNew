package com.app.hihlo.ui.test.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatImageView
import com.app.hihlo.R
import com.app.hihlo.ui.profile.model.ImageItem
import com.bumptech.glide.Glide

class VerifyIntroActivity : AppCompatActivity() {
    private val instructionsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK || result.data?.getBooleanExtra(EXTRA_CANCEL_VERIFICATION, false) == true) {
            setResult(result.resultCode, result.data)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_verify_intro)

        val closeButton = findViewById<AppCompatImageView>(R.id.ivBack)
//        val title = findViewById<android.widget.TextView>(R.id.tvTitle)
//        applyVerifyFlowStatusBarInsets(findViewById(android.R.id.content), title, closeButton)

//        val learnMoreButton = findViewById<Button>(R.id.btnLearnMore)

//        applyVerifyFlowSystemBarInsets(
//            content = findViewById(android.R.id.content),
//            topViews = listOf(closeButton),
//            bottomViews = listOf(learnMoreButton)
//        )

        applyVerifyFlowSystemBarInsets(findViewById(R.id.verifyIntroRoot))

        val verificationGif = findViewById<ImageView>(R.id.ivVerificationGif)

        Glide.with(this)
            .asGif()
            .load(R.drawable.face_verification)
            .into(verificationGif)

        closeButton.setOnClickListener { finish() }

        findViewById<AppCompatButton>(R.id.btnStart).setOnClickListener {
            VerifyInfoBottomSheet.newInstance().show(supportFragmentManager, VerifyInfoBottomSheet.TAG)
        }
        findViewById<AppCompatButton>(R.id.btnLearnMore).setOnClickListener {
            VerifyInfoBottomSheet.newInstance().show(supportFragmentManager, VerifyInfoBottomSheet.TAG)
        }
    }

    fun goToInstructions() {
        val images = intent.getParcelableArrayListExtra<ImageItem>(EXTRA_IMAGE_LIST)
        instructionsLauncher.launch(
            Intent(this, VerifyInstructionsActivity::class.java).apply {
                putParcelableArrayListExtra(EXTRA_IMAGE_LIST, images)
            }
        )
    }

    companion object {
        const val EXTRA_IMAGE_LIST = "image_list"
        const val EXTRA_VIDEO_PATH = "video_path"
        const val EXTRA_CANCEL_VERIFICATION = "cancel_verification"
    }
}
