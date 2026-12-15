package com.app.hihlo.ui.profile.earnings

import android.content.Context
import com.app.hihlo.model.wallet_history.WalletHistoryResponse.Payload.History
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.profile.adapter.TxnKind
import com.app.hihlo.utils.WalletCounterparty
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The four chips on the Earnings page. */
enum class EarningsPeriod { TODAY, WEEK, MONTH, ALL }

/** Which Breakdown card an earning belongs to. OTHER counts in the total only (e.g. chat coins). */
enum class EarnSource { AUDIO_CALL, VIDEO_CALL, GIFT, STORY_GIFT, OTHER }

/** One Breakdown card: coins, how many rows, and call seconds when the server sends them. */
data class BreakdownLine(val coins: Int, val count: Int, val seconds: Long?)

data class Supporter(val userId: String, val coins: Int, val name: String?, val image: String?)

data class EarningsSummary(
    val total: Int,
    /** Same-length period before this one; null for All time (no comparison). */
    val previous: Int?,
    val bars: List<Int>,
    val labels: List<String>,
    val audio: BreakdownLine,
    val video: BreakdownLine,
    val gifts: BreakdownLine,
    val storyGifts: BreakdownLine,
    val supporters: List<Supporter>
)

/**
 * Earnings numbers worked out on the phone from wallet-history (Ajay 2026-12-15).
 * There is no earnings/summary endpoint yet, so everything here comes from the CREDIT rows
 * the server already sends:
 *  - an "earning" = a received row (TxnKind.RECEIVED: not a purchase, not a withdrawal) that is
 *    not a refund;
 *  - dates are created_at in the phone's time zone, weeks start on Monday;
 *  - audio vs video: call_type or transaction_source containing VIDEO, else audio;
 *  - story gifts: transaction_source or gift_context containing STORY. Today the app sends
 *    story gifts with type "chat", so this stays 0 until the backend marks them;
 *  - call minutes only when the row carries call_duration, else the card shows a call count.
 */
object EarningsStats {

    fun isEarning(h: History): Boolean {
        if (TxnInfo.kind(h) != TxnKind.RECEIVED) return false
        val source = h.transaction_source?.uppercase(Locale.US).orEmpty()
        return !source.contains("REFUND") && (h.coins ?: 0) > 0
    }

    fun source(h: History): EarnSource {
        val s = h.transaction_source?.uppercase(Locale.US).orEmpty()
        val callType = h.call_type?.uppercase(Locale.US).orEmpty()
        val context = h.gift_context?.uppercase(Locale.US).orEmpty()
        return when {
            s.contains("CALL") || callType.isNotBlank() ->
                if (s.contains("VIDEO") || callType.contains("VIDEO")) EarnSource.VIDEO_CALL else EarnSource.AUDIO_CALL
            s.contains("STORY") || context.contains("STORY") -> EarnSource.STORY_GIFT
            s.contains("GIFT") -> EarnSource.GIFT
            else -> EarnSource.OTHER
        }
    }

    /** Call length in seconds from call_duration: plain seconds or "mm:ss" / "hh:mm:ss". */
    fun seconds(h: History): Long? {
        val raw = h.call_duration?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) } ?: return null
        if (raw.contains(':')) {
            val parts = raw.split(':').map { it.trim().toDoubleOrNull() ?: return null }
            return parts.fold(0.0) { acc, p -> acc * 60 + p }.toLong()
        }
        return raw.toDoubleOrNull()?.toLong()
    }

    private fun dayStart(cal: Calendar = Calendar.getInstance()): Calendar = (cal.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    private fun weekStart(): Calendar = dayStart().apply {
        val back = (get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
        add(Calendar.DAY_OF_YEAR, -back)
    }

    private fun monthStart(): Calendar = dayStart().apply { set(Calendar.DAY_OF_MONTH, 1) }

    /** Start of this period and of the one before it (null for All time). */
    private fun range(period: EarningsPeriod): Pair<Date?, Date?> = when (period) {
        EarningsPeriod.TODAY -> dayStart().let { it.time to (it.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.time }
        EarningsPeriod.WEEK -> weekStart().let { it.time to (it.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }.time }
        EarningsPeriod.MONTH -> monthStart().let { it.time to (it.clone() as Calendar).apply { add(Calendar.MONTH, -1) }.time }
        EarningsPeriod.ALL -> null to null
    }

    /** "vs yesterday" / "vs last week" / "vs last month". */
    fun compareLabel(period: EarningsPeriod) = when (period) {
        EarningsPeriod.TODAY -> "vs yesterday"
        EarningsPeriod.WEEK -> "vs last week"
        EarningsPeriod.MONTH -> "vs last month"
        EarningsPeriod.ALL -> ""
    }

    fun summarize(context: Context, history: List<History>, period: EarningsPeriod): EarningsSummary {
        val earnings = history.filter { isEarning(it) }.mapNotNull { h -> TxnInfo.date(h)?.let { h to it } }
        val (start, prevStart) = range(period)
        val inPeriod = earnings.filter { (_, d) -> start == null || !d.before(start) }
        val previous = if (start != null && prevStart != null) {
            earnings.filter { (_, d) -> !d.before(prevStart) && d.before(start) }.sumOf { it.first.coins ?: 0 }
        } else null

        val (labels, bars) = bars(period, inPeriod, earnings)

        fun line(src: EarnSource): BreakdownLine {
            val rows = inPeriod.map { it.first }.filter { source(it) == src }
            val secs = rows.mapNotNull { seconds(it) }
            return BreakdownLine(rows.sumOf { it.coins ?: 0 }, rows.size, if (secs.isEmpty()) null else secs.sum())
        }

        val supporters = inPeriod.map { it.first }
            .mapNotNull { h -> WalletCounterparty.otherId(context, h)?.let { it to h } }
            .groupBy({ it.first }, { it.second })
            .map { (id, rows) ->
                val person = rows.asSequence().map { WalletCounterparty.resolve(context, it) }
                Supporter(
                    userId = id,
                    coins = rows.sumOf { it.coins ?: 0 },
                    name = person.mapNotNull { it.name }.firstOrNull(),
                    image = person.mapNotNull { it.image }.firstOrNull()
                )
            }
            .sortedByDescending { it.coins }

        return EarningsSummary(
            total = inPeriod.sumOf { it.first.coins ?: 0 },
            previous = previous,
            bars = bars,
            labels = labels,
            audio = line(EarnSource.AUDIO_CALL),
            video = line(EarnSource.VIDEO_CALL),
            gifts = line(EarnSource.GIFT),
            storyGifts = line(EarnSource.STORY_GIFT),
            supporters = supporters
        )
    }

    /**
     * Chart bars per chip: Today = six 4-hour blocks, This week = Mon..Sun, This month = weeks
     * W1..W5 (days 1-7, 8-14, ...), All time = the last 7 months (older months count in the
     * total but have no bar).
     */
    private fun bars(
        period: EarningsPeriod,
        inPeriod: List<Pair<History, Date>>,
        all: List<Pair<History, Date>>
    ): Pair<List<String>, List<Int>> {
        val cal = Calendar.getInstance()
        return when (period) {
            EarningsPeriod.TODAY -> {
                val sums = IntArray(6)
                inPeriod.forEach { (h, d) -> cal.time = d; sums[cal.get(Calendar.HOUR_OF_DAY) / 4] += h.coins ?: 0 }
                listOf("12a", "4a", "8a", "12p", "4p", "8p") to sums.toList()
            }
            EarningsPeriod.WEEK -> {
                val sums = IntArray(7)
                inPeriod.forEach { (h, d) ->
                    cal.time = d
                    sums[(cal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7] += h.coins ?: 0
                }
                listOf("M", "T", "W", "T", "F", "S", "S") to sums.toList()
            }
            EarningsPeriod.MONTH -> {
                val days = Calendar.getInstance().getActualMaximum(Calendar.DAY_OF_MONTH)
                val weeks = (days + 6) / 7
                val sums = IntArray(weeks)
                inPeriod.forEach { (h, d) ->
                    cal.time = d
                    sums[((cal.get(Calendar.DAY_OF_MONTH) - 1) / 7).coerceAtMost(weeks - 1)] += h.coins ?: 0
                }
                (1..weeks).map { "W$it" } to sums.toList()
            }
            EarningsPeriod.ALL -> {
                val first = monthStart().apply { add(Calendar.MONTH, -6) }
                val labels = (0 until 7).map {
                    val m = (first.clone() as Calendar).apply { add(Calendar.MONTH, it) }
                    m.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.US) ?: ""
                }
                val sums = IntArray(7)
                all.forEach { (h, d) ->
                    if (d.before(first.time)) return@forEach
                    cal.time = d
                    val idx = (cal.get(Calendar.YEAR) - first.get(Calendar.YEAR)) * 12 +
                        cal.get(Calendar.MONTH) - first.get(Calendar.MONTH)
                    if (idx in 0..6) sums[idx] += h.coins ?: 0
                }
                labels to sums.toList()
            }
        }
    }
}
