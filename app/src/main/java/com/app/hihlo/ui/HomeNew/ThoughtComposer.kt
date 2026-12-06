package com.app.hihlo.ui.HomeNew

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.LifecycleCoroutineScope
import com.app.hihlo.R
import com.app.hihlo.model.add_post.request.AddPostRequest
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide
import kotlinx.coroutines.launch

/**
 * "Thought" composer from Ajay's Thought Flow design (a Twitter-like text post):
 *  - full screen, slides up; close, "New Thought", Post (grey until there is text,
 *    then the app's pink gradient)
 *  - avatar, name and an audience chip: Everyone / Followers / Following
 *  - big text box, "What's on your mind?"
 *  - counter "n/2000" with a ring; over 2000 turns red and Post is disabled
 *
 * Post sends add-post with assetType "T" (text only), the text as the caption and the
 * audience as "visibility". The backend has to accept these (see the PR notes).
 */
object ThoughtComposer {

    const val MAX_LENGTH = 2000
    const val ASSET_TYPE_THOUGHT = "T"

    /**
     * The backend has no Thought post API yet. While this is false, Post only shows a
     * "coming soon" toast and nothing is sent. Once the API exists, set it to true and
     * adjust [postThought] to the real endpoint/fields.
     */
    const val THOUGHT_API_READY = false

    private data class Audience(val key: String, val title: String, val subtitle: String, val icon: Int)

    private val AUDIENCES = listOf(
        Audience("everyone", "Everyone", "Anyone on Hihlo can see", R.drawable.ic_audience_everyone),
        Audience("followers", "Followers", "Only people who follow you", R.drawable.ic_audience_followers),
        Audience("following", "Following", "Only people you follow", R.drawable.ic_audience_following)
    )

    fun show(activity: Activity, scope: LifecycleCoroutineScope, onPosted: () -> Unit): Dialog {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_thought_composer, null)
        val dialog = Dialog(activity, R.style.FullWidthDialog2).apply { setContentView(view) }
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.black)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            statusBarColor = Color.BLACK
            navigationBarColor = Color.BLACK
            setDimAmount(0f)
            setWindowAnimations(R.style.ThoughtComposerAnimation)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            )
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(0, bars.top, 0, maxOf(bars.bottom, ime.bottom))
            insets
        }

        val dm = activity.resources.displayMetrics
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, dm).toInt()

        val et = view.findViewById<EditText>(R.id.etThought)
        val btnPost = view.findViewById<TextView>(R.id.btnThoughtPost)
        val tvCount = view.findViewById<TextView>(R.id.tvThoughtCount)
        val ring = CounterRing(activity)
        view.findViewById<FrameLayout>(R.id.thoughtRingHolder).addView(ring, FrameLayout.LayoutParams(-1, -1))
        val chip = view.findViewById<View>(R.id.btnThoughtAudience)
        val chipIcon = view.findViewById<ImageView>(R.id.ivThoughtAudience)
        val chipText = view.findViewById<TextView>(R.id.tvThoughtAudience)
        val menu = view.findViewById<LinearLayout>(R.id.thoughtAudienceMenu)
        val loading = view.findViewById<View>(R.id.thoughtLoading)

        // Who is posting
        val me = Preferences.getCustomModelPreference<LoginResponse>(activity, LOGIN_DATA)?.payload
        view.findViewById<TextView>(R.id.tvThoughtName).text =
            me?.name?.takeIf { it.isNotBlank() } ?: me?.username ?: me?.userName ?: ""
        Glide.with(activity).load(me?.profileImage)
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .circleCrop().into(view.findViewById(R.id.ivThoughtAvatar))

        // Audience
        var audience = AUDIENCES[0]
        fun showAudience() {
            chipIcon.setImageResource(audience.icon)
            chipText.text = "${audience.title} ▾"
        }
        fun buildMenu() {
            menu.removeAllViews()
            AUDIENCES.forEach { a ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8f), dp(9f), dp(8f), dp(9f))
                    if (a == audience) setBackgroundResource(R.drawable.bg_thought_audience_selected)
                    setOnClickListener {
                        audience = a
                        showAudience()
                        menu.isVisible = false
                        et.requestFocus()
                    }
                }
                row.addView(ImageView(activity).apply {
                    setImageResource(a.icon)
                    setBackgroundResource(R.drawable.bg_thought_audience_tile)
                    setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
                }, LinearLayout.LayoutParams(dp(36f), dp(36f)))
                val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                texts.addView(TextView(activity).apply {
                    text = a.title
                    setTextColor(Color.WHITE)
                    textSize = 14.5f
                    typeface = activity.resources.getFont(R.font.manrope_bold)
                })
                texts.addView(TextView(activity).apply {
                    text = a.subtitle
                    setTextColor(0xFFA1A1AA.toInt())
                    textSize = 12f
                    typeface = activity.resources.getFont(R.font.manrope_regular)
                })
                row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10f) })
                row.addView(TextView(activity).apply {
                    text = "✓"
                    setTextColor(0xFFFF3D85.toInt())
                    textSize = 16f
                    typeface = activity.resources.getFont(R.font.manrope_bold)
                    visibility = if (a == audience) View.VISIBLE else View.INVISIBLE
                })
                menu.addView(row)
            }
        }
        showAudience()
        chip.setOnClickListener {
            if (menu.isVisible) {
                menu.isVisible = false
            } else {
                buildMenu()
                menu.isVisible = true
            }
        }
        view.findViewById<View>(R.id.thoughtRoot).setOnClickListener { menu.isVisible = false }

        // Counter + Post state
        fun update() {
            val text = et.text?.toString().orEmpty()
            val n = text.codePointCount(0, text.length)
            val ok = text.isNotBlank() && n <= MAX_LENGTH
            tvCount.text = "$n/$MAX_LENGTH"
            tvCount.setTextColor(if (n > MAX_LENGTH) 0xFFFF4D4D.toInt() else 0xFF8B8B94.toInt())
            ring.progress = (n.toFloat() / MAX_LENGTH).coerceIn(0f, 1f)
            ring.over = n > MAX_LENGTH
            btnPost.isEnabled = ok
            btnPost.setBackgroundResource(if (ok) R.drawable.bg_thought_post_on else R.drawable.bg_thought_post_off)
            btnPost.setTextColor(if (ok) Color.WHITE else 0xFF6B6B74.toInt())
        }
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                menu.isVisible = false
            }
            override fun afterTextChanged(s: Editable?) = update()
        })
        update()

        fun hideKeyboard() {
            (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(et.windowToken, 0)
        }

        view.findViewById<View>(R.id.btnThoughtClose).setOnClickListener {
            hideKeyboard()
            dialog.dismiss()
        }

        btnPost.setOnClickListener {
            val text = et.text?.toString()?.trim().orEmpty()
            if (text.isEmpty() || text.codePointCount(0, text.length) > MAX_LENGTH) return@setOnClickListener
            if (!THOUGHT_API_READY) {
                Toast.makeText(activity, "Thought posting is coming soon", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val token = "Bearer " + (me?.authToken ?: "")
            hideKeyboard()
            loading.isVisible = true
            btnPost.isEnabled = false
            scope.launch {
                val error: String? = try {
                    val res = postThought(token, text, audience.key)
                    if (res.status == 1) null else res.message.ifBlank { "Couldn't post your Thought" }
                } catch (e: retrofit2.HttpException) {
                    serverMessage(e) ?: "Couldn't post your Thought (${e.code()})"
                } catch (e: Exception) {
                    "Couldn't post your Thought. Check your internet."
                }
                if (!dialog.isShowing) return@launch
                loading.isVisible = false
                if (error == null) {
                    Toast.makeText(activity, "✅ Your Thought is live", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    onPosted()
                } else {
                    update()
                    Toast.makeText(activity, error, Toast.LENGTH_LONG).show()
                }
            }
        }

        dialog.show()
        et.requestFocus()
        return dialog
    }

    /** The only place that talks to the backend for Thoughts. */
    private suspend fun postThought(token: String, text: String, visibility: String) =
        ApiRepository().addPostApi(
            token,
            AddPostRequest(
                assetType = ASSET_TYPE_THOUGHT,
                assetUrl = "",
                caption = text,
                postHeightSize = 0
            ).apply { this.visibility = visibility }
        )

    private fun serverMessage(e: retrofit2.HttpException): String? = try {
        val body = e.response()?.errorBody()?.string().orEmpty()
        org.json.JSONObject(body).optString("message").takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    /** Small ring that fills pink as the text grows (red once over the limit). */
    private class CounterRing(context: Context) : View(context) {
        var progress = 0f
            set(value) { field = value; invalidate() }
        var over = false
            set(value) { field = value; invalidate() }

        private val stroke = 3f * context.resources.displayMetrics.density
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; color = 0xFF2C2C33.toInt()
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND
        }
        private val box = RectF()

        override fun onDraw(canvas: Canvas) {
            val half = stroke / 2f
            box.set(half, half, width - half, height - half)
            canvas.drawOval(box, track)
            fill.color = if (over) 0xFFFF4D4D.toInt() else 0xFFFF3D85.toInt()
            if (progress > 0f) canvas.drawArc(box, -90f, 360f * progress, false, fill)
        }
    }
}
