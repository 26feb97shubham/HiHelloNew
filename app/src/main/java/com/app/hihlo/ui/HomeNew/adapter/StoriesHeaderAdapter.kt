package com.app.hihlo.ui.HomeNew.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.upload.BackgroundUploadManager
import com.app.hihlo.utils.RTVariable

class StoriesHeaderAdapter(
    private val onStoryClick: (type: Int, item: StoryUser, position: Int, view: View) -> Unit
) : RecyclerView.Adapter<StoriesHeaderAdapter.StoriesHeaderViewHolder>() {

    var statusAdapter: StatusAdapter? = null
    private var rvStoriesRef: RecyclerView? = null

    /** Background convert / upload for the "My Story" avatar; null = none. */
    private var uploadState: BackgroundUploadManager.State.Active? = null

    fun setUploadState(state: BackgroundUploadManager.State.Active?) {
        uploadState = state
        statusAdapter?.setUploadState(state)
    }

    fun showUploadCompleted() {
        statusAdapter?.showUploadCompleted()
    }

    fun updateStories(stories: List<StoryUser>) {
        if (statusAdapter == null) {
            statusAdapter = StatusAdapter(stories.toMutableList(), onStoryClick)
            statusAdapter?.setUploadState(uploadState)
            rvStoriesRef?.adapter = statusAdapter
        } else {
            statusAdapter?.updateStories(stories)
        }
    }

    /** Rings only, everyone stays in place: used while the story viewer is open over Home. */
    fun showWatched() {
        statusAdapter?.showWatched()
    }

    /** The stories list itself, also shown by StoriesPanel over the feed: both stay the same. */
    fun storiesAdapter(): StatusAdapter = statusAdapter ?: StatusAdapter(
        RTVariable.statusListGlobal.toMutableList(),
        onStoryClick
    ).also {
        it.setUploadState(uploadState)
        statusAdapter = it
    }

    /** People slide to their new place; a changed ring or upload percent never blinks. */
    fun rowAnimator() = DefaultItemAnimator().apply {
        supportsChangeAnimations = false
        moveDuration = 250
        addDuration = 0
        removeDuration = 0
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StoriesHeaderViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.layout_home_stories_header, parent, false)
        return StoriesHeaderViewHolder(view)
    }

    override fun onBindViewHolder(holder: StoriesHeaderViewHolder, position: Int) {
        holder.bind()
    }

    override fun getItemCount(): Int = 1

    inner class StoriesHeaderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val rvStories: RecyclerView = itemView.findViewById(R.id.rv_stories)

        fun bind() {
            rvStoriesRef = rvStories
            rvStories.adapter = storiesAdapter()
            rvStories.itemAnimator = rowAnimator()
        }
    }
}
