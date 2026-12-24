package com.app.hihlo.ui.profile.safety

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentSafetyCenterBinding
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.fragment.CallSettingsPagerFragment
import com.app.hihlo.ui.profile.view_model.BlockedUserViewModel
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars

/**
 * Safety Center (Help & Support > Safety Center), built to Ajay's long screenshot (2026-12-17).
 * One page, one smooth scroll (NestedScrollView), sizes in sdp / sp so it fits every phone.
 *
 * LIVE (works today):
 *  - Blocked accounts: count from GET blocked-users, tap opens the Blocked Users page.
 *  - Who can call me: opens Call Settings on the Availability tab (who can call lives there).
 *  - Safety check-up: "N of 5 done" counted from the real profile (photo, mobile, email, blue
 *    tick, private account); tap scrolls to QUICK CONTROLS.
 *  - Emergency 112 / 1930 / 181: open the phone dialer with the number (user presses call).
 *  - Community Guidelines: opens [GUIDELINES_URL] (no separate guidelines page yet).
 *  - All the "how to / tips / not allowed / rules" text.
 *
 * DEMO until the backend has it (they say "coming soon", nothing is saved, no fake values):
 *  - Hide online status switch (snaps back off).
 *  - Who can message me (shows today's real behaviour: Everyone).
 *  - Reported profiles / posts / clips / thoughts / comments (no "my reports" API, so no counts).
 */
class SafetyCenterFragment : Fragment() {

    companion object {
        /** No Community Guidelines page on the site yet: Terms holds the rules. Swap when it exists. */
        const val GUIDELINES_URL = "https://hihlo.com/terms-condition"

        /** Last seen values, so the page opens filled (no empty-then-filled jump). */
        private var lastProfile: UserDetailsX? = null
        private var lastBlocked: Int? = null
    }

    private lateinit var binding: FragmentSafetyCenterBinding
    private val profileViewModel: GetProfileViewModel by viewModels()
    private val blockedViewModel: BlockedUserViewModel by viewModels()

    private var quickControlsLabel: View? = null
    private var blockedBadge: TextView? = null
    private var privateSwitch: SwitchCompat? = null

    private val ctx get() = requireContext()
    private fun px(id: Int) = resources.getDimensionPixelSize(id)
    private val token get() = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.authToken

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentSafetyCenterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.btnCheckup.setOnClickListener {
            quickControlsLabel?.let { binding.scroll.smoothScrollTo(0, binding.llSections.top + it.top - px(com.intuit.sdp.R.dimen._6sdp)) }
        }
        buildSections()

        lastProfile?.let { showCheckup(it, animate = false) }
        lastBlocked?.let { showBlocked(it, animate = false) }

        profileViewModel.getProfileLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) {
                val u = it.data.payload.userDetails
                lastProfile = u
                privateSwitch?.let { sw ->
                    PrivateAccount.onMyProfile(u, sw, viewLifecycleOwner.lifecycleScope, ::onPrivateSaved)
                }
                showCheckup(u, animate = true)
            }
        }
        profileViewModel.hitProfileDataApi(token, "1", "1")

        blockedViewModel.getBlockedUsersLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS) {
                val n = it.data?.payload?.blockedUsers?.size ?: return@observe
                lastBlocked = n
                showBlocked(n, animate = true)
            }
        }
        blockedViewModel.hitBlockedUsersDataApi(token)
    }

    // ---------------------------------------------------------------- live values

    private fun showCheckup(u: UserDetailsX, animate: Boolean) {
        if (!isAdded) return
        val verified = u.is_verified?.trim().let { it == "1" || it.equals("true", true) }
        val done = listOf(
            !u.profile_image.isNullOrBlank(),
            !u.phone.isNullOrBlank(),
            !u.email.isNullOrBlank(),
            verified,
            PrivateAccount.isMine(ctx),
        ).count { it }
        binding.tvCheckDone.text = "$done of 5 done"
        reveal(binding.tvCheckDone, animate)
    }

    private fun onPrivateSaved() {
        lastProfile?.let { showCheckup(it, animate = false) }
    }

    private fun showBlocked(n: Int, animate: Boolean) {
        val b = blockedBadge ?: return
        b.text = n.toString()
        reveal(b, animate)
    }

    /** Text sits in its final space from the start (alpha 0), so nothing moves when it fills. */
    private fun reveal(v: View, animate: Boolean) {
        if (v.alpha == 1f) return
        if (animate) v.animate().alpha(1f).setDuration(160).start() else v.alpha = 1f
    }

    // ---------------------------------------------------------------- page

    private fun buildSections() {
        val root = binding.llSections
        val nav = findNavController()

        quickControlsLabel = section(root, "QUICK CONTROLS")
        card(root).apply {
            controlRow(this, R.drawable.ic_sp_lock, "Private account", "Only approved followers see your posts",
                end = settingsSwitch().also {
                    privateSwitch = it
                    PrivateAccount.bindSwitch(it, viewLifecycleOwner.lifecycleScope, ::onPrivateSaved)
                })
            controlRow(this, R.drawable.ic_cx_phone, "Who can call me", "Everyone, Followers or No one",
                end = valuePill("Everyone"), chevron = true) {
                nav.navigate(R.id.callSettingsPagerFragment, bundleOf(CallSettingsPagerFragment.ARG_TAB to 1))
            }
            controlRow(this, R.drawable.ic_cx_message_circle, "Who can message me", "Others go to Message requests",
                end = valuePill("Everyone"), chevron = true) { comingSoon("Who can message me") }
            controlRow(this, R.drawable.ic_sst_eye_off, "Hide online status", "Others won\u2019t see when you\u2019re active",
                end = demoSwitch("Hide online status"))
        }

        section(root, "BLOCKED")
        card(root).apply {
            val badge = countBadge()
            blockedBadge = badge
            controlRow(this, R.drawable.ic_cx_ban, "Blocked accounts", "See and unblock people you blocked",
                end = badge, chevron = true) { nav.navigate(R.id.blockedUserFragment) }
        }

        section(root, "YOUR REPORTS")
        card(root).apply {
            controlRow(this, R.drawable.ic_sp_user, "Reported profiles", null, chevron = true) { comingSoon("Reported profiles") }
            controlRow(this, R.drawable.ic_cx_photo, "Reported posts", null, chevron = true) { comingSoon("Reported posts") }
            controlRow(this, R.drawable.ic_sc_play_circle, "Reported clips", null, chevron = true) { comingSoon("Reported clips") }
            controlRow(this, R.drawable.ic_thought_cloud, "Reported thoughts", null, chevron = true) { comingSoon("Reported thoughts") }
            controlRow(this, R.drawable.ic_cx_message_circle, "Reported comments", null, chevron = true) { comingSoon("Reported comments") }
        }
        note(root, "Tap any option to see the list and status of each report.")

        val blue = Tone(0xFF5AA7F2.toInt(), 0xFF1F3560.toInt())
        val green = Tone(0xFF4CC38A.toInt(), 0xFF1A3A2E.toInt())
        val red = Tone(0xFFEA5A70.toInt(), 0xFF451C26.toInt())
        val yellow = Tone(0xFFE8B83E.toInt(), 0xFF43381A.toInt())
        val arrow = " \u203A "

        section(root, "HOW TO REPORT OR BLOCK")
        card(root).apply {
            infoRow(this, R.drawable.ic_sc_flag, blue, "Report a profile",
                "Open the profile${arrow}tap the 3-line menu at the top${arrow}Report. Choose a reason like fake account, harassment or scam.")
            infoRow(this, R.drawable.ic_cx_photo, blue, "Report a post, clip or thought",
                "Tap the 3-line menu on the post${arrow}Report${arrow}pick a reason. You can also add a note for our team.")
            infoRow(this, R.drawable.ic_cx_message_circle, blue, "Report a comment or chat",
                "Press and hold the comment or message${arrow}Report. Chats can be reported from the chat\u2019s menu.")
            infoRow(this, R.drawable.ic_cx_ban, blue, "Block someone",
                "Open the profile${arrow}3-line menu${arrow}Block. They can\u2019t see your profile, message, call or gift you. They are not told.")
        }

        section(root, "SAFETY TIPS")
        card(root).apply {
            infoRow(this, R.drawable.ic_sp_key, green, "Never share your OTP or password",
                "Hihlo staff will never ask for your OTP, password or bank PIN. Anyone asking for it is a scammer.")
            infoRow(this, R.drawable.ic_sd_buy_coins, green, "Buy coins only inside the app",
                "Don\u2019t pay anyone outside Hihlo for coins, gifts, calls or \u201Cverification\u201D. We can\u2019t refund money sent outside the app.")
            infoRow(this, R.drawable.ic_sc_user_check, green, "Check before you trust",
                "Look for the blue tick on real creators. Be careful with new accounts that ask for money or personal photos.")
            infoRow(this, R.drawable.ic_opt_link, green, "Don\u2019t open unknown links",
                "Avoid links that ask you to log in or download apps. Report the chat if someone keeps sending them.")
            infoRow(this, R.drawable.ic_sp_lock, green, "Keep personal details private",
                "Don\u2019t share your home address, phone number or bank details in posts, comments or chats.")
        }

        section(root, "WHAT\u2019S NOT ALLOWED")
        card(root).apply {
            infoRow(this, R.drawable.ic_sc_user_x, red, "Fake or copied profiles",
                "Pretending to be someone else, or using another person\u2019s photos.")
            infoRow(this, R.drawable.ic_sc_triangle, red, "Nudity and sexual content",
                "Sexual posts, clips, calls or messages are not allowed.")
            infoRow(this, R.drawable.ic_sc_hand, red, "Bullying, hate and threats",
                "Abuse, harassment or attacks on anyone\u2019s religion, caste, gender or looks.")
            infoRow(this, R.drawable.ic_sd_buy_coins, red, "Scams and fraud",
                "Selling coins outside the app, fake giveaways or asking for money.")
            infoRow(this, R.drawable.ic_sc_eighteen, red, "Users under 18",
                "You must be 18 or older to use calls, gifts and earnings.")
        }

        section(root, "IF SOMEONE BREAKS THE RULES")
        card(root).apply {
            infoRow(this, R.drawable.ic_sc_triangle, yellow, "1st time: Warning",
                "The content is removed and the user gets a warning.")
            infoRow(this, R.drawable.ic_cx_clock, yellow, "Repeat: Temporary restriction",
                "Calls, gifts, comments or earnings are turned off for 1 to 30 days.")
            infoRow(this, R.drawable.ic_cx_ban, yellow, "Serious or repeated: Permanent ban",
                "The account is removed and pending earnings may be held.")
        }

        section(root, "EMERGENCY HELP (INDIA)")
        emergencyCard(root)

        section(root, null)
        card(root).apply {
            controlRow(this, R.drawable.ic_sc_book, "Community Guidelines", "Read our full rules in detail", chevron = true) {
                openUrl(GUIDELINES_URL)
            }
        }
    }

    private data class Tone(val icon: Int, val circle: Int)

    // ---------------------------------------------------------------- building blocks

    private fun section(parent: LinearLayout, label: String?): View {
        if (label == null) {
            val gap = View(ctx)
            parent.addView(gap, LinearLayout.LayoutParams(1, px(com.intuit.sdp.R.dimen._11sdp)))
            return gap
        }
        val tv = text(label, 11.5f, 0xFF929197.toInt(), R.font.app_font_medium)
        parent.addView(tv, LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = px(com.intuit.sdp.R.dimen._4sdp)
            topMargin = px(com.intuit.sdp.R.dimen._14sdp)
            bottomMargin = px(com.intuit.sdp.R.dimen._6sdp)
        })
        return tv
    }

    private fun note(parent: LinearLayout, s: String) {
        parent.addView(text(s, 10.5f, 0xFF7E7D84.toInt(), R.font.app_font_regular),
            LinearLayout.LayoutParams(-1, -2).apply {
                marginStart = px(com.intuit.sdp.R.dimen._4sdp)
                topMargin = px(com.intuit.sdp.R.dimen._5sdp)
            })
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sp_card)
            clipToOutline = true
        }
        parent.addView(c, LinearLayout.LayoutParams(-1, -2))
        return c
    }

    private fun text(s: CharSequence, sp: Float, color: Int, font: Int) = TextView(ctx).apply {
        text = s
        textSize = sp
        setTextColor(color)
        includeFontPadding = false
        typeface = ResourcesCompat.getFont(ctx, font)
    }

    /** Thin line on top of every row but the first, starting at the title. */
    private fun divider(card: LinearLayout, startPx: Int) {
        if (card.childCount == 0) return
        card.addView(View(ctx).apply { setBackgroundColor(0xFF2A292E.toInt()) },
            LinearLayout.LayoutParams(-1, 1.coerceAtLeast((resources.displayMetrics.density).toInt())).apply {
                marginStart = startPx
                marginEnd = px(com.intuit.sdp.R.dimen._6sdp)
            })
    }

    /** Settings-style row: outline icon, bold title, optional grey line, then [end] + chevron. */
    private fun controlRow(
        card: LinearLayout, icon: Int, title: String, sub: String?,
        end: View? = null, chevron: Boolean = false, onClick: (() -> Unit)? = null,
    ) {
        divider(card, px(com.intuit.sdp.R.dimen._31sdp))
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(if (sub == null) com.intuit.sdp.R.dimen._36sdp else com.intuit.sdp.R.dimen._40sdp)
            setPaddingRelative(px(com.intuit.sdp.R.dimen._7sdp), px(com.intuit.sdp.R.dimen._6sdp),
                px(com.intuit.sdp.R.dimen._6sdp), px(com.intuit.sdp.R.dimen._6sdp))
            val tv = android.util.TypedValue()
            ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            setBackgroundResource(tv.resourceId)
        }
        row.addView(ImageView(ctx).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._15sdp), px(com.intuit.sdp.R.dimen._15sdp)))

        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(title, 14.5f, 0xFFFFFFFF.toInt(), R.font.app_font_bold).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        if (sub != null) {
            texts.addView(text(sub, 11f, 0xFF8E8D94.toInt(), R.font.app_font_regular).apply {
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._3sdp) })
        }
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = px(com.intuit.sdp.R.dimen._9sdp)
            marginEnd = px(com.intuit.sdp.R.dimen._6sdp)
        })
        end?.let { row.addView(it) }
        if (chevron) {
            row.addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_post_chevron_right)
                imageTintList = ColorStateList.valueOf(0xFF6E6D74.toInt())
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._11sdp), px(com.intuit.sdp.R.dimen._11sdp)).apply {
                marginStart = px(com.intuit.sdp.R.dimen._4sdp)
            })
        }
        val sw = end as? SwitchCompat
        when {
            onClick != null -> row.setOnClickListener { onClick() }
            sw != null -> row.setOnClickListener { if (sw.isEnabled) sw.toggle() }
        }
        card.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    /** Info row: icon in a soft coloured circle, bold title, grey text (wraps, any length). */
    private fun infoRow(card: LinearLayout, icon: Int, tone: Tone, title: String, body: String) {
        divider(card, px(com.intuit.sdp.R.dimen._34sdp))
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPaddingRelative(px(com.intuit.sdp.R.dimen._8sdp), px(com.intuit.sdp.R.dimen._8sdp),
                px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._8sdp))
        }
        val circle = FrameLayout(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(tone.circle) }
        }
        circle.addView(ImageView(ctx).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(tone.icon)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._10sdp), px(com.intuit.sdp.R.dimen._10sdp), Gravity.CENTER))
        row.addView(circle, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._18sdp), px(com.intuit.sdp.R.dimen._18sdp)))

        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(title, 13f, 0xFFFFFFFF.toInt(), R.font.app_font_bold))
        texts.addView(text(body, 11.5f, 0xFF9A99A0.toInt(), R.font.app_font_regular).apply {
            setLineSpacing(px(com.intuit.sdp.R.dimen._2sdp).toFloat(), 1f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._4sdp) })
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = px(com.intuit.sdp.R.dimen._8sdp)
            topMargin = px(com.intuit.sdp.R.dimen._1sdp)
        })
        card.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun emergencyCard(parent: LinearLayout) {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sc_emergency)
            setPadding(px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._10sdp),
                px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._9sdp))
        }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_sc_siren)
            imageTintList = ColorStateList.valueOf(0xFFF27A8E.toInt())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._14sdp), px(com.intuit.sdp.R.dimen._14sdp)))
        head.addView(text("In danger? Call for help now", 14f, 0xFFFFFFFF.toInt(), R.font.app_font_bold),
            LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(com.intuit.sdp.R.dimen._6sdp) })
        c.addView(head)

        val tiles = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("112" to "Emergency", "1930" to "Cyber Fraud", "181" to "Women helpline").forEachIndexed { i, (num, label) ->
            val t = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_sc_emergency_tile)
                setPadding(px(com.intuit.sdp.R.dimen._7sdp), px(com.intuit.sdp.R.dimen._7sdp),
                    px(com.intuit.sdp.R.dimen._5sdp), px(com.intuit.sdp.R.dimen._7sdp))
                contentDescription = "Call $num $label"
                setOnClickListener { dial(num) }
            }
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_cx_phone)
                imageTintList = ColorStateList.valueOf(0xFFE7A9B4.toInt())
            }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._9sdp)))
            top.addView(text(num, 17f, 0xFFFFFFFF.toInt(), R.font.app_font_bold).apply { maxLines = 1 },
                LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(com.intuit.sdp.R.dimen._4sdp) })
            t.addView(top)
            t.addView(text(label, 10.5f, 0xFFE3C3CA.toInt(), R.font.app_font_regular).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._5sdp) })
            tiles.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (i > 0) marginStart = px(com.intuit.sdp.R.dimen._6sdp)
            })
        }
        c.addView(tiles, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._9sdp) })
        parent.addView(c, LinearLayout.LayoutParams(-1, -2))
    }

    private fun valuePill(s: String) = text(s, 11f, 0xFFE4E3E8.toInt(), R.font.app_font_medium).apply {
        setBackgroundResource(R.drawable.bg_sc_value_pill)
        setPadding(px(com.intuit.sdp.R.dimen._6sdp), px(com.intuit.sdp.R.dimen._3sdp),
            px(com.intuit.sdp.R.dimen._6sdp), px(com.intuit.sdp.R.dimen._3sdp))
        maxLines = 1
    }

    /** Count in a small dark circle; hidden (alpha 0, same space) until the server answers. */
    private fun countBadge() = text("0", 10.5f, 0xFFFFFFFF.toInt(), R.font.app_font_bold).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF2C2B32.toInt()) }
        minWidth = px(com.intuit.sdp.R.dimen._15sdp)
        minHeight = px(com.intuit.sdp.R.dimen._15sdp)
        alpha = 0f
    }

    private fun settingsSwitch() = SwitchCompat(ctx).apply {
        setThumbResource(R.drawable.cs_switch_thumb)
        setTrackResource(R.drawable.cs_switch_track)
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = px(com.intuit.sdp.R.dimen._4sdp) }
    }

    /** Not live on the backend yet: says so and goes back off, so nothing pretends to be saved. */
    private fun demoSwitch(what: String) = settingsSwitch().apply {
        setOnCheckedChangeListener { b, on ->
            if (on) {
                b.isChecked = false
                comingSoon(what)
            }
        }
    }

    private fun comingSoon(what: String) =
        Toast.makeText(ctx, "$what is coming soon", Toast.LENGTH_SHORT).show()

    private fun dial(number: String) {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
        } catch (_: Exception) {
            Toast.makeText(ctx, "No phone app found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(ctx, "No browser found", Toast.LENGTH_SHORT).show()
        }
    }
}
