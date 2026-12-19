package com.app.hihlo.ui.profile.fragment

import android.app.Activity
import android.util.Log
import android.widget.Toast
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.ui.signUpToHome.LoginPayload
import com.razorpay.Checkout
import org.json.JSONObject

/**
 * A screen that can show [BuyCoinsBottomSheet] (Wallet page, Transaction History). The screen
 * keeps the pack list and the selected pack, and is the Razorpay PaymentResultListener, so the
 * payment result and the add-coins call stay on the screen, not on the sheet.
 */
interface BuyCoinsHost {
    /** Coins of the selected pack, e.g. "25"; empty until a pack is chosen. */
    var selectedCoins: String

    /** Packs to show: the server list once loaded, else [CoinPayment.DEFAULT_PACKAGES]. */
    fun currentPackages(): List<RechargePackageListResponse.Payload>

    /** Start the Razorpay payment for [selectedCoins]. */
    fun startCoinPayment()
}

/** Coin packs + Razorpay checkout shared by every [BuyCoinsHost]. 1 coin = Rs 1. */
object CoinPayment {

    val DEFAULT_PACKAGES: List<RechargePackageListResponse.Payload> =
        listOf(25, 50, 100, 250, 500, 1000, 2500, 5000, 10000, 15000, 20000, 50000).map { coinsCount ->
            RechargePackageListResponse.Payload(
                base_price = "$coinsCount",
                coins = coinsCount,
                final_price = "$coinsCount",
                gst_rate = "18.00",
                id = coinsCount,
                is_most_popular = if (coinsCount == 100) 1 else 0
            )
        }

    /** Server packs when it sends a full list (6 or more), else the default packs. */
    fun packagesOrDefault(api: List<RechargePackageListResponse.Payload>?): List<RechargePackageListResponse.Payload> =
        if (!api.isNullOrEmpty() && api.size >= 6) api else DEFAULT_PACKAGES

    /** Opens Razorpay; the result arrives in the activity's PaymentResultListener. */
    fun open(activity: Activity, selectedCoins: String, login: LoginPayload?) {
        val checkout = Checkout()
        val razorPayId = login?.RAZOR_PAY_DETAILS?.RAZOR_PAYID.takeIf { !it.isNullOrBlank() }
            ?: "rzp_test_b3OUKR1FfVBM3j"
        checkout.setKeyID(razorPayId)

        try {
            val coinCount = selectedCoins.toLongOrNull() ?: 50L
            val amountInPaise = coinCount * 100L // 1 Rupee per coin = 100 paise

            val options = JSONObject()
            options.put("name", "HiHlo")
            options.put("description", "Recharge $coinCount Coins")
            options.put("theme.color", "#EA4359")
            options.put("currency", "INR")
            options.put("amount", amountInPaise.toString()) // Amount in paise

            val prefill = JSONObject()
            prefill.put("email", login?.email.takeIf { !it.isNullOrBlank() } ?: "user@hihlo.com")
            prefill.put("contact", login?.phone.takeIf { !it.isNullOrBlank() } ?: "9999999999")
            options.put("prefill", prefill)

            checkout.open(activity, options)
        } catch (e: Exception) {
            e.printStackTrace()
            Log.i("TAG", "startPayment: " + e.message)
            Toast.makeText(activity, "Error in payment: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
