package com.app.hihlo.ui.HomeNew.adapter

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.widget.ImageView
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterStoriesRecyclerBinding
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.upload.BackgroundUploadManager
import com.bumptech.glide.Glide

class StatusAdapter(
    private val list: MutableList<StoryUser>,
    private val getSelectedTheStory: (
        type: Int,
        item: StoryUser,
        position: Int,
        view: View
    ) -> Unit
) : RecyclerView.Adapter<StatusAdapter.ViewHolder>() {

    inner class ViewHolder(val binding: AdapterStoriesRecyclerBinding) :
        RecyclerView.ViewHolder(binding.root)

    /** Background convert / upload shown on "My Story"; null = nothing running. */
    private var uploadState: BackgroundUploadManager.State.Active? = null

    fun setUploadState(state: BackgroundUploadManager.State.Active?) {
        if (uploadState == state) return
        uploadState = state
        if (list.isNotEmpty()) {
            notifyItemChanged(0, PAYLOAD_UPLOAD_PROGRESS)
        }
    }

    /**
     * While converting / uploading: DP blurred, percentage in the middle,
     * ring filling, "+" hidden and the pill says "Converting..." or
     * "Uploading...". Back to normal when nothing is running.
     */
    private fun bindUploadState(holder: ViewHolder) {
        val b = holder.binding
        val state = uploadState
        if (state != null) {
            val percent = state.percent.coerceIn(0, 100)
            b.plusBottomRight.isVisible = false
            b.myStoryUploadProgress.isVisible = true
            b.myStoryUploadProgress.setProgressCompat(percent, true)
            b.tvMyStoryUploadPercent.isVisible = true
            b.tvMyStoryUploadPercent.text = "$percent%"
            b.tvUploadLabel.text =
                if (state.phase == BackgroundUploadManager.Phase.CONVERTING) "Converting..." else "Uploading..."
            b.ivUploadIcon.isVisible = false
            setDpBlurred(b.myStoryImageView, true)
        } else {
            b.plusBottomRight.isVisible = true
            b.myStoryUploadProgress.isVisible = false
            b.tvMyStoryUploadPercent.isVisible = false
            b.tvUploadLabel.text = "Upload"
            b.ivUploadIcon.isVisible = true
            setDpBlurred(b.myStoryImageView, false)
        }
    }

    private fun setDpBlurred(view: ImageView, blurred: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setRenderEffect(
                if (blurred) RenderEffect.createBlurEffect(12f, 12f, Shader.TileMode.CLAMP) else null
            )
        }
        // Darken too, so the white percentage stays readable (and as the
        // fallback on Android 10-11, which have no blur).
        if (blurred) {
            view.setColorFilter(0x66000000, PorterDuff.Mode.SRC_ATOP)
        } else {
            view.clearColorFilter()
        }
    }

    override fun onBindViewHolder(
        holder: ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (position == 0 && payloads.contains(PAYLOAD_UPLOAD_PROGRESS)) {
            bindUploadState(holder)
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {

        val binding = AdapterStoriesRecyclerBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )

        return ViewHolder(binding)
    }

    override fun getItemCount(): Int = list.size

    @SuppressLint("UseCompatLoadingForDrawables")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {

        val item = list[position]

        // =========================================================
        // MY STORY
        // =========================================================
        if (position == 0) {

            holder.binding.uploadLayout.isVisible = true
            bindUploadState(holder)

            holder.binding.otherStoryCardview.isVisible = false

            holder.binding.myStoryGradient.isVisible = true

            holder.binding.name.visibility = View.INVISIBLE

            Glide.with(holder.binding.root.context)
                .load(item.userDetail.profile_image)
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder)
                .into(holder.binding.myStoryImageView)

            // MY STORY BORDER
            holder.binding.myStoryGradient.background =
                if (item.isStoriesUploaded) {

                    holder.binding.root.resources.getDrawable(
                        R.drawable.story_gradient_border,
                        null
                    )

                } else {

                    holder.binding.root.resources.getDrawable(
                        R.color.transparent,
                        null
                    )
                }

        }

        // =========================================================
        // OTHER USER STORIES
        // =========================================================
        else {

            holder.binding.plusBottomRight.isVisible = false
            holder.binding.uploadLayout.isVisible = false
            holder.binding.myStoryUploadProgress.isVisible = false
            holder.binding.tvMyStoryUploadPercent.isVisible = false

            holder.binding.otherStoryCardview.isVisible = true

            holder.binding.myStoryGradient.isVisible = false

            holder.binding.name.visibility = View.VISIBLE
            holder.binding.name.text = item.userDetail.name

            Glide.with(holder.binding.root.context)
                .load(item.userDetail.profile_image)
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder)
                .into(holder.binding.otherStoryImageview)

            // =====================================================
            // STORY SEEN CHECK
            // =====================================================

            // TRUE = ALL STORIES SEEN
            // FALSE = AT LEAST ONE STORY UNSEEN

            val isAllStoriesSeen =
                item.stories.all { story ->
                    story.is_seen == 1
                }

            Log.e(
                "IS_SEEN",
                "User: ${item.userDetail.name} | ALL_SEEN = $isAllStoriesSeen"
            )

            // =====================================================
            // BORDER SET
            // =====================================================

            holder.binding.otherStoryCardview.background =
                if (isAllStoriesSeen) {

                    // ALL STORIES SEEN -> GRAY BORDER
                    holder.binding.root.resources.getDrawable(
                        R.drawable.story_gray_border,
                        null
                    )

                } else {

                    // ANY STORY UNSEEN -> GRADIENT BORDER
                    holder.binding.root.resources.getDrawable(
                        R.drawable.story_gradient_border,
                        null
                    )
                }
        }

        // =========================================================
        // STORY CLICK
        // =========================================================
        holder.itemView.setOnClickListener {
            if (position == 0) {
                if (item.isStoriesUploaded) {
                    getSelectedTheStory(
                        2,
                        item,
                        position,
                        holder.binding.root
                    )
                }
            } else {
                getSelectedTheStory(
                    2,
                    item,
                    position,
                    holder.binding.root
                )
            }
        }

        // =========================================================
        // PLUS BUTTON CLICK
        // =========================================================
        holder.binding.plusBottomRight.setOnClickListener {
            getSelectedTheStory(
                3,
                item,
                position,
                holder.binding.root
            )
        }

        // =========================================================
        // NAME CLICK
        // =========================================================
        holder.binding.name.setOnClickListener {
            getSelectedTheStory(
                3,
                item,
                position,
                holder.binding.root
            )
        }

        // =========================================================
        // UPLOAD LAYOUT CLICK
        // =========================================================
        holder.binding.uploadLayout.setOnClickListener {
            if (position == 0 && uploadState != null) return@setOnClickListener
            getSelectedTheStory(
                3,
                item,
                position,
                holder.binding.uploadLayout
            )
        }
    }

    // =============================================================
    // UPDATE STORIES
    // =============================================================
    @SuppressLint("NotifyDataSetChanged")
    fun updateStories(storiesList: List<StoryUser>) {

        Log.e(
            "STATUS_ADAPTER",
            "updateStories size = ${storiesList.size}"
        )

        list.clear()
        list.addAll(storiesList)

        notifyDataSetChanged()
    }

    companion object {
        private const val PAYLOAD_UPLOAD_PROGRESS = "upload_progress"
    }
}
