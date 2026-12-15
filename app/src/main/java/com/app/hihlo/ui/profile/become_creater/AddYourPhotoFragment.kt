package com.app.hihlo.ui.profile.become_creater

import com.app.hihlo.utils.keepBelowStatusBar
import com.app.hihlo.utils.UiScale
import GridSpacingItemDecoration
import android.app.Activity.RESULT_OK
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAddYourPhotoBinding
import com.app.hihlo.ui.profile.adapter.ImageAdapter
import com.app.hihlo.ui.profile.model.ImageItem
import com.app.hihlo.ui.test.ui.VerifyIntroActivity
import com.yalantis.ucrop.UCrop
import java.io.File

class AddYourPhotoFragment : Fragment() {
    private lateinit var binding: FragmentAddYourPhotoBinding
    private val imageList = MutableList(4) { ImageItem() }
    private lateinit var adapter: ImageAdapter
    private var selectedPosition: Int = -1
    private val verifyIntroLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult

        val videoPath = result.data?.getStringExtra(VerifyIntroActivity.EXTRA_VIDEO_PATH)
        if (videoPath.isNullOrBlank()) {
            Toast.makeText(requireContext(), "Video capture failed. Please try again.", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        findNavController().navigate(
            R.id.captureVideoFragment,
            Bundle().apply {
                putString("videoUri", videoPath)
                putParcelableArrayList("image_list", ArrayList(imageList))
            }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {

        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = FragmentAddYourPhotoBinding.inflate(layoutInflater)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar()
        setupRecyclerView()
        initViews()
        return  binding.root
    }

    private fun initViews() {
        binding.ivBack.setOnClickListener {
            findNavController().popBackStack()
        }
        binding.btnAddPhotos.setOnClickListener {
            val allUrisPresent = imageList.all { it.imageUri != null }

            if (!allUrisPresent) {
                Toast.makeText(requireActivity(), "Please add all 4 pictures", Toast.LENGTH_SHORT).show()
            } else {
                val intent = Intent(requireContext(), VerifyIntroActivity::class.java).apply {
                    putParcelableArrayListExtra(VerifyIntroActivity.EXTRA_IMAGE_LIST, ArrayList(imageList))
                }
                verifyIntroLauncher.launch(intent)
            }
        }
    }

    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {

           /* imageList[selectedPosition].imageUri = it
            adapter.notifyDataSetChanged()*/
            imageList[selectedPosition].imageUri = it
            adapter.notifyDataSetChanged()
            checkButtonState()
         //   openCropActivity(it)
        }
    }

    private fun setupRecyclerView() {
        adapter = ImageAdapter(imageList,
            onAddImageClick = { position -> pickImageFromGallery(position) },
            onDeleteImageClick = { position -> removeImage(position) }
        )
        binding.rcvAddImage.layoutManager = GridLayoutManager(requireActivity(), 2)
        binding.rcvAddImage.adapter = adapter
        val spacingInPx = (TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 10f, resources.displayMetrics
        ) * UiScale.factor()).toInt()
        binding.rcvAddImage.addItemDecoration(GridSpacingItemDecoration(2, spacingInPx))
    }

    private fun openCropActivity(imageUri: Uri) {
        val options = UCrop.Options().apply {
            setFreeStyleCropEnabled(true)
        }
        val destinationUri = Uri.fromFile(File(requireActivity().cacheDir, "cropped_${System.currentTimeMillis()}.jpg"))
        UCrop.of(imageUri, destinationUri)
            .withOptions(options)
            .start(requireContext(), this)
    }

    private fun pickImageFromGallery(position: Int) {
        selectedPosition = position
        imagePickerLauncher.launch("image/*")
        // Launch gallery and handle result using ActivityResultLauncher
        // After result, set: imageList[position].imageUri = pickedUri; adapter.notifyDataSetChanged()
    }

    private fun removeImage(position: Int) {
        imageList.removeAt(position)
        imageList.add(ImageItem()) // Add empty slot at the end
        adapter.notifyDataSetChanged()
    }

    override fun onResume() {
        super.onResume()
        checkButtonState()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data) // Always call super
        Log.i("TAG", "onActivityResult: "+"outside")
        if (resultCode==RESULT_OK){
            when(requestCode){
                UCrop.REQUEST_CROP -> {
                    val resultUri = UCrop.getOutput(data!!)
                    imageList[selectedPosition].imageUri = resultUri
                    adapter.notifyDataSetChanged()
                    checkButtonState()
                }
            }
        }else {
            Log.w("HomeFragment", " cropping was cancelled or failed with code: $resultCode")
        }

    }

    private fun checkButtonState() {
        val allUrisPresent = imageList.all { it.imageUri != null }
        if (allUrisPresent) {
            binding.btnAddPhotos.setBackgroundColor(ContextCompat.getColor(requireContext(),R.color.theme))
        } else {
            binding.btnAddPhotos.setBackgroundColor(ContextCompat.getColor(requireContext(),R.color.disabled))
        }
    }
}