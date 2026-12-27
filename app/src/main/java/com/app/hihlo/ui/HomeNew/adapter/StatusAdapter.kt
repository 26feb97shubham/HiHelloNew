package com.app.hihlo.ui.HomeNew.adapter

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import android.widget.ImageView
import android.util.Log
import android.util.TypedValue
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

    /** Show the full, glowing ring for a moment after a successful upload. */
    private var completedFlash = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val endFlash = Runnable {
        completedFlash = false
        if (list.isNotEmpty()) notifyItemChanged(0, PAYLOAD_UPLOAD_PROGRESS)
    }

    fun setUploadState(state: BackgroundUploadManager.State.Active?) {
        if (uploadState == state) return
        uploadState = state
        if (state != null) {
            completedFlash = false
            mainHandler.removeCallbacks(endFlash)
        }
        if (list.isNotEmpty()) {
            notifyItemChanged(0, PAYLOAD_UPLOAD_PROGRESS)
        }
    }

    /** Called when an upload has just succeeded (before the state goes idle). */
    fun showUploadCompleted() {
        completedFlash = true
        mainHandler.removeCallbacks(endFlash)
        mainHandler.postDelayed(endFlash, 900)
        if (list.isNotEmpty()) notifyItemChanged(0, PAYLOAD_UPLOAD_PROGRESS)
    }

    private fun labelFor(state: BackgroundUploadManager.State.Active): String =
        if (state.phase == BackgroundUploadManager.Phase.CONVERTING) "Converting" else "Uploading"

    /**
     * Idle: photo, "+" (only when there is no own story yet, like Instagram) and the
     * normal "Upload" pill.
     * Running: photo dimmed with a purple tint, percentage in the middle, gradient
     * ring filling, "+" hidden. The pill keeps its exact idle width and shows
     * "Uploading" / "Converting" with a small progress ring in place of the upload
     * icon, so the stories row never shifts while the text changes.
     * Just finished: full glowing ring at 100% for a moment.
     */
    private fun bindUploadState(holder: ViewHolder) {
        val b = holder.binding
        val state = uploadState
        val hasOwnStory = list.firstOrNull()?.isStoriesUploaded == true
        when {
            state != null -> {
                val percent = state.percent.coerceIn(0, 100)
                b.plusBottomRight.isVisible = false
                b.myStoryUploadProgress.isVisible = true
                b.myStoryUploadProgress.glowing = false
                b.myStoryUploadProgress.setProgress(percent)
                b.tvMyStoryUploadPercent.isVisible = true
                b.tvMyStoryUploadPercent.text = "$percent%"
                showPillProgress(b, labelFor(state), percent, glowing = false)
                setDpTinted(b.myStoryImageView, true)
            }
            completedFlash -> {
                b.plusBottomRight.isVisible = false
                b.myStoryUploadProgress.isVisible = true
                b.myStoryUploadProgress.setProgress(100)
                b.myStoryUploadProgress.glowing = true
                b.tvMyStoryUploadPercent.isVisible = true
                b.tvMyStoryUploadPercent.text = "100%"
                showPillProgress(b, "Uploaded", 100, glowing = true)
                setDpTinted(b.myStoryImageView, true)
            }
            else -> {
                b.plusBottomRight.isVisible = !hasOwnStory
                b.myStoryUploadProgress.isVisible = false
                b.myStoryUploadProgress.glowing = false
                b.myStoryUploadProgress.setProgress(0, animate = false)
                b.tvMyStoryUploadPercent.isVisible = false
                showPillIdle(b)
                setDpTinted(b.myStoryImageView, false)
            }
        }
    }

    /** The normal "Upload" pill, exactly as designed (wrap_content, 14sp, upload icon). */
    private fun showPillIdle(b: AdapterStoriesRecyclerBinding) {
        b.tvUploadLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, PILL_TEXT_SP)
        b.tvUploadLabel.text = "Upload"
        b.ivUploadIcon.isVisible = true
        b.uploadPillRing.isVisible = false
        b.uploadPillRing.glowing = false
        b.uploadPillRing.setProgress(0, animate = false)
        val lp = b.uploadLayout.layoutParams
        if (lp.width != ViewGroup.LayoutParams.WRAP_CONTENT ||
            lp.height != ViewGroup.LayoutParams.WRAP_CONTENT
        ) {
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            b.uploadLayout.layoutParams = lp
        }
    }

    /**
     * Status inside the pill without ever changing its size: the width is locked to
     * the idle "Upload" pill's width, the ring takes the icon's place (same size) and
     * the text size is picked once so the LONGEST word fits, so "Uploading" and
     * "Converting" use the same size and nothing moves when the phase changes.
     */
    private fun showPillProgress(
        b: AdapterStoriesRecyclerBinding,
        label: String,
        percent: Int,
        glowing: Boolean
    ) {
        val pillWidth = idlePillWidth(b)
        val lp = b.uploadLayout.layoutParams
        if (lp.width != pillWidth || lp.height != cachedIdleHeight) {
            // Lock BOTH sides: a smaller status text must not make the pill thinner.
            lp.width = pillWidth
            lp.height = cachedIdleHeight
            b.uploadLayout.layoutParams = lp
        }
        val ringLp = b.uploadPillRing.layoutParams as ViewGroup.MarginLayoutParams
        val labelLp = b.tvUploadLabel.layoutParams as ViewGroup.MarginLayoutParams
        val available = pillWidth - b.uploadLayout.paddingStart - b.uploadLayout.paddingEnd -
            labelLp.marginStart - labelLp.marginEnd -
            ringLp.width - ringLp.marginStart - ringLp.marginEnd
        b.tvUploadLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, fittingTextPx(b.tvUploadLabel, available))
        b.tvUploadLabel.text = label
        b.ivUploadIcon.isVisible = false
        b.uploadPillRing.isVisible = true
        // Own story can be on screen twice (feed row and StoriesPanel): style each ring once.
        if (b.uploadPillRing.tag != RING_STROKE_DP) {
            b.uploadPillRing.setStrokeWidthDp(RING_STROKE_DP)
            b.uploadPillRing.tag = RING_STROKE_DP
        }
        b.uploadPillRing.glowing = glowing
        b.uploadPillRing.setProgress(percent)
    }

    private var cachedIdleWidth = 0
    private var cachedIdleHeight = ViewGroup.LayoutParams.WRAP_CONTENT

    /** Width of the pill showing "Upload" + icon at 14sp (measured, never guessed). */
    private fun idlePillWidth(b: AdapterStoriesRecyclerBinding): Int {
        if (cachedIdleWidth > 0) return cachedIdleWidth
        val oldText = b.tvUploadLabel.text
        val oldSize = b.tvUploadLabel.textSize
        val iconWasVisible = b.ivUploadIcon.isVisible
        val ringWasVisible = b.uploadPillRing.isVisible
        val lp = b.uploadLayout.layoutParams
        val oldWidth = lp.width
        val oldHeight = lp.height
        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        b.tvUploadLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, PILL_TEXT_SP)
        b.tvUploadLabel.text = "Upload"
        b.ivUploadIcon.isVisible = true
        b.uploadPillRing.isVisible = false
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        b.uploadLayout.measure(unspecified, unspecified)
        cachedIdleWidth = b.uploadLayout.measuredWidth
        cachedIdleHeight = b.uploadLayout.measuredHeight
        lp.width = oldWidth
        lp.height = oldHeight
        b.tvUploadLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, oldSize)
        b.tvUploadLabel.text = oldText
        b.ivUploadIcon.isVisible = iconWasVisible
        b.uploadPillRing.isVisible = ringWasVisible
        return cachedIdleWidth
    }

    /** Largest text size (<= 14sp, >= 8sp) at which every status word fits [availablePx]. */
    private fun fittingTextPx(label: TextView, availablePx: Int): Float {
        val metrics = label.resources.displayMetrics
        var px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, PILL_TEXT_SP, metrics)
        val minPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8f, metrics)
        val paint = Paint(label.paint)
        while (px > minPx) {
            paint.textSize = px
            val widest = STATUS_WORDS.maxOf { paint.measureText(it) }
            if (widest <= availablePx) break
            px -= 0.5f
        }
        return px.coerceAtLeast(minPx)
    }

    private fun setDpTinted(view: ImageView, tinted: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // No blur any more: the design keeps the photo sharp, only dimmed.
            view.setRenderEffect(null)
        }
        if (tinted) {
            // Dark purple wash so the white percentage stays readable.
            view.setColorFilter(0x9932155E.toInt(), PorterDuff.Mode.SRC_ATOP)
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
            if (position == 0 && uploadState != null) {
                // Uploading: show what is being added (like Instagram's
                // "Adding to story" screen).
                getSelectedTheStory(OPEN_UPLOAD_PREVIEW, item, position, holder.binding.root)
                return@setOnClickListener
            }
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
            if (position == 0 && uploadState != null) {
                getSelectedTheStory(OPEN_UPLOAD_PREVIEW, item, position, holder.binding.root)
                return@setOnClickListener
            }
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

        /** Idle "Upload" text size, same as android:textSize in the layout. */
        private const val PILL_TEXT_SP = 14f
        private const val RING_STROKE_DP = 2f

        /** Every word the pill can show while busy; the text size fits the widest. */
        private val STATUS_WORDS = listOf("Uploading", "Converting", "Uploaded")

        /** getSelectedTheStory type: open the "Adding to story" upload screen. */
        const val OPEN_UPLOAD_PREVIEW = 4
    }
}
