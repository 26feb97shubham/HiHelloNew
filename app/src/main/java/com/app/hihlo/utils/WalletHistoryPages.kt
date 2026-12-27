package com.app.hihlo.utils

import android.util.Log
import com.app.hihlo.model.wallet_history.WalletHistoryResponse.Payload
import com.app.hihlo.model.wallet_history.WalletHistoryResponse.Payload.History
import com.app.hihlo.network_call.RetrofitBuilder
import kotlinx.coroutines.CancellationException

/**
 * wallet-history comes in pages. The Wallet and Transaction History totals (Earning balance,
 * Received / Spent, Sent) need every row, so this reads the pages after the first one.
 */
object WalletHistoryPages {
    private const val MAX_PAGES = 50

    fun hasMore(first: Payload?) = (first?.pagination?.totalPages ?: 1) > 1

    /** [first] plus the rows of all later pages. Stops when the server repeats rows or a call fails. */
    suspend fun all(token: String, first: Payload?): List<History> {
        val rows = LinkedHashMap<String, History>()
        fun add(list: List<History>?) = list.orEmpty().forEach { h ->
            rows.getOrPut(h.id?.toString() ?: "${h.created_at}|${h.coins}|${h.transaction_source}") { h }
        }
        add(first?.history)
        val last = minOf(first?.pagination?.totalPages ?: 1, MAX_PAGES)
        try {
            for (page in 2..last) {
                val before = rows.size
                val res = RetrofitBuilder.apiService.walletHistory(token, page)
                if (res.status != 1 || res.code != 200) break
                add(res.payload?.history)
                if (rows.size == before) break
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("WalletHistoryPages", "later pages failed: ${e.message}")
        }
        return rows.values.toList()
    }
}
