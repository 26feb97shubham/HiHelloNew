package com.app.hihlo.ui.home.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.MetricAffectingSpan
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterUserPostsBinding
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.android.material.tabs.TabLayoutMediator
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.utils.LikeButtonSparkleHelper
import com.app.hihlo.utils.RTVariable
import com.bumptech.glide.Glide

class AdapterUserPostList(
    val homePosts: MutableList<Post>,
    val profilePosts: Posts,
    val from: String,
    val getSelectedPost: (Post, Data, Int, Int, View, View) -> Unit
) : RecyclerView.Adapter<AdapterUserPostList.ViewHolder>() {

    var targetImagePosition: Int = 0
    var targetPostPosition: Int = -1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ViewHolder {
        return ViewHolder(AdapterUserPostsBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty()) {
            when (payloads[0]) {
                "commentCount" -> {
                    holder.binding.commentsCount.text =
                        if (from == "home") homePosts[position].commentsCount.toString()
                        else profilePosts.data[position].commentsCount.toString()
                }
            }
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun onBindViewHolder(
        holder: ViewHolder,
        @SuppressLint("RecyclerView") position: Int
    ) {
        val (postId, authorId) = if (from == "home") {
            homePosts.getOrNull(position)?.id to homePosts.getOrNull(position)?.user_id
        } else {
            profilePosts.data.getOrNull(position)?.id to profilePosts.data.getOrNull(position)?.user_id
        }
        com.app.hihlo.utils.ViewCountHelper.markPostSeen(holder.binding.root.context, postId, authorId)
        holder.binding.apply {
            when(from) {
                "home" -> {
                    val urls = homePosts[position].asset_url?.split(",")?.map { it.trim() } ?: emptyList()
                    val firstUrl = urls.firstOrNull()

                    // Dynamically adjust height of postMediaContainer based on post_height_size
                    val width = root.context.resources.displayMetrics.widthPixels
                    val calculatedHeight = when (homePosts[position].post_height_size) {
                        1 -> width
                        2 -> width * 5 / 4
                        3 -> width * 4 / 3
                        4 -> width * 3 / 4   // 4:3 landscape (was 7:5 tall, which made landscape posts portrait)
                        else -> width
                    }
                    val mediaLp = postMediaContainer.layoutParams
                    mediaLp.height = calculatedHeight
                    postMediaContainer.layoutParams = mediaLp


                    if (urls.size > 1) {
                        postImage.visibility = android.view.View.GONE
                        postViewPager.visibility = android.view.View.VISIBLE
                        postViewPager.offscreenPageLimit = 2
                        postImageCounter.visibility = android.view.View.VISIBLE
                        val initialPage = if (position == targetPostPosition && targetImagePosition in urls.indices) {
                            targetImagePosition
                        } else {
                            0
                        }
                        postImageCounter.text = "${initialPage + 1}/${urls.size}"
                        val carouselAdapter = com.app.hihlo.ui.HomeNew.adapter.FeedCarouselAdapter(urls)
                        postViewPager.adapter = carouselAdapter
                        postViewPager.setCurrentItem(initialPage, false)
                        postDotIndicator.visibility = android.view.View.VISIBLE
                        
                        postDotIndicator.attachToPager(postViewPager)

                        val oldCallback = postViewPager.getTag(com.app.hihlo.R.id.postViewPager) as? androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback
                        if (oldCallback != null) postViewPager.unregisterOnPageChangeCallback(oldCallback)
                        val newCallback = object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
                            override fun onPageSelected(p: Int) { 
                                postImageCounter.text = "${p+1}/${urls.size}"
                            }
                        }
                        postViewPager.registerOnPageChangeCallback(newCallback)
                        postViewPager.setTag(com.app.hihlo.R.id.postViewPager, newCallback)
                    } else {
                        postImage.visibility = android.view.View.VISIBLE
                        postViewPager.visibility = android.view.View.GONE
                        postImageCounter.visibility = android.view.View.GONE
                        postDotIndicator.visibility = android.view.View.GONE
                        Glide.with(root.context).load(firstUrl).into(postImage)
                    }
                    
                    userName.text = homePosts[position].creatorDetail?.name ?: ""
                    likesCount.text = RTVariable.formatCount(homePosts[position].likesCount ?: 0)
                    commentsCount.text = RTVariable.formatCount(homePosts[position].commentsCount ?: 0)
                    Glide.with(root.context).load(homePosts[position].creatorDetail?.profile_image).into(userImage)

                    val homeTimeStr = com.app.hihlo.utils.TimeUtils.getRelativeTime(homePosts[position].created_at)
                    val locStr = "${homePosts[position].creatorDetail?.city}, ${homePosts[position].creatorDetail?.country}".trim().removePrefix(", ").removeSuffix(", ")
                    if (locStr.isNotEmpty() && locStr != "null, null" && locStr != "null") {
                        locationIcon.visibility = android.view.View.VISIBLE
                        userLocation.visibility = android.view.View.VISIBLE
                        userLocation.text = locStr
                    } else {
                        locationIcon.visibility = android.view.View.GONE
                        userLocation.visibility = android.view.View.GONE
                    }
                    if (homeTimeStr.isNotEmpty()) {
                        timeIcon.visibility = android.view.View.VISIBLE
                        postTime.visibility = android.view.View.VISIBLE
                        postTime.text = homeTimeStr
                    } else {
                        timeIcon.visibility = android.view.View.GONE
                        postTime.visibility = android.view.View.GONE
                    }
                    onlineStatusImage.isVisible =
                        homePosts[position].user_id.toString() != Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.userId.toString()
                    if (homePosts[position]?.is_follow!=1){
                        followButtonLayout.isVisible = true
                        followButtonImage.setImageResource(R.drawable.ic_follow_user)
                    }else{
                        followButtonImage.setImageResource(R.drawable.ic_following_user)
                        followButtonLayout.isVisible = true
                    }
                    if (homePosts[position].isLiked == 1) {
                        likeImage.setImageResource(R.drawable.ic_heart_filled_pink)
                    } else {
                        likeImage.setImageResource(R.drawable.ic_heart_outline_white)
                    }
                    if (homePosts[position].creatorDetail?.is_creator == 2) {
                        verifiedNameTick.isVisible = true
                    } else {
                        verifiedNameTick.isVisible = false
                    }
                    /*if (!homePosts[position].caption?.trim().isNullOrEmpty()) {
                        setDescriptionText(
                            homePosts[position].caption!!,
                            captionFirstLine,
                            captionRemaining,
                            moreLessText
                        )
                    } else {
//                        caption.text = ""
                        moreLessText.visibility = View.GONE
                    }*/
                    when (homePosts[position].creatorDetail?.user_live_status) {
                        "1" -> onlineStatusImage.setImageResource(R.drawable.online_status_green)
                        "2", "3" -> onlineStatusImage.setImageResource(R.drawable.offline_status_red)
//                        "3" -> onlineStatusImage.setImageResource(R.drawable.busy_status)
                    }
                    sideOptions.setOnClickListener {
                        getSelectedPost(homePosts[position], Data(), 0, position, sideOptions, sideOptions)
                    }
                    userImageCardView.setOnClickListener {
                        getSelectedPost(homePosts[position], Data(), 1, position, sideOptions, userImageCardView)
                    }
                    likeImage.setOnClickListener {
                        if (homePosts[position].isLiked == 1) {
                            homePosts[position].isLiked = 2
                            if (homePosts[position].likesCount != null) {
                                homePosts[position].likesCount = homePosts[position].likesCount?.minus(1)
                                likesCount.text = RTVariable.formatCount(homePosts[position].likesCount ?: 0)
                            }
                            LikeButtonSparkleHelper.animateUnlike(likeImage)
                        } else {
                            homePosts[position].isLiked = 1
                            if (homePosts[position].likesCount != null) {
                                homePosts[position].likesCount = homePosts[position].likesCount?.plus(1)
                                likesCount.text = RTVariable.formatCount(homePosts[position].likesCount ?: 0)
                            }
                            LikeButtonSparkleHelper.animateLike(likeImage, likeSparkleView)
                            likeAnimationView.playAt()
                        }
                        getSelectedPost(homePosts[position], Data(), 2, position, sideOptions, likeImage)
                    }

                    val postGestureDetector = android.view.GestureDetector(
                        root.context,
                        object : android.view.GestureDetector.SimpleOnGestureListener() {
                            override fun onDown(e: android.view.MotionEvent): Boolean = true
                            override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                                likeAnimationView.playAt(e.x, e.y)
                                if (homePosts[position].isLiked != 1) {
                                    homePosts[position].isLiked = 1
                                    if (homePosts[position].likesCount != null) {
                                        homePosts[position].likesCount = homePosts[position].likesCount?.plus(1)
                                        likesCount.text = RTVariable.formatCount(homePosts[position].likesCount ?: 0)
                                    }
                                    LikeButtonSparkleHelper.animateLike(likeImage, likeSparkleView)
                                    getSelectedPost(homePosts[position], Data(), 2, position, sideOptions, likeImage)
                                }
                                return true
                            }
                            override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                                postImage.performClick()
                                return true
                            }
                        }
                    )
                    postImage.isClickable = true
                    postImage.isFocusable = true
                    postImage.setOnTouchListener { _, event ->
                        postGestureDetector.onTouchEvent(event)
                    }

                    commentImage.setOnClickListener {
                        RTVariable.POST_ID = homePosts[position].id.toString()
                        RTVariable.COMMENT_FROM = false
                        Toast.makeText(root.context, "H", Toast.LENGTH_SHORT).show()
                        getSelectedPost(homePosts[position], Data(), 3, position, sideOptions, commentImage)
                    }
                    shareImage.setOnClickListener {
                        getSelectedPost(homePosts[position], Data(), 4, position, sideOptions, shareImage)
                    }
                    followButtonImage.setOnClickListener {
                        if (homePosts[position]?.is_follow!=1){
                            getSelectedPost(homePosts[position], Data(), 5, position, sideOptions, followButtonImage)
                        }else{
                            getSelectedPost(homePosts[position], Data(), 6, position, sideOptions, followButtonImage)
                        }
                    }
                }

                else -> {
                    Log.e("POSTDATA", "POSTDATA>>> "+profilePosts.data[position])
                    verifiedNameTick.isVisible = false
                    onlineStatusImage.isVisible = false
                    val profileUrls = profilePosts.data[position].asset_url?.split(",")?.map { it.trim() } ?: emptyList()
                    val profileFirstUrl = profileUrls.firstOrNull()

                    // Dynamically adjust height of postMediaContainer based on post_height_size
                    val width = root.context.resources.displayMetrics.widthPixels
                    val calculatedHeight = when (profilePosts.data[position].post_height_size) {
                        1 -> width
                        2 -> width * 5 / 4
                        3 -> width * 4 / 3
                        4 -> width * 3 / 4   // 4:3 landscape (was 7:5 tall, which made landscape posts portrait)
                        else -> width
                    }
                    val mediaLp = postMediaContainer.layoutParams
                    mediaLp.height = calculatedHeight
                    postMediaContainer.layoutParams = mediaLp


                    if (profileUrls.size > 1) {
                        postImage.visibility = android.view.View.GONE
                        postViewPager.visibility = android.view.View.VISIBLE
                        postViewPager.offscreenPageLimit = 2
                        postImageCounter.visibility = android.view.View.VISIBLE
                        val initialPage = if (position == targetPostPosition && targetImagePosition in profileUrls.indices) {
                            targetImagePosition
                        } else {
                            0
                        }
                        postImageCounter.text = "${initialPage + 1}/${profileUrls.size}"
                        val carouselAdapter = com.app.hihlo.ui.HomeNew.adapter.FeedCarouselAdapter(profileUrls)
                        postViewPager.adapter = carouselAdapter
                        postViewPager.setCurrentItem(initialPage, false)
                        postDotIndicator.visibility = android.view.View.VISIBLE
                        
                        postDotIndicator.attachToPager(postViewPager)

                        val oldCallback = postViewPager.getTag(com.app.hihlo.R.id.postViewPager) as? androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback
                        if (oldCallback != null) postViewPager.unregisterOnPageChangeCallback(oldCallback)
                        val newCallback = object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
                            override fun onPageSelected(p: Int) { 
                                postImageCounter.text = "${p+1}/${profileUrls.size}"
                            }
                        }
                        postViewPager.registerOnPageChangeCallback(newCallback)
                        postViewPager.setTag(com.app.hihlo.R.id.postViewPager, newCallback)
                    } else {
                        postImage.visibility = android.view.View.VISIBLE
                        postViewPager.visibility = android.view.View.GONE
                        postImageCounter.visibility = android.view.View.GONE
                        postDotIndicator.visibility = android.view.View.GONE
/*
                        val profileProgressDrawable = root.context.createPinkProgressDrawable()
                        Glide.with(root.context).load(profileFirstUrl).placeholder(profileProgressDrawable).into(postImage)
*/
                        Glide.with(root.context).load(profileFirstUrl).into(postImage)

                    }
                    
                    userName.text = profilePosts.data[position].creator_name ?: ""
                    likesCount.text = RTVariable.formatCount(profilePosts.data[position].likesCount ?: 0)
                    commentsCount.text = RTVariable.formatCount(profilePosts.data[position].commentsCount ?: 0)
                    Glide.with(root.context).load(profilePosts.data[position].creator_profile_image).into(userImage)

                    val profileTimeStr = com.app.hihlo.utils.TimeUtils.getRelativeTime(profilePosts.data[position].created_at)
                    val locStr = "${profilePosts.data[position].userCity}, ${profilePosts.data[position].userCountry}".trim().removePrefix(", ").removeSuffix(", ")
                    if (locStr.isNotEmpty() && locStr != "null, null" && locStr != "null") {
                        locationIcon.visibility = android.view.View.VISIBLE
                        userLocation.visibility = android.view.View.VISIBLE
                        userLocation.text = locStr
                    } else {
                        locationIcon.visibility = android.view.View.GONE
                        userLocation.visibility = android.view.View.GONE
                    }
                    if (profileTimeStr.isNotEmpty()) {
                        timeIcon.visibility = android.view.View.VISIBLE
                        postTime.visibility = android.view.View.VISIBLE
                        postTime.text = profileTimeStr
                    } else {
                        timeIcon.visibility = android.view.View.GONE
                        postTime.visibility = android.view.View.GONE
                    }
                    onlineStatusImage.isVisible =
                        profilePosts.data[position].user_id.toString() != Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.userId.toString()
                    if (profilePosts.data[position].isLiked == 1) {
                        likeImage.setImageResource(R.drawable.ic_heart_filled_pink)
                    } else {
                        likeImage.setImageResource(R.drawable.ic_heart_outline_white)
                    }
                    var user = Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.username
                    Log.e("USERNAME", "USERNAME>>> ${profilePosts.data[position].creator_username}")
                    if (profilePosts.data[position].creator_username==user){
                        followButtonLayout.isVisible = false
                    }else{
                        if(RTVariable.USER_IS_FOLLOWING){
                            followButtonLayout.isVisible = true
                            followButtonImage.setImageResource(R.drawable.ic_following_user)
                        }else{
                            followButtonLayout.isVisible = true
                            followButtonImage.setImageResource(R.drawable.ic_follow_user)
                        }
                    }
                    if (profilePosts.data[position].creator_username==user){
                        giftImage.isVisible = false
                    }else{
                        giftImage.isVisible = true
                    }
                    //var user = Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.username
                    //Log.e("USERNAME", "USERNAME>>> ${profilePosts.data[position].creator_username}")
                    if (profilePosts.data[position].creator_username==user){
                        giftImage.isVisible = false
                    }else{
                        giftImage.isVisible = true
                    }

                    if (!profilePosts.data[position].caption?.trim().isNullOrEmpty()) {
                        //val fullText = "Effective post captions for English content should be concise, engaging, and directly related to the visual, often using a \"hook\" to grab attention within the first sentence. Popular styles include short, punchy phrases, or more detailed, storytelling paragraphs that provide context and value.".trim()
                        val fullText = profilePosts.data[position].caption
                        // Collapsed setup
                        captionCollapsed.text = fullText
                        captionCollapsed.maxLines = 1
                        captionCollapsed.ellipsize = TextUtils.TruncateAt.END
                        captionCollapsed.visibility = View.VISIBLE
                        captionExpanded.visibility = View.GONE
                        moreLessText.visibility = View.GONE
                        moreLessText.text = "More"
                        captionContainer.visibility = View.VISIBLE  // ensure recycled views show caption

                        // Detect if truncation is needed
                        captionCollapsed.post {
                            val layout = captionCollapsed.layout
                            if (layout != null) {
                                val isTruncated = layout.lineCount > 1 || (layout.lineCount == 1 && layout.getEllipsisCount(0) > 0)
                                moreLessText.visibility = if (isTruncated) View.VISIBLE else View.GONE
                            }
                        }

                        // "More" → switch to expanded with "Less" appended
                        moreLessText.setOnClickListener {
                            captionCollapsed.visibility = View.GONE
                            moreLessText.visibility = View.GONE
                            captionExpanded.visibility = View.VISIBLE

                            // Create spannable with " Less" at the end
                            val spannable = SpannableStringBuilder(fullText)
                            val lessText = " Less"
                            spannable.append(lessText)
                            val typeface = ResourcesCompat.getFont(
                                root.context,
                                R.font.manrope_bold
                            )
                            typeface?.let {
                                fullText?.let { it1 ->
                                    spannable.setSpan(
                                        CustomTypefaceSpan(it),
                                        it1.length,
                                        spannable.length,
                                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                                    )
                                }
                            }
                            val clickableSpan = object : ClickableSpan() {
                                override fun onClick(widget: View) {
                                    // "Less" clicked → collapse
                                    captionExpanded.visibility = View.GONE
                                    captionCollapsed.visibility = View.VISIBLE
                                    moreLessText.visibility = View.VISIBLE  // re-show "More" if needed
                                }

                                override fun updateDrawState(ds: TextPaint) {
                                    super.updateDrawState(ds)
                                    ds.isUnderlineText = false
                                    ds.color = root.context.getColor(R.color.theme) // or your @color/theme
                                    ds.bgColor = 0 // no background, or set if you want pill effect
                                }
                            }

                            fullText?.let { it1 ->
                                spannable.setSpan(
                                    clickableSpan,
                                    it1.length,
                                    spannable.length,
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                                )
                            }
                            captionExpanded.text = spannable
                            captionExpanded.movementMethod = LinkMovementMethod.getInstance()
                        }
                        captionExpanded.setOnClickListener {
                            captionExpanded.visibility = View.GONE
                            captionCollapsed.visibility = View.VISIBLE
                            moreLessText.visibility = View.VISIBLE
                        }
                    } else {
                        captionCollapsed.text = ""
                        captionExpanded.text = ""
                        moreLessText.visibility = View.GONE
                        captionContainer.visibility = View.GONE  // hide for recycled views that previously had a caption
                    }
                    val story = storiesList?.find { story -> story.user_id == profilePosts.data[position].user_id }
                    //Log.e("TTTTT", "SSSSS>>> "+story)
                    userImageCardView.background =
                        if(profilePosts.data[position].is_story_uploaded==1){
                            /*val padding = 6.toPx(root.context)
                            userImageCardView.setPadding(
                                padding,
                                padding,
                                padding,
                                padding
                            )
                            val sizeInDp = 27
                            val scale = root.context.resources.displayMetrics.density
                            val sizeInPx = (sizeInDp * scale).toInt()
                            val params = innerCard.layoutParams
                            params.width = sizeInPx
                            params.height = sizeInPx
                            innerCard.layoutParams = params */
                            if (story != null && story.is_seen == 0) {
                                root.context.resources.getDrawable(R.drawable.gredient_circle, null)
                            } else {
                                root.context.resources.getDrawable(R.drawable.gredient_circle_black, null)
                            }
                        }else{
                            /*userImageCardView.setPadding(0, 0, 0, 0)
                            val sizeInDp = 39
                            val scale = root.context.resources.displayMetrics.density
                            val sizeInPx = (sizeInDp * scale).toInt()
                            val params = innerCard.layoutParams
                            params.width = sizeInPx
                            params.height = sizeInPx
                            innerCard.layoutParams = params */
                            root.context.resources.getDrawable(R.drawable.gredient_circle_transparent, null)
                        }
                    sideOptions.setOnClickListener {
                        getSelectedPost(Post(), profilePosts.data[position], 0, position, sideOptions, sideOptions)
                    }
                    userImageCardView.setOnClickListener {
                        var user = Preferences.getCustomModelPreference<LoginResponse>(root.context, LOGIN_DATA)?.payload?.username
                        if (profilePosts.data[position].creator_name==user){
                            getSelectedPost(Post(), profilePosts.data[position], 1, position, sideOptions, userImageCardView)
                        }else{
                            val story = storiesList.find { it.user_id == profilePosts.data[position].user_id }
                            if (story != null) {
                                val storyPosition = storiesList.indexOfFirst { it.user_id == profilePosts.data[position].user_id }
                                RTVariable.STORY_POSITION = storyPosition
                                getSelectedPost(Post(), profilePosts.data[position], 8, position, sideOptions, userImageCardView)
                            } else {
                                getSelectedPost(Post(), profilePosts.data[position], 1, position, sideOptions, userImageCardView)
                            }
                        }
                    }
                    userName.setOnClickListener {
                        getSelectedPost(Post(), profilePosts.data[position], 1, position, sideOptions, userName)
                    }
                    verifiedNameTick.isVisible = true
                    if (profilePosts.data[position].isLiked == 1) {
                        likeImage.setImageResource(R.drawable.ic_heart_filled_pink)
                    } else {
                        likeImage.setImageResource(R.drawable.ic_heart_outline_white)
                    }
                    likeImage.drawable?.mutate()?.alpha = 255
                    likeImage.alpha = 1f
                    likeImage.setOnClickListener {
                        if (profilePosts.data[position].isLiked == 1) {
                            profilePosts.data[position].isLiked = 2
                            if (profilePosts.data[position].likesCount != null) {
                                profilePosts.data[position].likesCount = profilePosts.data[position].likesCount?.minus(1)
                                likesCount.text = RTVariable.formatCount(profilePosts.data[position].likesCount ?: 0)
                            }
                            likeImage.setImageResource(R.drawable.ic_heart_outline_white)
                            likeImage.drawable?.mutate()?.alpha = 255
                            LikeButtonSparkleHelper.animateUnlike(likeImage)
                        } else {
                            profilePosts.data[position].isLiked = 1
                            if (profilePosts.data[position].likesCount != null) {
                                profilePosts.data[position].likesCount = profilePosts.data[position].likesCount?.plus(1)
                                likesCount.text = RTVariable.formatCount(profilePosts.data[position].likesCount ?: 0)
                            }
                            LikeButtonSparkleHelper.animateLike(likeImage, likeSparkleView)
                            likeAnimationView.playAt()
                        }
                        getSelectedPost(Post(), profilePosts.data[position], 2, position, sideOptions, likeImage)
                    }
                    btnLike.setOnClickListener {
                        if (profilePosts.data[position].isLiked == 1) {
                            profilePosts.data[position].isLiked = 2
                            if (profilePosts.data[position].likesCount != null) {
                                profilePosts.data[position].likesCount = profilePosts.data[position].likesCount?.minus(1)
                                likesCount.text = RTVariable.formatCount(profilePosts.data[position].likesCount ?: 0)
                            }
                            LikeButtonSparkleHelper.animateUnlike(likeImage)
                        } else {
                            profilePosts.data[position].isLiked = 1
                            if (profilePosts.data[position].likesCount != null) {
                                profilePosts.data[position].likesCount = profilePosts.data[position].likesCount?.plus(1)
                                likesCount.text = RTVariable.formatCount(profilePosts.data[position].likesCount ?: 0)
                            }
                            LikeButtonSparkleHelper.animateLike(likeImage, likeSparkleView)
                            likeAnimationView.playAt()
                        }
                        getSelectedPost(Post(), profilePosts.data[position], 2, position, sideOptions, btnLike)
                    }

                    val profilePostGestureDetector = android.view.GestureDetector(
                        root.context,
                        object : android.view.GestureDetector.SimpleOnGestureListener() {
                            override fun onDown(e: android.view.MotionEvent): Boolean = true
                            override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                                likeAnimationView.playAt(e.x, e.y)
                                if (profilePosts.data[position].isLiked != 1) {
                                    profilePosts.data[position].isLiked = 1
                                    if (profilePosts.data[position].likesCount != null) {
                                        profilePosts.data[position].likesCount = profilePosts.data[position].likesCount?.plus(1)
                                        likesCount.text = RTVariable.formatCount(profilePosts.data[position].likesCount ?: 0)
                                    }
                                    LikeButtonSparkleHelper.animateLike(likeImage, likeSparkleView)
                                    getSelectedPost(Post(), profilePosts.data[position], 2, position, sideOptions, likeImage)
                                }
                                return true
                            }
                            override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                                postImage.performClick()
                                return true
                            }
                        }
                    )
                    postImage.isClickable = true
                    postImage.isFocusable = true
                    postImage.setOnTouchListener { _, event ->
                        profilePostGestureDetector.onTouchEvent(event)
                    }
                    commentImage.setOnClickListener {
                        RTVariable.POST_POSITION = position
                        RTVariable.POST_ID = profilePosts.data[position].id.toString()
                        RTVariable.COMMENT_FROM = false
                        //Toast.makeText(root.context, "P ${profilePosts.data[position].id}", Toast.LENGTH_SHORT).show()
                        getSelectedPost(Post(), profilePosts.data[position], 3, position, sideOptions, commentImage)
                    }
                    btnComment.setOnClickListener {
                        RTVariable.POST_POSITION = position
                        RTVariable.POST_ID = profilePosts.data[position].id.toString()
                        RTVariable.COMMENT_FROM = false
                        //Toast.makeText(root.context, "P ${profilePosts.data[position].id}", Toast.LENGTH_SHORT).show()
                        getSelectedPost(Post(), profilePosts.data[position], 3, position, sideOptions, btnComment)
                    }
                    shareImage.setOnClickListener {
                        getSelectedPost(Post(), profilePosts.data[position], 4, position, sideOptions, shareImage)
                    }
                    followButtonImage.setOnClickListener {
                        //Toast.makeText(root.context, "A ${profilePosts.data[position].user_id}", Toast.LENGTH_LONG).show()
                        if(RTVariable.USER_IS_FOLLOWING){
                            getSelectedPost(Post(), profilePosts.data[position], 6, position, sideOptions, followButtonImage)
                        }else{
                            getSelectedPost(Post(), profilePosts.data[position], 5, position, sideOptions, followButtonImage)
                        }
                    }
                    giftImage.setOnClickListener {
                        //val post = profilePosts.data[position] ?: return@setOnClickListener
                        getSelectedPost(Post(), profilePosts.data[position], 7, position, sideOptions, giftImage)
                    }
                }
            }
        }
    }

    class CustomTypefaceSpan(private val typeface: Typeface) : MetricAffectingSpan() {

        override fun updateDrawState(tp: TextPaint) {
            apply(tp)
        }

        override fun updateMeasureState(tp: TextPaint) {
            apply(tp)
        }

        private fun apply(paint: TextPaint) {
            paint.typeface = typeface
            paint.flags = paint.flags or Paint.SUBPIXEL_TEXT_FLAG
        }
    }

    fun Int.toPx(context: Context): Int {
        return (this * context.resources.displayMetrics.density).toInt()
    }

    private val my_storiesList: MutableList<MyStory> = mutableListOf()
    private val storiesList: MutableList<Story> = mutableListOf()

    fun updateFollow(position: Int){
        notifyItemRangeChanged(0, itemCount)
    }

    fun updateCover(position: Int, isCover: String) {
        profilePosts.data[position].is_cover = isCover
        notifyItemChanged(position)
    }

    fun update_comment_count(count: Int, position: Int){
        profilePosts.data[position].commentsCount = count
        notifyItemChanged(position)
    }

    fun addStory(my_story: List<MyStory>, stories_List: List<Story>) {
        my_storiesList.addAll(my_story)
        storiesList.addAll(stories_List)
        notifyDataSetChanged()
    }

    fun updateStories(stories_List: List<Story>) {
        Log.e("TAG", "updateStories size = ${stories_List.size}")
        storiesList.clear()
        storiesList.addAll(stories_List)
        notifyItemRangeChanged(0, itemCount)
    }

    override fun getItemCount(): Int = if (from == "home") homePosts.size else profilePosts.data.size

    fun updateCommentCount(position: Int) {
        if (from == "home") {
            homePosts[position].commentsCount = homePosts[position].commentsCount?.plus(1)
        } else {
            profilePosts.data[position].commentsCount = profilePosts.data[position].commentsCount?.plus(1)
        }
        notifyItemChanged(position, "commentCount") // use payload for partial update
    }

    class ViewHolder(val binding: AdapterUserPostsBinding) : RecyclerView.ViewHolder(binding.root) {
        var tabMediator: TabLayoutMediator? = null
    }
}