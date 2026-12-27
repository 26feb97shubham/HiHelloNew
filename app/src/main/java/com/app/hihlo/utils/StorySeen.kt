package com.app.hihlo.utils

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.network_call.repository.ApiRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Which stories were watched on this phone, known at once and not after the next answer of the
 * server (Ajay 2026-12-27: the ring turned grey much too late). [RTVariable.statusListGlobal]
 * always goes through [arrange], so an answer that was asked before the story was watched can
 * not turn a ring back.
 */
object StorySeen {

    private val watchedIds = HashSet<Int>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Changes each time a story is watched for the first time. */
    private val _changes = MutableLiveData(0)
    val changes: LiveData<Int> get() = _changes

    /** A story came on screen. Main thread. */
    fun onWatched(storyId: Int, token: String) {
        if (!watchedIds.add(storyId)) return
        RTVariable.statusListGlobal = RTVariable.statusListGlobal
        _changes.value = (_changes.value ?: 0) + 1
        tellServer(storyId, token)
    }

    /**
     * Not tied to the story screen: closing it right after the last story used to cancel this
     * call, and the story came back as not seen.
     */
    private fun tellServer(storyId: Int, token: String) {
        scope.launch {
            repeat(TRIES) { attempt ->
                val sent = runCatching {
                    ApiRepository().storySeenApi(
                        token, com.app.hihlo.model.story_seen.request.StorySeen(storyId = storyId.toString())
                    )
                }.isSuccess
                if (sent) return@launch
                delay(2000L * (attempt + 1))
            }
        }
    }

    /**
     * Own story first, then people with a story not seen yet, then those with everything seen;
     * inside each group the order of the server stays.
     */
    fun arrange(users: List<StoryUser>): List<StoryUser> {
        if (users.isEmpty()) return users
        val now = users.map(::withWatched)
        val (seen, unseen) = now.drop(1).partition(::allSeen)
        return now.take(1) + unseen + seen
    }

    fun withWatched(user: StoryUser): StoryUser {
        if (user.stories.none { it.is_seen != 1 && it.id in watchedIds }) return user
        return user.copy(stories = user.stories.mapTo(ArrayList()) { if (it.id in watchedIds) it.copy(is_seen = 1) else it })
    }

    fun allSeen(user: StoryUser): Boolean = user.stories.all { it.is_seen == 1 }

    /** Coloured ring around a profile picture anywhere in the app: this person has a new story. */
    fun isUnseen(story: Story?): Boolean {
        if (story == null || story.is_seen != 0) return false
        val user = RTVariable.statusListGlobal.firstOrNull { it.user_id == story.user_id } ?: return true
        val watchedHere = user.stories.any { it.id in watchedIds }
        return !(watchedHere && allSeen(user))
    }

    private const val TRIES = 3
}
