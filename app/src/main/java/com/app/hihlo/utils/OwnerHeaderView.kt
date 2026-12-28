package com.app.hihlo.utils

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.bumptech.glide.Glide
import kotlin.math.roundToInt

/**
 * Who posted it (Ajay 2026-12-28): photo, name, the full date and time of the upload, and
 * Follow / Following. One header for the comment sheet and the caption sheet of Clips and Story.
 */
class OwnerHeaderView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    /** [WAITING]: not known yet; the pill keeps its place, so nothing moves when it comes. */
    enum class Pill { NONE, WAITING, FOLLOW, FOLLOWING }

    private val photo: ImageView
    private val who: View
    private val pill: TextView
    private var state = Pill.NONE

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        inflate(context, R.layout.view_owner_header, this)
        val side = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._12sdp)
        val top = (9.6f * resources.displayMetrics.density).roundToInt()
        setPaddingRelative(side, top, side, resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp))
        photo = findViewById(R.id.ivOwnerPhoto)
        who = findViewById(R.id.llOwnerWho)
        pill = findViewById(R.id.tvOwnerFollow)
    }

    /** What can be tapped here; a sheet that is dragged by its header listens on these too. */
    val tapTargets: List<View> get() = listOf(photo, who, pill)

    /** [createdAt] as the server sends it. */
    fun show(name: String?, photoUrl: String?, verified: Boolean, createdAt: String?) {
        Glide.with(this).load(photoUrl)
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .into(photo)
        findViewById<TextView>(R.id.tvOwnerName).text = name
        findViewById<View>(R.id.ivOwnerTick).isVisible = verified
        val date = TimeUtils.fullDateTime(createdAt)
        findViewById<TextView>(R.id.tvOwnerDate).text = date
        findViewById<View>(R.id.llOwnerDate).isVisible = date.isNotEmpty()
    }

    fun onOpenProfile(open: () -> Unit) {
        photo.setOnClickListener { open() }
        who.setOnClickListener { open() }
    }

    /** [tapped] gets what the pill said: true = Following. */
    fun onFollow(tapped: (Boolean) -> Unit) = pill.setOnClickListener { tapped(state == Pill.FOLLOWING) }

    fun showPill(state: Pill) {
        this.state = state
        when (state) {
            Pill.NONE -> pill.isVisible = false
            Pill.WAITING -> pill.isInvisible = true
            Pill.FOLLOW, Pill.FOLLOWING -> {
                val following = state == Pill.FOLLOWING
                pill.showFollowState(following)
                pill.setBackgroundResource(if (following) R.drawable.bg_comment_following_pill else R.drawable.bg_follow_pill)
                pill.isVisible = true
            }
        }
    }

    fun showFollowing(following: Boolean) = showPill(if (following) Pill.FOLLOWING else Pill.FOLLOW)
}
