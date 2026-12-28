package com.app.hihlo.network_call.repository

import com.app.hihlo.model.add_coins.AddCoinsRequest
import com.app.hihlo.model.add_post.request.AddPostRequest
import com.app.hihlo.model.add_story.request.AddStoryRequest
import com.app.hihlo.model.add_story_model.AddStoryResponse
import com.app.hihlo.model.block_user.request.BlockUserRequest
import com.app.hihlo.model.common_response.CommonResponse
import com.app.hihlo.model.contact_us.request.ContactUsRequest
import com.app.hihlo.model.deduct_call_coin.DeductCallCoinRequest
import com.app.hihlo.model.edit_profile.request.EditProfileRequest
import com.app.hihlo.model.end_call.request.EndCallRequest
import com.app.hihlo.model.flag_user.request.FlagUserRequest
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.home.response.SetRemoveCoverRequest
import com.app.hihlo.model.notification.response.GetNotificationActorsResponse
import com.app.hihlo.model.post_comments.request.PostCommentsRequest
import com.app.hihlo.model.rating_review.RatingReviewRequest
import com.app.hihlo.model.reply_to_comment.request.ReplyToCommentRequest
import com.app.hihlo.model.chat_conversation.ArchiveConversationRequest
import com.app.hihlo.model.chat_conversation.CreateConversationRequest
import com.app.hihlo.model.chat_conversation.DeleteConversationRequest
import com.app.hihlo.model.save_recent_chat.request.SaveRecentChatRequest
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.model.story_delete.request.StoryDeleteRequest
import com.app.hihlo.model.story_seen.request.StorySeen
import com.app.hihlo.model.unblock_user.request.UnblockUserRequest
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.model.save_call.SaveCallRequest
import com.app.hihlo.model.set_notification.SetNotificationRequest
import com.app.hihlo.model.update_call_status.UpdateCallStatusRequest
import com.app.hihlo.network_call.RetrofitBuilder.apiService
import com.app.hihlo.ui.profile.become_creater.model.SendOtpPhoneRequest
import com.app.hihlo.ui.profile.become_creater.model.UserToCreatorRequest
import com.app.hihlo.ui.profile.become_creater.model.VerifyPhoneOtpRequest
import com.app.hihlo.ui.profile.model.DeleteAccountRequest
import com.app.hihlo.utils.MultipartUtils
import java.io.File

class ApiRepository {
    private val service = RetrofitBuilder.apiService

    suspend fun getHomeDataApi(
        token: String, page: String,
        pageSize: String, genderId: String,
    ) = service.getHomeData(
        token = token,
        if (page.isEmpty()) null else page,
        if (pageSize.isEmpty()) null else pageSize,
        if (genderId.isEmpty()) null else genderId,
    ).also { com.app.hihlo.ui.repost.RepostStore.markPosts(it.payload?.posts) }

    suspend fun getCreatorList(
        token: String,
        page: Int,
        genderId: Int?,
        search: String?,
        limit: Int = 10
    ) =
        service.getCreatorList(
            token = token,
            page = page,
            limit = limit,
            genderId = genderId,
            search = search
        )

    /** toggle-comment-status: comments off / on for your own post ("POST") or clip ("REEL"). */
    suspend fun updateCommentSettingApi(token: String, targetType: String, targetId: Int, off: Boolean) =
        service.updateCommentSetting(
            token,
            com.app.hihlo.model.comments_off.CommentSettingRequest(targetType, targetId, if (off) 0 else 1)
        )

    /** save-content / unsave-content: targetType "REEL" (Clip) or "POST" (post / Thought). */
    suspend fun saveContentApi(token: String, targetType: String, targetId: Int) =
        service.saveContent(token, com.app.hihlo.model.saved.SaveContentRequest(targetType, targetId.toString()))

    suspend fun unsaveContentApi(token: String, targetType: String, targetId: Int) =
        service.unsaveContent(token, com.app.hihlo.model.saved.SaveContentRequest(targetType, targetId.toString()))

    /** fetch-saved-content?page=&limit=&status= (page starts at 1; status All / Posts / Clips / Thoughts). */
    suspend fun fetchSavedContentApi(token: String, page: Int, limit: Int, status: String? = null) =
        service.fetchSavedContent(token, page, limit, status)

    /** my-reposts?page=&limit=&status= (page starts at 1; status All / Posts / Clips / Thoughts). */
    suspend fun fetchMyRepostsApi(token: String, page: Int, limit: Int, status: String? = null) =
        service.fetchMyReposts(token, page, limit, status)

    /** toggle-repost: targetType "REEL" or "POST", targetId = reel / post id. */
    suspend fun toggleRepostApi(token: String, targetType: String, targetId: Int) =
        service.toggleRepost(token, com.app.hihlo.model.repost.ToggleRepostRequest(targetType, targetId))

    suspend fun setRemoveCoverApi(token: String, postId: String, isCover: String) =
        service.setRemoveCoverApi(
            token = token,
            SetRemoveCoverRequest(
                post_id = postId,
                is_cover = isCover
            )
        )

    suspend fun getStatusDataApi(
        token: String, genderId: String,
    ) = service.getStatusData(
        token = token,
        genderId = genderId
    )

    suspend fun getReelsApi(
        token: String, page: String,
        limit: String,
    ) = service.getReels(
        token = token,
        page.ifEmpty { null },
        limit.ifEmpty { null },
    ).also { com.app.hihlo.ui.repost.RepostStore.markClips(it.payload?.reels) }

    suspend fun getReelCommentsApi(
        token: String, reelId: String,
        page: String? = null,
        limit: String? = null,
    ) = service.getReelComments(token = token, reelId, page, limit)

    /** Profile cover upload: multipart coverPhoto (file) + coverRatio ("w:h"). */
    suspend fun updateCoverPhotoApi(token: String, file: File, coverRatio: String) =
        RetrofitBuilder.uploadApiService.updateCoverPhoto(
            token = token,
            coverRatio = MultipartUtils.text(coverRatio),
            coverImage = MultipartUtils.mediaPart(file, "coverPhoto"),
        )

    suspend fun addPostApiMultiPart(
        token: String,
        assetType: String,
        caption: String,
        postHeightSize: Int,
        thumbnail: File,
        mediaFiles: List<File>,
        onProgress: ((Int) -> Unit)? = null
    ): CommonResponse {
        MultipartUtils.checkReadable(mediaFiles)
        val commentsOff = com.app.hihlo.utils.CommentsOff.takeForUpload()
        val response = RetrofitBuilder.uploadApiService.addPost(
            token = token,
            assetType = MultipartUtils.text(assetType),
            caption = MultipartUtils.text(caption),
            postHeightSize = MultipartUtils.text(postHeightSize.toString()),
            thumbnail = MultipartUtils.thumbnailPart(thumbnail, mediaFiles),
            media = if (onProgress != null) {
                MultipartUtils.mediaPartsWithProgress(mediaFiles, onProgress = onProgress)
            } else {
                mediaFiles.map { MultipartUtils.mediaPart(it) }
            },
            isCommentEnabled = com.app.hihlo.utils.CommentsOff.uploadPart(commentsOff)
        )
        com.app.hihlo.utils.CommentsOff.rememberUploaded(commentsOff, com.app.hihlo.utils.CommentsOff.KIND_POST, response)
        return response
    }

    suspend fun addPostApi(token: String, request: AddPostRequest) = service.addPost(
        token, request.apply { isCommentEnabled = com.app.hihlo.utils.CommentsOff.enabledValue(com.app.hihlo.utils.CommentsOff.takeForUpload()) }
    )
    suspend fun addThoughtApi(token: String, caption: String): CommonResponse {
        val commentsOff = com.app.hihlo.utils.CommentsOff.takeForUpload()
        val response = service.addThought(
            token,
            MultipartUtils.text("T"),
            MultipartUtils.text(caption),
            com.app.hihlo.utils.CommentsOff.uploadPart(commentsOff)
        )
        com.app.hihlo.utils.CommentsOff.rememberUploaded(commentsOff, com.app.hihlo.utils.CommentsOff.KIND_POST, response)
        return response
    }
    suspend fun addReelApi(token: String, request: AddPostRequest) = service.addReel(
        token, request.apply { isCommentEnabled = com.app.hihlo.utils.CommentsOff.enabledValue(com.app.hihlo.utils.CommentsOff.takeForUpload()) }
    )
    suspend fun addReelApiMultiPart(
        token: String,
        assetType: String,
        caption: String,
        thumbnail: File,
        mediaFiles: List<File>,
        onProgress: ((Int) -> Unit)? = null
    ): CommonResponse {
        MultipartUtils.checkReadable(mediaFiles)
        val commentsOff = com.app.hihlo.utils.CommentsOff.takeForUpload()
        val response = RetrofitBuilder.uploadApiService.addReel(
            token = token,
            assetType = MultipartUtils.text(assetType),
            caption = MultipartUtils.text(caption),
            thumbnail = MultipartUtils.thumbnailPart(thumbnail, mediaFiles),
            media = if (onProgress != null) {
                MultipartUtils.mediaPartsWithProgress(mediaFiles, onProgress = onProgress)
            } else {
                mediaFiles.map { MultipartUtils.mediaPart(it) }
            },
            isCommentEnabled = com.app.hihlo.utils.CommentsOff.uploadPart(commentsOff)
        )
        com.app.hihlo.utils.CommentsOff.rememberUploaded(commentsOff, com.app.hihlo.utils.CommentsOff.KIND_REEL, response)
        return response
    }


    suspend fun postReelCommentApi(token: String, request: PostCommentsRequest, reelId: String) =
        service.postComments(token = token, request, reelId)

    suspend fun replyToCommentApi(token: String, request: ReplyToCommentRequest, reelId: String) =
        service.replyToComment(token = token, request, reelId)

    suspend fun getBlockReasonsApi() = service.getBlockReasons()
    suspend fun getFlagReasonsApi() = service.getFlagReasons()
    suspend fun blockUserApi(token: String, request: BlockUserRequest) =
        service.blockUser(token, request)

    suspend fun unblockUserApi(token: String, request: UnblockUserRequest) =
        service.unblockUser(token, request)

    suspend fun flagUserApi(token: String, request: FlagUserRequest) =
        service.flagUser(token, request)

    suspend fun likeReelApi(token: String, reelId: String) = service.likeReel(token, reelId)
    suspend fun getProfileApi(token: String, page: String, limit: String) = service.getProfile(
        token, if (page.isEmpty()) null else page,
        if (limit.isEmpty()) null else limit,
    ).also { com.app.hihlo.ui.repost.RepostStore.markProfile(it.payload) }

    suspend fun getUserToCreatorStatus(token: String) = service.getUserToCreatorStatus(token)

    suspend fun getEditProfileApi(token: String, request: EditProfileRequest) =
        service.getEditProfile(token, request)

    suspend fun getOtherUserProfileApi(token: String, userId: String, page: String, limit: String) =
        service.getOtherUserProfile(
            token, userId, if (page.isEmpty()) null else page,
            if (limit.isEmpty()) null else limit,
        ).also { com.app.hihlo.ui.repost.RepostStore.markProfile(it.payload) }

    suspend fun addStoryApi(token: String, request: AddStoryRequest) =
        service.addStory(token, request)

    suspend fun addStoryApiMultiPart(
        token: String,
        assetType: String,
        caption: String,
        mediaFiles: List<File>,
        onProgress: ((Int) -> Unit)? = null
    ): AddStoryResponse {
        MultipartUtils.checkReadable(mediaFiles)
        return RetrofitBuilder.uploadApiService.addStory(
            token = token,
            assetType = MultipartUtils.text(assetType),
            caption = MultipartUtils.text(caption),
            media = if (onProgress != null) {
                MultipartUtils.mediaPartsWithProgress(mediaFiles, onProgress = onProgress)
            } else {
                mediaFiles.map { MultipartUtils.mediaPart(it) }
            }
        )
    }

    suspend fun storySeenApi(token: String, request: StorySeen) = service.storySeen(token, request)
    suspend fun postSeenApi(
        token: String,
        request: com.app.hihlo.model.post_seen.request.PostSeenRequest
    ) = service.postSeen(token, request)

    suspend fun reelSeenApi(
        token: String,
        request: com.app.hihlo.model.reel_seen.request.ReelSeenRequest
    ) = service.reelSeen(token, request)

    suspend fun storyDeleteApi(token: String, request: StoryDeleteRequest) =
        service.deleteStory(token, request)

    suspend fun getFollowingListApi(
        token: String,
        self: String,
        other: String,
        otherUserId: String,
    ) = com.app.hihlo.model.following_list.FollowListParser.parse(
        service.getFollowingListRaw(
            token,
            if (self.isEmpty()) null else self,
            if (other.isEmpty()) null else other,
            if (otherUserId.isEmpty()) null else otherUserId,
        ),
        "followingList"
    )

    suspend fun getFollowersListApi(
        token: String,
        self: String,
        other: String,
        otherUserId: String,
    ) = com.app.hihlo.model.following_list.FollowListParser.parse(
        service.getFollowersListRaw(
            token,
            if (self.isEmpty()) null else self,
            if (other.isEmpty()) null else other,
            if (otherUserId.isEmpty()) null else otherUserId,
        ),
        "followersList"
    )

    suspend fun getFollowUserApi(token: String, request: FollowRequest) =
        service.followUser(token, request)

    suspend fun getUnfollowUserApi(token: String, request: FollowRequest) =
        service.unfollowUser(token, request)

    suspend fun getInterestListApi() = service.interestsList()
    suspend fun getCitiesListApi(
        search: String? = null,
        limit: String? = null,
        page: String? = null,
    ) = service.citiesList(search, limit, page)

    suspend fun generateAgoraToken(
        token: String,
        channelName: String,
        calleeId: String,
        uid: String,
        callType: String,
        sender_id: String,
    ) = service.generateAgoraToken(
        token = token,
        if (channelName.isEmpty()) null else channelName,
        if (calleeId.isEmpty()) null else calleeId,
        if (uid.isEmpty()) null else uid,
        if (callType.isEmpty()) null else callType,
        if (sender_id.isEmpty()) null else sender_id,
    )

    suspend fun logoutUserApi(token: String) = service.logoutUser(token)

    suspend fun getRecentChatApi(
        token: String,
        fromUserId: String? = null,
        toUserId: String? = null,
        type: String? = null,
    ) = service.getRecentChats(token, fromUserId, toUserId, type)

    suspend fun saveRecentChatApi(token: String, request: SaveRecentChatRequest) =
        service.saveRecentChat(token, request)

    suspend fun getOrCreateConversationApi(token: String, participantId: Int) =
        service.getOrCreateConversation(token, CreateConversationRequest(participantId))

    suspend fun getConversationsApi(token: String, page: Int, limit: Int) =
        service.getConversations(token, page, limit)

    suspend fun getConversationMessagesApi(token: String, conversationId: Long, page: Int, limit: Int) =
        service.getConversationMessages(token, conversationId, page, limit)

    suspend fun archiveConversationApi(token: String, conversationId: Long, archived: Boolean) =
        service.archiveConversation(token, conversationId, ArchiveConversationRequest(if (archived) 1 else 0))

    suspend fun deleteConversationApi(token: String, conversationId: Long, everyone: Boolean) =
        service.deleteConversation(token, conversationId, DeleteConversationRequest(if (everyone) "EVERYONE" else "ME"))

    suspend fun deleteAccountReasons() = service.deleteAccountReasons()

    suspend fun deleteAccount(token: String, model: DeleteAccountRequest) =
        service.deleteAccount(token, model)

    suspend fun getCreatorBenefits() = service.getCreatorBenefits()

    suspend fun sendOtpPhone(token: String, model: SendOtpPhoneRequest) =
        service.sendOtpPhone(token, model)

    suspend fun verifyPhoneOtp(token: String, model: VerifyPhoneOtpRequest) =
        service.verifyPhoneOtp(token, model)

    suspend fun userToCreator(token: String, model: UserToCreatorRequest) =
        service.userToCreator(token, model)

    suspend fun getPredefinedChatsApi(token: String) = service.getPredefinedChats(token)

    suspend fun endCallApi(token: String, request: EndCallRequest) = service.endCall(token, request)

    suspend fun getBlockedUsersApi(token: String) = service.getBlockedUsers(token)

    suspend fun getSearchUsersListApi(
        token: String,
        page: String,
        limit: String,
        searchKey: String,
    ) = service.getSearchUserList(token, searchKey, page, limit)

    suspend fun getFaqListApi() = service.getFaqList()

    suspend fun deletePostApi(token: String, postId: String) = service.deletePost(token, postId)

    suspend fun updateLiveStatusApi(token: String, liveStatusId: Int) =
        service.updateLiveStatus(token, liveStatusId)

    suspend fun getNotificationListApi(token: String, limit: String, page: String) =
        service.getNotificationList(token, page, limit)

    suspend fun getNotificationActorsApi(
        token: String,
        reelOrPostId: Int,
        notificationType: String,
        limit: Int = 20,
        offset: Int = 0,
        page: Int = 0
    ): GetNotificationActorsResponse {
        return service.getNotificationUserListApi(
            token = token,
            reelOrPostId = reelOrPostId,
            notificationType = notificationType,
            limit = limit,
            offset = offset,
            page = page
        )
    }

    suspend fun deleteRecentChatApi(token: String, request: SaveRecentChatRequest) =
        service.deleteRecentChat(token, request)

    suspend fun rechargeCoinsListApi() = service.rechargeCoinsList()

    suspend fun contactUsApi(token: String, request: ContactUsRequest) =
        service.contactUs(token, request)

    suspend fun ratingReviewApi(token: String, request: RatingReviewRequest) =
        service.ratingReview(token, request)

    suspend fun sendGiftApi(token: String, request: SendGiftRequest) =
        service.sendGift(token, request)

    suspend fun walletHistoryApi(token: String) = service.walletHistory(token)

    suspend fun addCoinsApi(token: String, request: AddCoinsRequest) =
        service.addWalletCoins(token, request)

    suspend fun withdrawCoinsApi(token: String, coins: String) = service.withdrawCoins(token, coins)

//    suspend fun deductCoinsApi(token: String, request: DeductCoinRequest) = service.deductCallCoins(token ,request)

    suspend fun coinDetailsApi(token: String) = service.getCoinDetails(token)

    suspend fun getPredefinedChatsOfUserApi(token: String) = service.getPredefinedChatsOfUser(token)

    suspend fun addPreDefinedChatApi(token: String, preDefinedChat: String) =
        service.addPredefinedChat(token, preDefinedChat)

    suspend fun editPreDefinedChatApi(
        token: String,
        preDefinedChatId: String,
        preDefinedChat: String,
    ) = service.editPredefinedChat(token, preDefinedChatId, preDefinedChat)

    suspend fun deletePreDefinedChatApi(token: String, id: String) =
        service.deletePredefinedChat(token, id)

    suspend fun notificationReadApi(token: String) = service.notificationRead(token)

    /**
     * Picked rows = one notification-delete call, body {notifications: [{id, source}]};
     * null/empty = all of them, via notification-delete-all (token only, no body).
     */
    suspend fun notificationDeleteApi(
        token: String,
        items: List<com.app.hihlo.model.notification.request.DeleteNotificationRequest.Item>? = null,
    ) =
        if (items.isNullOrEmpty()) service.notificationDeleteAll(token)
        else service.notificationDelete(
            token,
            com.app.hihlo.model.notification.request.DeleteNotificationRequest(items)
        )

    suspend fun saveCallDetailsApi(token: String, request: SaveCallRequest) =
        service.saveCallDetails(token, request)

    suspend fun updateCallStatusApi(token: String, request: UpdateCallStatusRequest) =
        service.updateCallStatus(token, request)

    suspend fun deductCallCoinsApi(token: String, request: DeductCallCoinRequest) =
        service.deductCallCoin(token, request)

    suspend fun getAdsApi(token: String) = service.getAds(token)

    suspend fun viewAdsApi(token: String, adId: String) = service.viewAds(token, adId)

    suspend fun deleteReelApi(token: String, reelId: String) = service.deleteReel(token, reelId)

    suspend fun handleMessageRequestApi(token: String, chatId: String, action: String) =
        service.handleMessageRequest(token, chatId, action)

    suspend fun updateCoinsRequestApi(
        token: String,
        audioCallPrice: String,
        videoCallPrice: String,
    ) = service.updateCoinsRequest(token, audioCallPrice, videoCallPrice)

    suspend fun getGenderListApi(login: String? = null) = service.getGenderListApi(login)
    suspend fun setNotificationApi(token: String, request: SetNotificationRequest) =
        service.setNotifications(token, request)

    suspend fun readMessagesApi(
        token: String,
        chatId: String? = null,
        anotherUserId: String? = null,
    ) = service.readMessages(token, chatId, anotherUserId)

    suspend fun getNotificationSettingsApi(token: String) = service.getNotificationSettings(token)
    suspend fun getCallHistoryApi(token: String, type: String, page: Int) = service.getCallHistory(token, type, page)
    suspend fun getPostCommentsApi(
        token: String, postId: String,
        page: String? = null,
        limit: String? = null,
    ) = service.getPostComments(token = token, postId, page, limit)

    suspend fun addPostCommentApi(token: String, request: PostCommentsRequest, postId: String) =
        service.postCommentToPost(token = token, request, postId)

    suspend fun replyToPostCommentApi(
        token: String,
        request: ReplyToCommentRequest,
        postId: String,
    ) = service.replyToPostComment(token = token, request, postId)

    suspend fun likePostApi(
        token: String,
        reelId: String,
        imageIndex: Int? = null,
        assetUrl: String? = null
    ) = service.likePost(token, reelId, imageIndex, assetUrl)
}