package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import com.app.hihlo.model.wallet_history.WalletHistoryResponse.Payload.History
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The OTHER person in a wallet history entry (Ajay 2026-12-14): who received the coins for
 * a "Sent" row, who sent them for a "Received" row. Never the logged-in user: the old rows
 * showed the user's own name and a placeholder DP on every line.
 *
 * Reads related_user_* / relatedUser first (what wallet-history sends since 2026-12-21), then
 * the older guesses (sender_id / receiver_id /
 * recipient_id / caller_id, from_user_* / to_user_* / receiver_* / recipient_*, or user_* when
 * user_id is not me). When only an id is known, the name and DP come from profile-detail/{id}
 * (cached for the session) and the list refreshes once they arrive.
 */
object WalletCounterparty {

    data class Person(val id: String?, val name: String?, val image: String?)

    private val cache = mutableMapOf<String, Person>()
    private val loading = mutableSetOf<String>()

    private fun String?.nb(): String? = this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }

    private fun me(context: Context) =
        Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload

    private fun isCredit(h: History) = h.transaction_type.equals("CREDIT", ignoreCase = true)

    /** The other person's id, or null when the entry has none (purchases, withdrawals, old rows). */
    fun otherId(context: Context, h: History): String? {
        val myId = me(context)?.userId?.toString()
        // related_user_id / relatedUser.id (wallet-history 2026-12-21) is the other person.
        listOf(h.related_user_id, h.relatedUser?.id).mapNotNull { it.nb() }
            .firstOrNull { it != myId && it != "0" }?.let { return it }
        val userId = h.user_id?.takeIf { it != 0 }?.toString()
        val candidates = if (isCredit(h)) {
            listOf(h.sender_id, h.caller_id, userId, h.receiver_id, h.recipient_id)
        } else {
            listOf(h.receiver_id, h.recipient_id, userId, h.caller_id, h.sender_id)
        }
        return candidates.mapNotNull { it.nb() }.firstOrNull { it != myId }
    }

    /** Name + DP of the other person, never the logged-in user's own. */
    fun resolve(context: Context, h: History): Person {
        val self = me(context)
        val myId = self?.userId?.toString()
        val myName = self?.name.nb()
        val myImage = self?.profileImage.nb()
        val userIsOther = h.user_id != null && h.user_id != 0 && h.user_id.toString() != myId
        val related = listOf(h.related_user_name, h.relatedUser?.name,
            h.related_user_username, h.relatedUser?.username)
        val names = related + if (isCredit(h)) {
            listOf(h.from_user_name, if (userIsOther) h.user_name else null)
        } else {
            listOf(h.to_user_name, h.receiver_name, h.recipient_name, if (userIsOther) h.user_name else null)
        }
        val images = listOf(h.related_user_profile_image, h.relatedUser?.profile_image) + if (isCredit(h)) {
            listOf(h.from_user_profile_image, if (userIsOther) h.user_profile_image else null)
        } else {
            listOf(h.to_user_profile_image, h.receiver_profile_image, h.recipient_profile_image,
                if (userIsOther) h.user_profile_image else null)
        }
        val id = otherId(context, h)
        val cached = id?.let { cache[it] }
        val name = names.mapNotNull { it.nb() }.firstOrNull { !it.equals(myName, ignoreCase = true) } ?: cached?.name
        val image = images.mapNotNull { it.nb() }.firstOrNull { it != myImage } ?: cached?.image
        return Person(id, name, image)
    }

    /** Fetches name + DP for rows that only carry the other person's id; [onUpdated] once any arrive. */
    fun prefetch(context: Context, scope: CoroutineScope, list: List<History>, onUpdated: () -> Unit) {
        val token = me(context)?.authToken ?: return
        val ids = list.filter { resolve(context, it).let { p -> p.id != null && p.name == null } }
            .mapNotNull { otherId(context, it) }
            .distinct()
            .filter { it !in cache && it !in loading }
        if (ids.isEmpty()) return
        loading.addAll(ids)
        scope.launch {
            var changed = false
            for (id in ids) {
                try {
                    val d = RetrofitBuilder.apiService.getOtherUserProfile("Bearer $token", id, "1", "1")
                        .payload.userDetails
                    cache[id] = Person(id, d.name.nb() ?: d.username.nb(), d.profile_image.nb())
                    changed = true
                } catch (e: Exception) {
                    Log.e("WalletCounterparty", "profile $id failed: ${e.message}")
                } finally {
                    loading.remove(id)
                }
            }
            if (changed) onUpdated()
        }
    }
}
