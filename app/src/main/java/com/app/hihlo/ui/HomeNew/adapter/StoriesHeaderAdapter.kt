package com.app.hihlo.ui.HomeNew.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.utils.RTVariable

class StoriesHeaderAdapter(
    private val onStoryClick: (type: Int, item: StoryUser, position: Int, view: View) -> Unit
) : RecyclerView.Adapter<StoriesHeaderAdapter.StoriesHeaderViewHolder>() {

    var statusAdapter: StatusAdapter? = null
    private var rvStoriesRef: RecyclerView? = null

    /** Background upload percentage for the "My Story" ring; null = none. */
    private var uploadPercent: Int? = null

    fun setUploadProgress(percent: Int?) {
        uploadPercent = percent
        statusAdapter?.setUploadProgress(percent)
    }

    fun updateStories(stories: List<StoryUser>) {
        if (statusAdapter == null) {
            statusAdapter = StatusAdapter(stories.toMutableList(), onStoryClick)
            statusAdapter?.setUploadProgress(uploadPercent)
            rvStoriesRef?.adapter = statusAdapter
        } else {
            statusAdapter?.updateStories(stories)
        }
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
            if (statusAdapter == null) {
                statusAdapter = StatusAdapter(
                    RTVariable.statusListGlobal.toMutableList(),
                    onStoryClick
                )
                statusAdapter?.setUploadProgress(uploadPercent)
            }
            rvStories.adapter = statusAdapter
            rvStories.itemAnimator = null
        }
    }
}
