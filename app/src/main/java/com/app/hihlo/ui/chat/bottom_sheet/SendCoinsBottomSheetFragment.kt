package com.app.hihlo.ui.chat.bottom_sheet

import android.app.Dialog
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.app.hihlo.R
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Gift sheet (Ajay design 2026-12-12; header + message box per screenshot 2026-12-13): creator header, message box, coin balance + Add,
 * 4-column gift grid, quantity stepper and "Send {gift} · {total} coins".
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
    private val circles = mutableListOf<View>()
    private lateinit var tvQty: TextView
    private lateinit var btnSend: TextView

    private val RED = Color.parseColor("#FF3358")
    private val GREY = Color.parseColor("#9A9AA3")
    // Location + support line grey, measured on Ajay's gift sheet screenshot (2026-12-13).
    private val LIGHT_GREY = Color.parseColor("#C4C3C8")

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
    private fun round(color: Int, r: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat()
        if (stroke > 0) setStroke(stroke, strokeColor)
    }
    private fun text(t: String, sp: Float, color: Int = Color.WHITE, bold: Boolean = false, medium: Boolean = false) = TextView(requireContext()).apply {
        text = t; setTextColor(color); textSize = sp
        typeface = resources.getFont(when {
            bold -> R.font.app_font_bold
            medium -> R.font.app_font_medium
            else -> R.font.app_font_regular
        })
    }

    private fun coinsLabel(n: Int): String {
        val num = when {
            n >= 1000 && n % 1000 == 0 -> "${n / 1000}K"
            n >= 1000 -> String.format("%.1fK", n / 1000f)
            else -> n.toString()
        }
        return if (n == 1) "1 coin" else "$num coins"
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
                setColor(Color.parseColor("#1A1A1E"))
                val r = dp(22f).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(dp(16f), dp(5f), dp(16f), dp(16f))
        }
        // Drag handle (Ajay screenshot 2026-12-13): 20 x 3dp grey pill, 5dp below the sheet top.
        root.addView(View(ctx).apply { background = round(Color.parseColor("#525157"), 1.5f) },
            LinearLayout.LayoutParams(dp(20f), dp(3f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val scroll = androidx.core.widget.NestedScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
            addView(body, FrameLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(13.5f) })

        // Header (Ajay screenshot 2026-12-13): 40dp round avatar (plain, no ring: Ajay 2026-12-13),
        // name + blue tick, pin + "City, Country", round 30dp X on the right.
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val avatar = ImageView(ctx)
        Glide.with(this).load(creatorImage).placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder).circleCrop().into(avatar)
        header.addView(avatar, LinearLayout.LayoutParams(dp(40f), dp(40f)))

        val who = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nameRow.addView(text(creatorName.ifBlank { "Creator" }, 15f, bold = true).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(-2, -2))
        if (creatorVerified) nameRow.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_verified_badge) },
            LinearLayout.LayoutParams(dp(13.5f), dp(13.5f)).apply { marginStart = dp(4f) })
        who.addView(nameRow)
        if (creatorLocation.isNotBlank()) {
            val loc = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            loc.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_location_pin); setColorFilter(LIGHT_GREY) },
                LinearLayout.LayoutParams(dp(10f), dp(10f)))
            loc.addView(text(creatorLocation, 11f, LIGHT_GREY).apply {
                setPadding(dp(4f), 0, 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            who.addView(loc, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2f) })
        }
        header.addView(who, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(11f); marginEnd = dp(8f) })
        header.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_close); setColorFilter(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#2B2A30")) }
            setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(dp(30f), dp(30f)))
        body.addView(header)

        // Message box (Ajay screenshot 2026-12-13): pink gift in a muted pink circle, bold title,
        // grey line and a white "Thank you" line with a small pink heart. Texts exactly as shown.
        val info = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP
            background = round(Color.parseColor("#242328"), 14f)
            setPadding(dp(8f), dp(6f), dp(12f), dp(12f))
        }
        info.addView(FrameLayout(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#4A1E2D")) }
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_gift_filled_pink) },
                FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { topMargin = dp(3f) })
        val lines = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        lines.addView(text("Send a gift to support this creator", 11.5f, bold = true))
        lines.addView(text("Your support helps them create better content.", 9f, LIGHT_GREY))
        val thanks = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        thanks.addView(text("Thank you for your support!", 9f, medium = true))
        thanks.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_heart_filled_pink) },
            LinearLayout.LayoutParams(dp(7.5f), dp(7.5f)).apply { marginStart = dp(4.5f) })
        lines.addView(thanks, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2f) })
        info.addView(lines, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6f) })
        body.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16f) })

        // Choose a gift + balance
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(text("Choose a gift", 15f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        val chip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(Color.parseColor("#232328"), 14f)
            setPadding(dp(8f), dp(4f), dp(4f), dp(4f))
        }
        chip.addView(ImageView(ctx).apply { setImageResource(R.drawable.coin_icon) }, LinearLayout.LayoutParams(dp(14f), dp(14f)))
        chip.addView(text("${totalAvailableCoins ?: 0}", 13f, bold = true).apply { setPadding(dp(4f), 0, dp(6f), 0) })
        // Round 20dp red "+" button inside the chip (Ajay 2026-12-12): opens coin purchase.
        chip.addView(FrameLayout(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(RED) }
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_add_plus_white) },
                FrameLayout.LayoutParams(dp(10f), dp(10f), Gravity.CENTER))
            setOnClickListener {
                try {
                    // Straight to the Buy Coins sheet on the Wallet page (Ajay 2026-12-19).
                    startActivity(Intent(ctx, com.app.hihlo.ui.profile.activity.RechargeCoinsActivity::class.java)
                        .putExtra(com.app.hihlo.ui.profile.activity.RechargeCoinsActivity.EXTRA_OPEN_BUY_COINS, true))
                } catch (_: Exception) {}
            }
        }, LinearLayout.LayoutParams(dp(20f), dp(20f)))
        row.addView(chip)
        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f) })

        // Grid: 4 equal tiles per row. Plain weighted LinearLayout rows instead of a GridLayout
        // (Ajay 2026-12-13): GridLayout could leave a tile at its wrap width, so the name and coin
        // row sat at the side. Each tile now fills its column and name + coin row are centred.
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        var gridRow: LinearLayout? = null
        gifts.forEachIndexed { i, g ->
            if (i % 4 == 0) {
                gridRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                grid.addView(gridRow, LinearLayout.LayoutParams(-1, -2))
            }
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4f), dp(10f), dp(4f), dp(10f))
                setOnClickListener { selected = i; refresh() }
            }
            val circle = FrameLayout(ctx)
            circle.addView(text(g.emoji, 20f).apply { gravity = Gravity.CENTER; includeFontPadding = false },
                FrameLayout.LayoutParams(-1, -1))
            card.addView(circle, LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            card.addView(text(g.name, 12.5f).apply {
                setPadding(0, dp(6f), 0, 0); maxLines = 1; isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER
            }, LinearLayout.LayoutParams(-1, -2))
            val price = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            price.addView(ImageView(ctx).apply { setImageResource(R.drawable.coin_icon) }, LinearLayout.LayoutParams(dp(12f), dp(12f)))
            price.addView(text(coinsLabel(g.price), 11.5f, GREY).apply { setPadding(dp(3f), 0, 0, 0); maxLines = 1 })
            card.addView(price, LinearLayout.LayoutParams(-1, -2))
            cards += card; circles += circle
            gridRow!!.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(3f), dp(3f), dp(3f), dp(3f))
            })
        }
        body.addView(grid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f) })

        // Footer
        val footer = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val stepper = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(Color.parseColor("#232328"), 22f)
        }
        val minus = text("−", 18f, bold = true).apply { gravity = Gravity.CENTER; setOnClickListener { if (qty > 1) { qty--; refresh() } } }
        tvQty = text("1", 15f, bold = true).apply { gravity = Gravity.CENTER }
        val plus = text("+", 18f, bold = true).apply { gravity = Gravity.CENTER; setOnClickListener { if (qty < 99) { qty++; refresh() } } }
        stepper.addView(minus, LinearLayout.LayoutParams(dp(36f), dp(44f)))
        stepper.addView(tvQty, LinearLayout.LayoutParams(dp(26f), dp(44f)))
        stepper.addView(plus, LinearLayout.LayoutParams(dp(36f), dp(44f)))
        footer.addView(stepper)
        btnSend = text("", 14.5f, bold = true).apply {
            gravity = Gravity.CENTER; background = round(RED, 22f); maxLines = 1
            setOnClickListener { showConfirm() }
        }
        footer.addView(btnSend, LinearLayout.LayoutParams(0, dp(44f), 1f).apply { marginStart = dp(10f) })
        root.addView(footer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14f) })

        keepAboveNavBar(root, dp(16f))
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
        val balance = totalAvailableCoins ?: 0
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
            c.background = if (sel) round(Color.argb(26, 255, 51, 88), 14f, dp(1.5f), RED)
            else round(Color.parseColor("#232328"), 14f)
            circles[i].background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (sel) Color.argb(64, 255, 51, 88) else Color.parseColor("#2E2E35"))
            }
        }
        tvQty.text = qty.toString()
        val g = gifts[selected]
        btnSend.text = "Send ${g.name} · ${coinsLabel(g.price * qty)}"
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onBottomSheetDismissed?.invoke()
    }
}
