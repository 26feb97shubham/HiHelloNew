package com.app.hihlo.utils

import android.content.Context
import android.net.Uri
import android.preference.PreferenceManager
import com.app.hihlo.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ProfileLinkItem(
    val id: String = UUID.randomUUID().toString(),
    var url: String = "",
    var title: String = "",
    var iconType: String = "web",
    var customImageUri: String? = null,
    var isPrimary: Boolean = false
) {
    fun getDisplayDomain(): String {
        return try {
            val u = if (!url.startsWith("http://") && !url.startsWith("https://")) "https://$url" else url
            val uri = Uri.parse(u)
            uri.host?.removePrefix("www.") ?: u
        } catch (e: Exception) {
            url
        }
    }
}

object SocialLinkPrefs {

    private fun getPrefKey(userId: String): String {
        return if (userId.isNotBlank()) "com.hihlo.profile_links_$userId" else "com.hihlo.profile_links"
    }

    private fun getLegacyKey(userId: String): String {
        return if (userId.isNotBlank()) "com.hihlo.social_links_$userId" else "com.hihlo.social_links"
    }

    fun save(context: Context, userId: String, links: Map<String, String>) {
        val list = links.mapNotNull { (k, v) ->
            if (v.isNotBlank()) ProfileLinkItem(url = v, title = getDefaultTitleForPlatform(k, v), iconType = k) else null
        }
        saveLinks(context, userId, list)
    }

    fun load(context: Context, userId: String): Map<String, String> {
        val list = loadLinks(context, userId)
        return list.associate { it.iconType to it.url }
    }

    fun saveLinks(context: Context, userId: String, links: List<ProfileLinkItem>) {
        val jsonArray = JSONArray()
        links.forEach { item ->
            if (item.url.isNotBlank()) {
                val obj = JSONObject()
                obj.put("id", item.id)
                obj.put("url", item.url)
                obj.put("title", item.title)
                obj.put("iconType", item.iconType)
                obj.put("customImageUri", item.customImageUri ?: "")
                obj.put("isPrimary", item.isPrimary)
                jsonArray.put(obj)
            }
        }
        val sp = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        sp.edit().putString(getPrefKey(userId), jsonArray.toString()).apply()
    }

    /** Links saved on this phone for exactly this account (never the old shared ones). */
    fun savedLinks(context: Context, userId: String): List<ProfileLinkItem> {
        val sp = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        return if (userId.isNotBlank() && sp.contains(getPrefKey(userId))) loadLinks(context, userId) else emptyList()
    }

    fun loadLinks(context: Context, userId: String): List<ProfileLinkItem> {
        if (userId.isBlank()) return emptyList()
        val sp = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        val raw = sp.getString(getPrefKey(userId), null)

        if (raw != null) {
            return try {
                val array = JSONArray(raw)
                val list = mutableListOf<ProfileLinkItem>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    list.add(
                        ProfileLinkItem(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            url = obj.optString("url", ""),
                            title = obj.optString("title", ""),
                            iconType = obj.optString("iconType", "web"),
                            customImageUri = obj.optString("customImageUri", "").takeIf { it.isNotEmpty() },
                            isPrimary = obj.optBoolean("isPrimary", false)
                        )
                    )
                }
                list
            } catch (e: Exception) {
                emptyList()
            }
        }

        // Migrate from old legacy Map if present
        val legacyRaw = sp.getString(getLegacyKey(userId), null) ?: sp.getString("com.hihlo.social_links", null)
        if (legacyRaw != null) {
            return try {
                val json = JSONObject(legacyRaw)
                val list = mutableListOf<ProfileLinkItem>()
                json.keys().forEach { key ->
                    val url = json.getString(key)
                    if (url.isNotBlank()) {
                        list.add(
                            ProfileLinkItem(
                                url = url,
                                title = getDefaultTitleForPlatform(key, url),
                                iconType = key
                            )
                        )
                    }
                }
                saveLinks(context, userId, list)
                list
            } catch (e: Exception) {
                emptyList()
            }
        }

        return emptyList()
    }

    fun detectPlatform(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("instagram.com") -> "instagram"
            lower.contains("youtube.com") || lower.contains("youtu.be") -> "youtube"
            lower.contains("threads.net") || lower.contains("threads.com") -> "threads"
            lower.contains("twitter.com") || lower.contains("x.com") -> "x"
            lower.contains("facebook.com") || lower.contains("fb.com") -> "facebook"
            lower.contains("linkedin.com") -> "linkedin"
            lower.contains("snapchat.com") -> "snapchat"
            lower.contains("tiktok.com") -> "tiktok"
            lower.contains("pinterest.com") -> "pinterest"
            lower.contains("github.com") -> "github"
            else -> "web"
        }
    }

    fun getDefaultTitleForPlatform(platform: String, url: String = ""): String {
        return when (platform) {
            "instagram" -> "Instagram"
            "youtube"   -> "YouTube"
            "threads"   -> "Threads"
            "x"         -> "X"
            "facebook"  -> "Facebook"
            "linkedin"  -> "LinkedIn"
            "whatsapp"  -> "WhatsApp"
            "telegram"  -> "Telegram"
            "snapchat"  -> "Snapchat"
            "tiktok"    -> "TikTok"
            "pinterest" -> "Pinterest"
            "github"    -> "GitHub"
            else -> {
                if (url.isNotBlank()) {
                    try {
                        val u = if (!url.startsWith("http://") && !url.startsWith("https://")) "https://$url" else url
                        val uri = Uri.parse(u)
                        uri.host?.removePrefix("www.") ?: "Website"
                    } catch (e: Exception) {
                        "Website"
                    }
                } else {
                    "Website"
                }
            }
        }
    }

    fun getPlatformMeta(platform: String): PlatformMeta {
        return when (platform) {
            "instagram" -> PlatformMeta("Instagram", R.drawable.ic_social_instagram, 0xFFE1306C.toInt())
            "youtube"   -> PlatformMeta("YouTube",   R.drawable.ic_social_youtube,   0xFFFF0000.toInt())
            "threads"   -> PlatformMeta("Threads",   R.drawable.ic_social_threads,   0xFF000000.toInt())
            "x"         -> PlatformMeta("X",         R.drawable.ic_social_x,         0xFF000000.toInt())
            "facebook"  -> PlatformMeta("Facebook",  R.drawable.ic_social_facebook,  0xFF1877F2.toInt())
            "linkedin"  -> PlatformMeta("LinkedIn",  R.drawable.ic_social_linkedin,  0xFF0A66C2.toInt())
            "whatsapp"  -> PlatformMeta("WhatsApp",  R.drawable.ic_social_whatsapp,  0xFF00BD3C.toInt())
            "telegram"  -> PlatformMeta("Telegram",  R.drawable.ic_social_telegram,  0xFF29A9EA.toInt())
            "other"     -> PlatformMeta("Other",     R.drawable.ic_social_link,      0xFF333333.toInt())
            "snapchat"  -> PlatformMeta("Snapchat",  R.drawable.ic_social_snapchat,  0xFFFFFC00.toInt(), isDarkIcon = true)
            "tiktok"    -> PlatformMeta("TikTok",    R.drawable.ic_social_tiktok,    0xFF010101.toInt())
            "pinterest" -> PlatformMeta("Pinterest", R.drawable.ic_social_pinterest, 0xFFE60023.toInt())
            "github"    -> PlatformMeta("GitHub",    R.drawable.ic_social_github,    0xFF333333.toInt())
            else        -> PlatformMeta("Website",   R.drawable.ic_social_web,       0xFF1976D2.toInt())
        }
    }

    data class PlatformMeta(
        val name: String,
        val iconRes: Int,
        val bgColor: Int,
        val isDarkIcon: Boolean = false
    )

    fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        return when {
            trimmed.isEmpty() -> ""
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            else -> "https://$trimmed"
        }
    }
}
