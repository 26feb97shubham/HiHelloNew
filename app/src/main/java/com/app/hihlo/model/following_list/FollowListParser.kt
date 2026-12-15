package com.app.hihlo.model.following_list

import android.util.Log
import com.app.hihlo.model.following_list.response.FollowingListResponse
import com.app.hihlo.model.following_list.response.Following
import com.app.hihlo.model.following_list.response.Payload
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import okhttp3.ResponseBody
import retrofit2.Response

/**
 * Ajay 2026-12-15: on some phones / accounts the Followers or Following list stayed empty.
 *
 * Cause: the whole list was read in one go by Gson into FollowingListResponse. If even ONE row
 * of the server's list did not match the model (a deleted user whose userDetails is null, a
 * flag like isFollowing sent as true/false or "" instead of 1/0, an id as "" ...), or the server
 * answered with a non-200 HTTP code, Retrofit threw. The page then went to its ERROR branch,
 * which only wrote a log line: no rows, no "No Followers", no message. So every account that
 * has one such follower saw an empty page, and everybody else saw the list.
 *
 * Fix: read the raw JSON and build the rows one by one. Flags are normalised to 1/0, a row that
 * still cannot be read (or has no user) is skipped and logged, the rest of the list is shown.
 * Server and network failures come back as a FollowListException with a readable message.
 */
object FollowListParser {
    private const val TAG = "FOLLOW_LIST"
    private val gson = Gson()

    /** Int fields of a row (and of its userDetails) that the server may send as bool / string / null. */
    private val ROW_INT_FIELDS = listOf("follower_id", "following_id", "isFollowing", "id", "isFollowedByMe", "isStoryUploaded")
    private val USER_INT_FIELDS = listOf("isCreator", "isStoryUploaded")

    class FollowListException(message: String) : Exception(message)

    /** Short summary of the last answer per list ("http 200, status 1, code 200, rows 9/9"), for the on-screen check. */
    val lastInfo = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun parse(response: Response<ResponseBody>, listKey: String): FollowingListResponse {
        val text = (if (response.isSuccessful) response.body() else response.errorBody())?.string().orEmpty()
        val root: JsonObject = try {
            JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
        } catch (e: Exception) {
            null
        } ?: throw FollowListException(
            (if (response.isSuccessful) "unreadable answer" else "server error") +
                " (http ${response.code()}): " + text.take(80).replace("\n", " ")
        )

        val status = intOf(root.get("status")) ?: 0
        val code = intOf(root.get("code")) ?: response.code()
        val message = stringOf(root.get("message")).orEmpty()
        val payload = root.get("payload")?.takeIf { it.isJsonObject }?.asJsonObject

        val rows = mutableListOf<Following>()
        val array = payload?.get(listKey)?.takeIf { it.isJsonArray }?.asJsonArray
        array?.forEachIndexed { index, el ->
            val row = readRow(el)
            if (row == null) Log.e(TAG, "$listKey row $index skipped: $el") else rows.add(row)
        }
        Log.d(TAG, "$listKey: http=${response.code()} status=$status code=$code rows=${rows.size}/${array?.size() ?: 0}")
        lastInfo[listKey] = "http ${response.code()}, status $status, code $code, rows ${rows.size}/${array?.size() ?: 0}" +
            (if (array == null) ", no $listKey in answer" else "")

        return FollowingListResponse(
            code = code,
            error = status != 1,
            message = message,
            payload = Payload(
                followingList = if (listKey == "followingList") rows else emptyList(),
                followersList = if (listKey == "followersList") rows else emptyList(),
                userDetails = null
            ),
            status = status
        )
    }

    private fun readRow(el: JsonElement): Following? {
        if (!el.isJsonObject) return null
        val obj = el.asJsonObject.deepCopy()
        val user = obj.get("userDetails")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        ROW_INT_FIELDS.forEach { normaliseInt(obj, it) }
        USER_INT_FIELDS.forEach { normaliseInt(user, it) }
        // Text fields the row shows: a number or bool there is read as text.
        user.entrySet().toList().forEach { (k, v) ->
            if (v.isJsonPrimitive && !v.asJsonPrimitive.isString && k !in USER_INT_FIELDS) {
                user.add(k, JsonPrimitive(v.asString))
            }
        }
        return try {
            gson.fromJson(obj, Following::class.java)
        } catch (e: Exception) {
            null
        }
    }

    /** true/false, "1"/"0", "" or null -> 1/0 (missing stays missing). */
    private fun normaliseInt(obj: JsonObject, key: String) {
        if (!obj.has(key)) return
        obj.add(key, JsonPrimitive(intOf(obj.get(key)) ?: 0))
    }

    private fun intOf(el: JsonElement?): Int? {
        if (el == null || el.isJsonNull || !el.isJsonPrimitive) return null
        val p = el.asJsonPrimitive
        return when {
            p.isBoolean -> if (p.asBoolean) 1 else 0
            p.isNumber -> p.asNumber.toInt()
            else -> p.asString.trim().let { s ->
                s.toIntOrNull() ?: s.toDoubleOrNull()?.toInt()
                    ?: when (s.lowercase()) { "true" -> 1; "false" -> 0; else -> null }
            }
        }
    }

    private fun stringOf(el: JsonElement?): String? =
        if (el == null || el.isJsonNull || !el.isJsonPrimitive) null else el.asString
}
