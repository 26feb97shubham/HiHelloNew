package com.app.hihlo.ui.chat.bottom_sheet

import android.app.Dialog
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.app.hihlo.R
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gift sheet, the same from every screen (Ajay screenshots 2026-12-27 and 2026-12-28, grey theme): creator header, one-line message, coin
 * balance + Add, 4-column gift grid, quantity stepper and "Send {gift} · {total} coins".
 * Send with too few coins shows "Not enough coins" right here ([showNotEnough]); the confirm
 * popup only comes when the balance covers the gift.
 * Built in code. Creator details come from [setCreator] (optional).
 * Opens fully expanded to its content height (no peek, no scroll); scrolls only on screens too short for it.
 * [onCoinsSelected] gets the total coins (price x quantity), same as before.
 */
class SendCoinsBottomSheetFragment(val totalAvailableCoins: Int?) : BottomSheetDialogFragment() {

    var onCoinsSelected: ((RechargePackageListResponse.Payload) -> Unit)? = null
    var onBottomSheetDismissed: (() -> Unit)? = null

    private var creatorName: String = ""
    private var creatorImage: String? = null
    private var creatorVerified = false
    private var creatorLocation: String = ""

    fun setCreator(name: String?, image: String?, verified: Boolean, city: String?, country: String?) {
        creatorName = name.orEmpty()
        creatorImage = image
        creatorVerified = verified
        // "Abhayapuri, INDIA" -> "Abhayapuri, India" (Ajay rule, PR 127).
        creatorLocation = com.app.hihlo.utils.PlaceName.cityCountry(city, country)
    }

    private data class Gift(val emoji: String, val name: String, val price: Int)

    private val gifts = listOf(
        Gift("🌹", "Rose", 1), Gift("❤️", "Heart", 5),
        Gift("🍫", "Chocolate", 10), Gift("☕", "Coffee", 20),
        Gift("🧸", "Teddy", 50), Gift("💐", "Bouquet", 100),
        Gift("🎂", "Cake", 200), Gift("💎", "Diamond", 500),
        Gift("👑", "Crown", 1000), Gift("🚀", "Rocket", 2000),
        Gift("🏰", "Castle", 5000), Gift("🌟", "Superstar", 10000)
    )

    private var selected = 0
    private var qty = 1

    /** What is being sent, for the gift card in the chat. */
    val giftName: String get() = gifts[selected].name
    val giftQuantity: Int get() = qty

    private val cards = mutableListOf<LinearLayout>()
    private val prices = mutableListOf<TextView>()
    private lateinit var tvQty: TextView
    private lateinit var tvBalance: TextView
    private lateinit var btnSend: TextView

    private val RED = Color.parseColor("#FF3358")
    private val GREY = Color.parseColor("#9A9AA3")
    // Measured on Ajay's gift sheet screenshots (2026-12-27).
    private val SHEET = Color.parseColor("#1B1A1F")
    private val CARD = Color.parseColor("#26272C")
    private val LIGHT_GREY = Color.parseColor("#AEAEB4")

    private val PIN = Color.parseColor("#97969C")
    /** Thin line around every tile and the stepper. */
    private val LINE = Color.parseColor("#55545A")

    /** Coins the user has; null = not known yet, then the server decides. */
    private var balance: Int? = totalAvailableCoins
    private var balanceJob: Job? = null

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
    private fun round(color: Int, r: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat()
        if (stroke > 0) setStroke(stroke, strokeColor)
    }
    private fun text(t: String, sp: Float, color: Int = Color.WHITE, bold: Boolean = false, medium: Boolean = false, semi: Boolean = false) = TextView(requireContext()).apply {
        text = t; setTextColor(color); textSize = sp
        typeface = resources.getFont(when {
            bold -> R.font.app_font_bold
            semi -> R.font.app_font_semibold
            medium -> R.font.app_font_medium
            else -> R.font.app_font_regular
        })
    }

    /** The grey button look of the theme: light at the top, thin light edge. */
    private fun greyButton(r: Float, edge: Int) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Color.parseColor("#4A4E59"), Color.parseColor("#292C33"))
    ).apply { cornerRadius = dp(r).toFloat(); setStroke(dp(1f), edge) }

    /** The chosen gift: soft red at the top, fading down, thin light edge. */
    private fun chosenTile() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Color.parseColor("#5F3542"), Color.parseColor("#33252B"))
    ).apply { cornerRadius = dp(17f).toFloat(); setStroke(dp(1f), Color.parseColor("#A9A5AE")) }

    private fun outlined(r: Float) = round(CARD, r, dp(0.7f).coerceAtLeast(1), LINE)

    private fun shortNumber(n: Int): String = when {
        n >= 1000 && n % 1000 == 0 -> "${n / 1000}K"
        n >= 1000 -> String.format("%.1fK", n / 1000f)
        else -> n.toString()
    }

    private fun coinsLabel(n: Int): String = if (n == 1) "1 coin" else "${shortNumber(n)} coins"

    /** Asks the server for the balance: on open and on return from buying coins. */
    override fun onStart() {
        super.onStart()
        val token = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken ?: return
        balanceJob?.cancel()
        balanceJob = lifecycleScope.launch {
            try {
                val res = ApiRepository().coinDetailsApi("Bearer $token")
                if (res.status == 1) {
                    balance = res.payload.coins
                    tvBalance.text = res.payload.coins.toString()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Offline: the last known balance stays.
            }
        }
    }

    private var checking = false

    /** Send: the confirm popup, or "Not enough coins" here when the balance is too low. */
    private fun onSend() {
        if (checking) return
        val lacking = { balance?.let { gifts[selected].price * qty - it } ?: 0 }
        if (lacking() <= 0) return showConfirm()
        checking = true
        lifecycleScope.launch {
            // Coins may just have been bought: wait shortly for the fresh balance.
            withTimeoutOrNull(3000) { balanceJob?.join() }
            checking = false
            if (!isAdded || dialog?.isShowing != true) return@launch
            val more = lacking()
            if (more > 0) showNotEnough(more) else showConfirm()
        }
    }

    private fun openBuyCoins() {
        try {
            // Straight to the Buy Coins sheet on the Wallet page (Ajay 2026-12-19).
            startActivity(Intent(requireContext(), com.app.hihlo.ui.profile.activity.RechargeCoinsActivity::class.java)
                .putExtra(com.app.hihlo.ui.profile.activity.RechargeCoinsActivity.EXTRA_OPEN_BUY_COINS, true))
        } catch (_: Exception) {}
    }

    /** "Not enough coins" over the middle of the sheet (Ajay screenshot 2026-12-27). */
    private fun showNotEnough(more: Int) {
        val ctx = requireContext()
        val popup = Dialog(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = round(CARD, 21f, dp(0.7f).coerceAtLeast(1), Color.parseColor("#404147"))
            setPadding(dp(11f), dp(10.7f), dp(11f), dp(11.5f))
            isClickable = true
        }
        box.addView(ImageView(ctx).apply { setImageResource(R.drawable.coin_icon) },
            LinearLayout.LayoutParams(dp(43f), dp(43f)))
        box.addView(text("Not enough coins", 17.1f, semi = true).apply { gravity = Gravity.CENTER; includeFontPadding = false },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3f) })
        val count = String.format(java.util.Locale.US, "%,d", more)
        val line = text("You need $count more ${if (more == 1) "coin" else "coins"}.", 14.05f, Color.parseColor("#BEBFC4"))
            .apply { gravity = Gravity.CENTER; includeFontPadding = false }
        box.addView(line, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4f) })
        val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(label: String, back: GradientDrawable, onTap: () -> Unit) = text(label, 14.4f, semi = true).apply {
            gravity = Gravity.CENTER; maxLines = 1; background = back
            setOnClickListener { popup.dismiss(); onTap() }
        }
        buttons.addView(button("Cancel", round(Color.parseColor("#33363D"), 18f)) {}, LinearLayout.LayoutParams(0, dp(36f), 1f))
        buttons.addView(button("Add coins", greyButton(18f, Color.parseColor("#6C6F78"))) { openBuyCoins() },
            LinearLayout.LayoutParams(0, dp(36f), 1f).apply { marginStart = dp(7.3f) })
        box.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(13f) })

        // Full-screen window, so the card can sit in the middle of the sheet on every phone.
        val screen = FrameLayout(ctx).apply { setOnClickListener { popup.dismiss() } }
        val width = maxOf(dp(207f), line.paint.measureText(line.text.toString()).toInt() + dp(40f))
        screen.addView(box, FrameLayout.LayoutParams(minOf(width, resources.displayMetrics.widthPixels - dp(32f)), -2, Gravity.CENTER))
        val sheet = view
        screen.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (sheet == null || !sheet.isAttachedToWindow) return@addOnLayoutChangeListener
            val at = IntArray(2)
            sheet.getLocationOnScreen(at)
            val sheetMiddle = at[1] + sheet.height / 2f + dp(4f)
            screen.getLocationOnScreen(at)
            box.translationY = sheetMiddle - (at[1] + screen.height / 2f)
        }
        popup.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        popup.setContentView(screen)
        popup.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.59f)
        }
        popup.show()
        notEnough = popup
    }

    private var notEnough: Dialog? = null

    override fun onDestroyView() {
        notEnough?.dismiss()
        notEnough = null
        super.onDestroyView()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        // Ajay 2026-12-12: open fully, no half/peek state. The sheet is exactly as tall as its
        // content (fitToContents), so there is nothing to drag up or scroll on a normal phone.
        dialog.behavior.apply {
            isFitToContents = true
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.window?.setDimAmount(0.47f)
        dialog.setOnShowListener {
            dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
                sheet.setBackgroundColor(Color.TRANSPARENT)
                BottomSheetBehavior.from(sheet).apply {
                    isFitToContents = true
                    skipCollapsed = true
                    // Peek = full content height, so even a collapse lands on the full sheet.
                    sheet.post { if (sheet.height > 0) peekHeight = sheet.height }
                    state = BottomSheetBehavior.STATE_EXPANDED
                    // Re-check the nav bar gap once the sheet has settled (open or after a drag).
                    addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
                        override fun onStateChanged(bottomSheet: View, newState: Int) {
                            if (newState == BottomSheetBehavior.STATE_EXPANDED) bottomSheet.post { navFix?.invoke() }
                        }
                        override fun onSlide(bottomSheet: View, slideOffset: Float) {}
                    })
                }
                sheet.post { navFix?.invoke() }
            }
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        // Root = [body (scrolls only if needed)] + [footer, always visible].
        // Normal phones: root wraps all content, no scroll. Only when the content is taller than
        // the screen (very small phone, big font / display zoom) is it capped to the space below
        // the status bar; then only the body scrolls and the stepper + Send button stay on screen.
        val root = object : LinearLayout(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                val mode = View.MeasureSpec.getMode(heightMeasureSpec)
                val size = View.MeasureSpec.getSize(heightMeasureSpec)
                val top = androidx.core.view.ViewCompat.getRootWindowInsets(this)
                    ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
                // Nav bar space this sheet adds as bottom padding (see keepAboveNavBar) is already
                // in paddingBottom, so the cap only needs the status bar.
                val avail = size - top - dp(8f)
                if (mode != View.MeasureSpec.UNSPECIFIED && avail > 0 && measuredHeight > avail) {
                    super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(avail, View.MeasureSpec.EXACTLY))
                }
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(SHEET)
                val r = dp(24f).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(dp(16f), dp(6.3f), dp(16f), dp(9f))
        }
        root.addView(View(ctx).apply { background = round(Color.parseColor("#6E6D72"), 1.2f) },
            LinearLayout.LayoutParams(dp(36f), dp(2.4f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val scroll = androidx.core.widget.NestedScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
            addView(body, FrameLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(9f) })

        // Header: 40dp round photo (plain, no ring: Ajay 2026-12-13), name + blue tick,
        // "City, Country", round 32dp X on the right.
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val avatar = ImageView(ctx)
        Glide.with(this).load(creatorImage).placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder).circleCrop().into(avatar)
        header.addView(avatar, LinearLayout.LayoutParams(dp(40f), dp(40f)))

        val who = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nameRow.addView(text(creatorName.ifBlank { "Creator" }, 15.9f, semi = true).apply {
            includeFontPadding = false; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(-2, -2))
        if (creatorVerified) nameRow.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_verified_badge) },
            LinearLayout.LayoutParams(dp(14.2f), dp(14.2f)).apply { marginStart = dp(2.2f) })
        who.addView(nameRow)
        if (creatorLocation.isNotBlank()) {
            val place = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            // The pin fills only the middle of its box, so the box starts left of the name.
            place.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_location_pin); setColorFilter(PIN) },
                LinearLayout.LayoutParams(dp(13f), dp(13f)).apply { marginStart = dp(-2.7f) })
            place.addView(text(creatorLocation, 12.35f, LIGHT_GREY).apply {
                includeFontPadding = false; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(0.4f) })
            who.addView(place, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(1.6f) })
        }
        header.addView(who, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(11f); marginEnd = dp(8f) })
        header.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_gs_close)
            contentDescription = "Close"
            background = round(CARD, 16f)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(dp(32f), dp(32f)))
        body.addView(header)

        // One-line message pill with the app's gift icon.
        val info = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(CARD, 18f)
            minimumHeight = dp(36f)
            setPadding(dp(12.5f), dp(4f), dp(12f), dp(4f))
        }
        info.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_gift_box) }, LinearLayout.LayoutParams(dp(19.5f), dp(19.5f)))
        info.addView(text("Send a gift to support this creator", 14.25f, medium = true).apply { includeFontPadding = false },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8.5f) })
        body.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10.7f) })

        // Choose a gift + balance
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(text("Choose a gift", 16.75f, semi = true).apply { includeFontPadding = false }, LinearLayout.LayoutParams(0, -2, 1f))
        val chip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(CARD, 15f)
            setPadding(dp(8.3f), 0, dp(4f), 0)
        }
        chip.addView(ImageView(ctx).apply { setImageResource(R.drawable.coin_icon) }, LinearLayout.LayoutParams(dp(17f), dp(17f)))
        tvBalance = text("${balance ?: 0}", 14.1f, semi = true).apply { includeFontPadding = false; setPadding(dp(5f), 0, dp(9.5f), 0) }
        chip.addView(tvBalance)
        chip.addView(ImageView(ctx).apply {
            background = round(Color.parseColor("#4E525D"), 11f)
            setImageResource(R.drawable.ic_gs_plus)
            contentDescription = "Add coins"
            setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
            setOnClickListener { openBuyCoins() }
        }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
        row.addView(chip, LinearLayout.LayoutParams(-2, dp(30f)))
        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(11.7f) })

        // Grid: 4 equal tiles per row. Plain weighted LinearLayout rows instead of a GridLayout
        // (Ajay 2026-12-13): GridLayout could leave a tile at its wrap width, so the name and coin
        // row sat at the side. Each tile now fills its column and name + coin row are centred.
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        var gridRow: LinearLayout? = null
        gifts.forEachIndexed { i, g ->
            if (i % 4 == 0) {
                gridRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                grid.addView(gridRow, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = dp(7.3f) })
            }
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(3f), dp(7f), dp(3f), dp(8f))
                setOnClickListener { selected = i; refresh() }
            }
            card.addView(text(g.emoji, 20f).apply { gravity = Gravity.CENTER; includeFontPadding = false },
                LinearLayout.LayoutParams(-1, dp(38f)))
            card.addView(text(g.name, 12.9f, medium = true).apply {
                includeFontPadding = false; maxLines = 1; gravity = Gravity.CENTER
                // A long name ("Chocolate") shrinks with a big phone font instead of being cut.
                val space = (resources.displayMetrics.widthPixels - dp(32f + 3 * 7.3f)) / 4 - dp(6f) - 1
                val wide = paint.measureText(g.name)
                if (wide > space) setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize * space / wide * 0.98f)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(1.5f) })
            val price = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            price.addView(ImageView(ctx).apply { setImageResource(R.drawable.coin_icon) }, LinearLayout.LayoutParams(dp(15.5f), dp(15.5f)))
            val number = text(shortNumber(g.price), 13f, LIGHT_GREY).apply { includeFontPadding = false; maxLines = 1 }
            price.addView(number, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(2.7f) })
            card.addView(price, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2.5f) })
            cards += card; prices += number
            gridRow!!.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply { if (i % 4 > 0) marginStart = dp(7.3f) })
        }
        body.addView(grid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10.3f) })

        // Footer
        val footer = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val stepper = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = outlined(23f)
        }
        fun step(icon: Int, label: String, by: Int) = ImageView(ctx).apply {
            setImageResource(icon); scaleType = ImageView.ScaleType.CENTER; contentDescription = label
            setOnClickListener { val n = qty + by; if (n in 1..99) { qty = n; refresh() } }
        }
        tvQty = text("1", 16.4f, semi = true).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        stepper.addView(step(R.drawable.ic_gs_minus, "Less", -1), LinearLayout.LayoutParams(dp(41f), dp(46f)))
        stepper.addView(tvQty, LinearLayout.LayoutParams(dp(22f), dp(46f)))
        stepper.addView(step(R.drawable.ic_gs_plus, "More", 1), LinearLayout.LayoutParams(dp(41f), dp(46f)))
        footer.addView(stepper)
        btnSend = text("", 15.85f, semi = true).apply {
            gravity = Gravity.CENTER; background = greyButton(23f, Color.parseColor("#62656E")); maxLines = 1
            includeFontPadding = false
            setPadding(dp(11f), 0, dp(11f), 0)
            // Long lines ("Send Chocolate · 990 coins") on narrow phones shrink instead of being cut.
            val full = textSize.toInt()
            setAutoSizeTextTypeUniformWithConfiguration(minOf(full * 6 / 10, dp(8f)), full, 1, TypedValue.COMPLEX_UNIT_PX)
            setOnClickListener { onSend() }
        }
        footer.addView(btnSend, LinearLayout.LayoutParams(0, dp(46f), 1f).apply { marginStart = dp(10.2f) })
        root.addView(footer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(13.7f) })

        keepAboveNavBar(root, dp(9f))
        refresh()
        return root
    }

    /** Re-runs the nav bar check from [keepAboveNavBar] (called when the sheet settles). */
    private var navFix: (() -> Unit)? = null

    /**
     * Ajay 2026-12-13: the sheet must open fully ABOVE the phone's navigation bar (3-button or
     * gesture). targetSdk 36 makes the dialog window edge-to-edge, so the sheet can be laid out
     * behind the system buttons. After every layout, measure how far the sheet's bottom reaches
     * into the nav bar area and add exactly that much bottom padding: the stepper + Send row then
     * sits right above the buttons, and the sheet's own dark colour fills the strip behind them
     * (Instagram style). Where the window already stops above the nav bar the overlap is 0 and
     * nothing changes. Bottom-anchored, so the overlap does not change with the padding (no loop).
     */
    private fun keepAboveNavBar(root: View, basePadBottom: Int) {
        val apply: () -> Unit = {
            val nav = androidx.core.view.ViewCompat.getRootWindowInsets(root)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            val loc = IntArray(2)
            root.getLocationInWindow(loc)
            val windowH = root.rootView.height
            val overlap = if (nav > 0 && windowH > 0) (loc[1] + root.height - (windowH - nav)).coerceIn(0, nav) else 0
            val want = basePadBottom + overlap
            if (root.paddingBottom != want) root.setPadding(root.paddingLeft, root.paddingTop, root.paddingRight, want)
        }
        navFix = apply
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets -> root.post { apply() }; insets }
        // Posted: never change padding in the middle of a layout pass.
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> root.post { apply() } }
    }

    /** Gift confirm popup (Ajay design 2026-12-12). Send Gift -> same send path as before. */
    private fun showConfirm() {
        val ctx = requireContext()
        val g = gifts[selected]
        val total = g.price * qty
        val balance = balance ?: 0
        val YELLOW = Color.parseColor("#FFC845")
        val dialog = android.app.Dialog(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = round(Color.parseColor("#232227"), 18f)
            setPadding(dp(14f), dp(18f), dp(14f), dp(14f))
        }
        box.addView(text(g.emoji, 24f).apply {
            gravity = Gravity.CENTER; includeFontPadding = false
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(64, 255, 51, 88)) }
        }, LinearLayout.LayoutParams(dp(50f), dp(50f)))
        box.addView(text("Send a ${g.name}?", 15.5f, bold = true).apply { setPadding(0, dp(10f), 0, 0) })
        box.addView(text("Appreciate their work and support their creative journey", 12f, Color.parseColor("#B4B4BA")).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(4f), 0, 0)
        })
        // Creator card
        val cc = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(Color.parseColor("#2B2A30"), 12f); setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
        }
        val ring = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(RED, Color.parseColor("#3B5BFF"))).apply { shape = GradientDrawable.OVAL }
            setPadding(dp(1.5f), dp(1.5f), dp(1.5f), dp(1.5f))
        }
        val av = ImageView(ctx); ring.addView(av, FrameLayout.LayoutParams(-1, -1))
        Glide.with(this).load(creatorImage).placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder).circleCrop().into(av)
        cc.addView(ring, LinearLayout.LayoutParams(dp(30f), dp(30f)))
        val cw = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val nr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nr.addView(text(creatorName.ifBlank { "Creator" }, 12.5f, bold = true).apply { maxLines = 1 })
        if (creatorVerified) nr.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_verified_badge) },
            LinearLayout.LayoutParams(dp(12f), dp(12f)).apply { marginStart = dp(3f) })
        cw.addView(nr)
        if (creatorLocation.isNotBlank()) {
            val lr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            lr.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_location_pin); setColorFilter(GREY) },
                LinearLayout.LayoutParams(dp(10f), dp(10f)))
            lr.addView(text(creatorLocation, 10.5f, GREY).apply { setPadding(dp(3f), 0, 0, 0) })
            cw.addView(lr)
        }
        cc.addView(cw, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8f) })
        box.addView(cc, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12f) })
        // Summary
        val sum = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = round(Color.parseColor("#2B2A30"), 12f); setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
        }
        fun row(label: String, value: String, color: Int = Color.WHITE) {
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2f), 0, dp(2f)) }
            r.addView(text(label, 12f, Color.parseColor("#B4B4BA")), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(text(value, 12f, color, bold = true))
            sum.addView(r)
        }
        row("Gift", "${g.emoji} ${g.name}")
        row("Amount", "\u2B50 ${coinsLabel(total)}", YELLOW)
        row("Balance after", "\u2B50 ${coinsLabel((balance - total).coerceAtLeast(0))}")
        box.addView(sum, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f) })
        // Buttons
        val btns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(text("Cancel", 13.5f, bold = true).apply {
            gravity = Gravity.CENTER; background = round(Color.parseColor("#2E2F33"), 10f)
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(0, dp(38f), 1f))
        btns.addView(text("Send Gift", 13.5f, bold = true).apply {
            gravity = Gravity.CENTER; background = round(RED, 10f)
            setOnClickListener {
                dialog.dismiss()
                val payload = RechargePackageListResponse.Payload(
                    base_price = "0", coins = total, final_price = "0", gst_rate = "0", id = total, is_most_popular = 0
                )
                // Success popup (CoinsSentPopup) shows these once the send API succeeds.
                com.app.hihlo.utils.CoinsSentPopup.arm(total, creatorName, creatorImage)
                com.app.hihlo.utils.CommonUtils.autoConfirmNext = true
                onCoinsSelected?.invoke(payload)
                com.app.hihlo.utils.CommonUtils.autoConfirmNext = false
                if (isAdded) dismissAllowingStateLoss()
            }
        }, LinearLayout.LayoutParams(0, dp(38f), 1f).apply { marginStart = dp(8f) })
        box.addView(btns, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14f) })

        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setContentView(box)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(dp(262f), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    private fun refresh() {
        cards.forEachIndexed { i, c ->
            val sel = i == selected
            c.background = if (sel) chosenTile() else outlined(17f)
            prices[i].setTextColor(if (sel) Color.parseColor("#EDEDF0") else LIGHT_GREY)
        }
        tvQty.text = qty.toString()
        val g = gifts[selected]
        // The chosen gift's own picture first, a little bigger than the words.
        btnSend.text = SpannableString("${g.emoji} Send ${g.name} · ${coinsLabel(g.price * qty)}").apply {
            setSpan(RelativeSizeSpan(1.2f), 0, g.emoji.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            // Emoji already carry some air at their sides: a slightly narrower space is enough.
            setSpan(RelativeSizeSpan(0.8f), g.emoji.length, g.emoji.length + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        btnSend.contentDescription = "Send ${g.name}, ${coinsLabel(g.price * qty)}"
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onBottomSheetDismissed?.invoke()
    }
}
