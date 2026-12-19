package com.app.hihlo.ui.profile.activity
import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.marginBelowStatusBar
import androidx.lifecycle.lifecycleScope
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.PersistableBundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.base.BaseActivity
import com.app.hihlo.databinding.ActivityHomeBinding
import com.app.hihlo.databinding.ActivityRechargeCoinsBinding
import com.app.hihlo.model.add_coins.AddCoinsRequest
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.model.wallet_history.WalletHistoryResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.adapter.AdapterRechargeCoins
import com.app.hihlo.ui.profile.adapter.AdapterWalletHistory
import com.app.hihlo.ui.profile.fragment.WithdrawCoinsFragment
import com.app.hihlo.ui.profile.fragment.BuyCoinsBottomSheet
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.profile.adapter.TxnKind
import com.app.hihlo.utils.padForSystemBars
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import com.app.hihlo.ui.profile.view_model.RechargeCoinsViewModel
import com.app.hihlo.ui.profile.view_model.WalletHistoryViewModel
import com.app.hihlo.ui.signUpToHome.LoginPayload
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import com.razorpay.Checkout
import com.razorpay.PaymentResultListener

import org.json.JSONObject


class RechargeCoinsActivity : BaseActivity<ActivityRechargeCoinsBinding>() , PaymentResultListener {
    companion object {
        /** Open the Withdraw page right away (Earnings page "Withdraw" button). */
        const val EXTRA_OPEN_WITHDRAW = "open_withdraw"
        /** Open the Buy Coins sheet right away (e.g. the "+" next to the balance in the gift sheet). */
        const val EXTRA_OPEN_BUY_COINS = "open_buy_coins"
        /** Wallet page shows the latest few rows; "See all" opens the full Transaction History. */
        private const val WALLET_HISTORY_ROWS = 5
    }


//    private  lateinit var binding: ActivityRechargeCoinsBinding

    private val viewModel: WalletHistoryViewModel by viewModels()
    private val viewModelRecharge: RechargeCoinsViewModel by viewModels()

    var selectedCoins = ""
    /** Pack list for the Buy Coins sheet; null until recharge-packages answers. */
    private var packages: List<RechargePackageListResponse.Payload>? = null

    var currentCoins: Int?=null
    var loginResponse: LoginPayload?=null
    private val defaultPackages = listOf(25, 50, 100, 250, 500, 1000, 2500, 5000, 10000, 15000, 20000, 50000).map { coinsCount ->
        RechargePackageListResponse.Payload(
            base_price = "$coinsCount",
            coins = coinsCount,
            final_price = "$coinsCount",
            gst_rate = "18.00",
            id = coinsCount,
            is_most_popular = if (coinsCount == 100) 1 else 0
        )
    }

    override fun getLayoutId(): Int {
        return R.layout.activity_recharge_coins // Ensure this points to the correct layout resource
    }
    override fun onResume() {
        super.onResume()

        this?.window?.let { window ->
            // Explicit black nav bar
            window.navigationBarColor = ContextCompat.getColor(this, R.color.black_1c1c1c)

            // Force nav buttons white
            WindowInsetsControllerCompat(window, window.decorView)
                .isAppearanceLightNavigationBars = false
        }
        setObserver()

    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.headerLayout.marginBelowStatusBar(binding.headerLayout.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._37sdp)))
        // Buy Coins button stays above the phone's nav buttons on every phone.
        binding.buyBar.padForSystemBars(top = false, bottom = true)
//        binding = ActivityRechargeCoinsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        loginResponse = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)?.payload ?: LoginPayload()
        Log.i("TAG", "onCreate loginResponse: "+loginResponse)
        onClick()
        binding.withdraw.isVisible = loginResponse?.isCreator==1
        viewModel.hitWalletHistoryDataApi("Bearer "+ loginResponse?.authToken)
        viewModelRecharge.hitRechargeCoinsApi()
        // Earnings page "Withdraw": open the Withdraw page straight away; Back from it closes
        // this screen too, so the user lands on Earnings again.
        if (intent.getBooleanExtra(EXTRA_OPEN_WITHDRAW, false) && savedInstanceState == null) {
            openWithdraw(intent.getIntExtra("totalCoins", 0))
            supportFragmentManager.addOnBackStackChangedListener {
                if (supportFragmentManager.backStackEntryCount == 0) finish()
            }
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_BUY_COINS, false) && savedInstanceState == null) {
            binding.root.post { openBuyCoins() }
        }
    }

    private fun openWithdraw(coins: Int) {
        val fragment = WithdrawCoinsFragment()
        val bundle = Bundle()
        bundle.putInt("totalCoins", coins)
        fragment.arguments = bundle

        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment)
            .addToBackStack(null)
            .commit()
    }

    
    private fun onClick() {
        binding.withdraw.setOnClickListener { openWithdraw(currentCoins ?: 0) }
        binding.backButton.setOnClickListener {
            onBackPressed()
        }
        // Ajay 2026-12-19: the Wallet page shows only the wallet; the bottom "Buy Coins" button
        // opens the coin pack sheet, where the payment starts.
        binding.btnBuyCoins.setOnClickListener { openBuyCoins() }
        // History button and "See all" open the full Transaction History page.
        val openHistory = View.OnClickListener {
            startActivity(Intent(this, TransactionHistoryActivity::class.java))
        }
        binding.historyButton.setOnClickListener(openHistory)
        binding.tvSeeAll.setOnClickListener(openHistory)
    }

    private fun openBuyCoins() {
        if (isFinishing || supportFragmentManager.isStateSaved) return
        if (supportFragmentManager.findFragmentByTag(BuyCoinsBottomSheet.TAG) != null) return
        BuyCoinsBottomSheet().show(supportFragmentManager, BuyCoinsBottomSheet.TAG)
    }

    /** Packs for the Buy Coins sheet: the server list once loaded, else the default packs. */
    fun currentPackages(): List<RechargePackageListResponse.Payload> = packages ?: defaultPackages

    private fun setPackages(list: List<RechargePackageListResponse.Payload>) {
        packages = list
        if (list.none { it.coins.toString() == selectedCoins }) {
            selectedCoins = list.firstOrNull()?.coins?.toString().orEmpty()
        }
        (supportFragmentManager.findFragmentByTag(BuyCoinsBottomSheet.TAG) as? BuyCoinsBottomSheet)
            ?.showPackages(list)
    }

    /** Received / Spent this month cards, worked out from wallet-history on the phone. */
    private fun showMonthTotals(history: List<WalletHistoryResponse.Payload.History>) {
        val now = Calendar.getInstance()
        var received = 0L
        var spent = 0L
        for (h in history) {
            val d = TxnInfo.date(h) ?: continue
            val c = Calendar.getInstance().apply { time = d }
            if (c.get(Calendar.YEAR) != now.get(Calendar.YEAR) || c.get(Calendar.MONTH) != now.get(Calendar.MONTH)) continue
            val coins = kotlin.math.abs((h.coins ?: 0).toLong())
            when (TxnInfo.kind(h)) {
                TxnKind.RECEIVED, TxnKind.PURCHASED ->
                    if (h.transaction_source?.uppercase(Locale.US)?.contains("REFUND") != true) received += coins
                TxnKind.SENT -> spent += coins
                TxnKind.WITHDRAWAL -> Unit
            }
        }
        val fmt = NumberFormat.getIntegerInstance(Locale.US)
        binding.tvReceivedCoins.text = fmt.format(received)
        binding.tvSpentCoins.text = fmt.format(spent)
    }

    fun startPayment(activity: Activity) {
        val checkout = Checkout()
        val razorPayId = loginResponse?.RAZOR_PAY_DETAILS?.RAZOR_PAYID.takeIf { !it.isNullOrBlank() }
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
            prefill.put("email", loginResponse?.email.takeIf { !it.isNullOrBlank() } ?: "user@hihlo.com")
            prefill.put("contact", loginResponse?.phone.takeIf { !it.isNullOrBlank() } ?: "9999999999")
            options.put("prefill", prefill)

            checkout.open(activity, options)

        } catch (e: Exception) {
            e.printStackTrace()
            Log.i("TAG", "startPayment: "+e.message)
            Toast.makeText(activity, "Error in payment: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    override fun onPaymentSuccess(razorpayPaymentID: String) {
        Toast.makeText(this, "Payment Successful", Toast.LENGTH_SHORT).show()
        Log.d("Razorpay", "Success: $razorpayPaymentID")

        viewModelRecharge.hitAddCoinsApi(
            token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                this, LOGIN_DATA
            )?.payload?.authToken,
            request = AddCoinsRequest(
                payment_id = razorpayPaymentID,
                coins = selectedCoins,
                amount = selectedCoins
            )
        )
    }

    // Called when payment fails
    override fun onPaymentError(code: Int, response: String?) {
        Toast.makeText(this, "Payment Failed: $response", Toast.LENGTH_SHORT).show()
        Log.e("Razorpay", "Error ($code): $response")
    }

    private fun setObserver() {
        viewModelRecharge.getAddCoinsLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "wallet history success: ${Gson().toJson(it)}")
                    if (it.data?.code == 200){
                        viewModel.hitWalletHistoryDataApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                this, LOGIN_DATA
                            )?.payload?.authToken
                        )
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(this, true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getWalletHistoryLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "wallet history success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            currentCoins = it.data.payload?.totalCoins
                            binding.coinNumber.text=it.data.payload?.totalCoins.toString()
                            val fullHistory = it.data.payload?.history ?: listOf()
                            showMonthTotals(fullHistory)
                            val walletHistory = fullHistory.take(WALLET_HISTORY_ROWS)
                            com.app.hihlo.utils.WalletCounterparty.prefetch(this, lifecycleScope, walletHistory) {
                                binding.rcvWalletPackage.adapter?.notifyDataSetChanged()
                            }
                            binding.rcvWalletPackage.adapter = AdapterWalletHistory(
                                walletHistory,
                                it.data.payload?.user ?: WalletHistoryResponse.Payload.User()
                            ) { userId ->
                                val intent = android.content.Intent(this@RechargeCoinsActivity, com.app.hihlo.ui.home.activity.HomeActivity::class.java).apply {
                                    putExtra("navigate_to_profile", true)
                                    putExtra("profile_user_id", userId)
                                    putExtra("profile_from", "wallet")
                                    flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                                }
                                startActivity(intent)
                            }
                        }else{
                            Toast.makeText(this, it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(this, "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(this, true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModelRecharge.getRechargeCoinsLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Recharge packages success: ${Gson().toJson(it)}")
                    val apiPayload = it.data?.payload
                    val packages = if (!apiPayload.isNullOrEmpty() && apiPayload.size >= 6) {
                        apiPayload
                    } else {
                        defaultPackages
                    }

                    setPackages(packages)
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(this, true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Recharge packages error: ${it.message}")
                    setPackages(defaultPackages)
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getWithdrawCoinsLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "withdraw history success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            Toast.makeText(this, it.data.message, Toast.LENGTH_SHORT).show()
                        }else{
                            Toast.makeText(this, it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(this, "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(this, true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }

}
