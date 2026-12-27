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
import com.app.hihlo.ui.profile.fragment.BuyCoinsHost
import com.app.hihlo.ui.profile.fragment.CoinPayment
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.profile.adapter.TxnKind
import com.app.hihlo.utils.WalletHistoryPages
import com.app.hihlo.utils.padForSystemBars
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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


class RechargeCoinsActivity : BaseActivity<ActivityRechargeCoinsBinding>() , PaymentResultListener, BuyCoinsHost {
    companion object {
        /** Open the Withdraw page right away (Earnings page "Withdraw" button). */
        const val EXTRA_OPEN_WITHDRAW = "open_withdraw"
        /** Open the Buy Coins sheet right away (e.g. the "+" next to the balance in the gift sheet). */
        const val EXTRA_OPEN_BUY_COINS = "open_buy_coins"
        /** Wallet page shows the latest few rows; "See all" opens the full Transaction History. */
        private const val WALLET_HISTORY_ROWS = 20
    }


//    private  lateinit var binding: ActivityRechargeCoinsBinding

    private val viewModel: WalletHistoryViewModel by viewModels()
    private val viewModelRecharge: RechargeCoinsViewModel by viewModels()

    override var selectedCoins = ""
    /** Pack list for the Buy Coins sheet; null until recharge-packages answers. */
    private var packages: List<RechargePackageListResponse.Payload>? = null

    var currentCoins: Int?=null
    var loginResponse: LoginPayload?=null
    private val defaultPackages = CoinPayment.DEFAULT_PACKAGES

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

    override fun onRestart() {
        super.onRestart()
        // Coins may have been bought / sent on another screen (Transaction History sheet).
        viewModel.hitWalletHistoryDataApi("Bearer " + loginResponse?.authToken)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.headerLayout.marginBelowStatusBar(
            binding.headerLayout.statusReserve(
                xmlTopPx = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._35sdp),
                gapPx = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp)
            )
        )
        // The last row can scroll up above the phone's nav buttons on every phone.
        binding.walletScroll.padForSystemBars(top = false)
        binding.navFade.padForSystemBars(top = false)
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
        // "Buy Coins" opens the coin pack sheet, where the payment starts.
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
    override fun currentPackages(): List<RechargePackageListResponse.Payload> = packages ?: defaultPackages

    override fun startCoinPayment() = startPayment(this)

    private fun setPackages(list: List<RechargePackageListResponse.Payload>) {
        packages = list
        if (list.none { it.coins.toString() == selectedCoins }) {
            selectedCoins = list.firstOrNull()?.coins?.toString().orEmpty()
        }
        (supportFragmentManager.findFragmentByTag(BuyCoinsBottomSheet.TAG) as? BuyCoinsBottomSheet)
            ?.showPackages(list)
    }

    /**
     * Received / Spent this month cards, worked out from wallet-history on the phone. Bought coins
     * are not counted as received (Ajay screenshot 2026-12-27).
     */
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
                TxnKind.RECEIVED -> if (!TxnInfo.isRefund(h)) received += coins
                TxnKind.SENT -> spent += coins
                TxnKind.PURCHASED, TxnKind.WITHDRAWAL -> Unit
            }
        }
        val fmt = NumberFormat.getIntegerInstance(Locale.US)
        binding.tvReceivedCoins.text = fmt.format(received)
        binding.tvSpentCoins.text = fmt.format(spent)
    }

    private var pagesJob: Job? = null

    /**
     * Numbers worked out from wallet-history. With more than one page they wait for all pages (the
     * old numbers stay until then), so they change once and not page by page.
     */
    private fun showHistoryNumbers(first: WalletHistoryResponse.Payload?) {
        fun show(rows: List<WalletHistoryResponse.Payload.History>) {
            showMonthTotals(rows)
            binding.tvEarningCoins.text =
                AdapterRechargeCoins.formatCount(TxnInfo.earningBalance(rows, first?.totalCoins ?: 0))
        }
        pagesJob?.cancel()
        if (!WalletHistoryPages.hasMore(first)) return show(first?.history.orEmpty())
        pagesJob = lifecycleScope.launch {
            show(WalletHistoryPages.all("Bearer " + loginResponse?.authToken, first))
        }
    }

    fun startPayment(activity: Activity) {
        CoinPayment.open(activity, selectedCoins, loginResponse)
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
                            binding.coinNumber.text = AdapterRechargeCoins.formatCount(it.data.payload?.totalCoins)
                            val fullHistory = it.data.payload?.history ?: listOf()
                            showHistoryNumbers(it.data.payload)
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
                    setPackages(CoinPayment.packagesOrDefault(it.data?.payload))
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
