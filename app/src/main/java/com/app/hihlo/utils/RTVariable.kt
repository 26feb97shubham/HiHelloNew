package com.app.hihlo.utils

import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.model.search_user_list.response.SearchUserListResponse
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.ui.HomeNew.model.StatusItem

object RTVariable {

    var IS_APP_IN_BACKGROUND: Boolean = false

    var MY_USER_ID: String = ""
    var USER_ID: String = ""
    var USER_IS_FOLLOWING: Boolean = false
    var REOPEN_GALLERY_ON_BACK: Boolean = false
    var REOPEN_GALLERY_TYPE: String = "Image"
    var IMAGE_PICKER_SCROLL_POSITION: Int = 0
    var IMAGE_PICKER_SCROLL_OFFSET: Int = 0
    var RESTORE_IMAGE_PICKER_SCROLL: Boolean = false
    var COMMENT_POSITION: Int = 0
    var COMMENT_DELETED: Boolean = false
    var POST_ID: String = ""
    var COMMENT_FROM: Boolean = false
    var COMMENT_COUNT: Int = 0
    var POST_POSITION: Int = 0
    var REELS_CURRENT_PAGE: Int = 1
    var REPLY_POSITION = -1
    var REELS_POSITION: Int = 0
    var REELS_ID: String = ""
    var STORY_POSITION: Int = 0
    var REPLY_COMBINED_IMAGE_USERNAME: String = ""
    var REPLY_COMBINED_IMAGE_DELEMETER: String = "####@@@@####"

    var INNER_COMMENT_POSITION: Int = 0

    var ISHOMECLICKED: Boolean = false
    var ISOTHERCLICKED: Boolean = false

    // Post Comment Remember
    var FRAG_POSITION: Int = 0
    var P_PID: String = ""
    var P_H_SHOW: Boolean = false

    var SCROLL_POS: Int = 0
    var OFF_SET: Int = 0
    var isStable: Boolean = false
    var BOTTOM_REELS_ICON_CLICKED: Boolean = false
    var bottom_page: Int =0

    var REELS_PLAYING_POSITION: Long = 0
    /** Reels tab: time (ms) and id of the reel the user left, to continue it on return. */
    var REELS_RESUME_MS: Long = 0
    var REELS_RESUME_ID: String = ""

    var COMMENT_SCROLL_Y: Int =0

    //var SEARCH_CLICKED: Boolean = false
    var IS_FROM_RESUME: Boolean = false
    /** Comment sheet closed only to open a profile: on Back it comes back still (no slide-up). */
    var COMMENT_REOPEN_STILL: Boolean = false
    /** ...and it was at full height (not just grown for the keyboard). */
    var COMMENT_REOPEN_FULL: Boolean = false
    /** The sheet is going away only because a profile opens: screens skip their close animations. */
    var COMMENT_LEAVING_FOR_PROFILE: Boolean = false
    var IS_CHAT_CLICKED: Boolean = false
    var IS_CHAT_OTHER: Boolean = false
    var IS_CHAT_SELF_OTHER: Boolean = false

    var CHAT_INSTANCE_KEY_ID: Int =0
    var REELS_INSTANCE_KEY_ID: Int =0

    var IS_REELS_LOADED: Boolean = false

    var reelsCache: MutableList<Reel> = mutableListOf()
    var profileReelsCache: MutableList<Reel> = mutableListOf()

    var postsCache: MutableList<Post> = mutableListOf()

    var users_List: MutableList<SearchUserListResponse.Payload.User> = mutableListOf()

    var IS_SEARCH_MAIN_LOADED: Boolean = false

    var SEARCH_SELF_CLICKED: Int =0

    var IS_USER_SEARCH_STARTED: Boolean = false
    var SEARCH_TEXT: String = ""
    var SEARCH_MAIN_CURRENT_PAGE: Int = 0

    var HOME_INSTANCE_KEY_ID: Int =0

    var REELS_LAST_POSITION: Int = 0

    var IS_CHAT_LOADED: Boolean = false

    var chat_recentList: List<RecentChat> = emptyList()
    var chat_requestUsersList: List<RecentChat> = emptyList()

    var isBlocked: Boolean = false

    var IS_FROM_PROFILE: Boolean = false

    var SELECT_OPTION: Boolean = false
    var IS_STORY_UPDATED_FROM_PROFILE: Boolean = false
    var IS_MEDIA_UPLOADED: Boolean = false

    /** Own story first, then not seen, then seen ones; watched stories count at once. */
    var statusListGlobal: List<StoryUser> = arrayListOf()
        set(value) {
            field = StorySeen.arrange(value)
        }
    var IS_STATUS_DELETED: Boolean = false
    var IS_STATUS_PROFILE_CLICKED: Boolean = false
    var IS_STATUS_VIEWER_FINISHED: Boolean = false
    var IS_STATUS_VIEWER_ACTIVATED: Boolean = false
    var IS_NOTIFICATION_LOADED: Boolean = false
    var notificationListGlobal: MutableList<com.app.hihlo.model.notification.response.GetNotificationListResponse.Payload> = mutableListOf()
    var IS_PROFILE_POST_LIST: Boolean = false
    var IS_STORY_CLICKED_FRON_REELS: Boolean = false

    var HEADLINE_CAPTION: String = ""
    var COVER_PHOTO_PATH: String = ""
    var COVER_PHOTO_URI: String = ""
    var IS_STORY_VIEW: Boolean = false

    var REELS_FROM: String = ""

    var STORY_UPLOAD_LIMIT: Int = 0

    fun formatCount(count: Int): String {
        return when {
            count >= 1_000_000 -> {
                val value = count / 1_000_000.0
                if (value % 1 == 0.0) "${value.toInt()}M" else String.format("%.1fM", value)
            }
            count >= 1_000 -> {
                val value = count / 1_000.0
                if (value % 1 == 0.0) "${value.toInt()}K" else String.format("%.1fK", value)
            }
            else -> count.toString()
        }
    }

}