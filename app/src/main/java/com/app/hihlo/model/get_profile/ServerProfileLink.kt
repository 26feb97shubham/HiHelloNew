package com.app.hihlo.model.get_profile

import android.os.Parcelable
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import kotlinx.parcelize.Parcelize
import java.lang.reflect.Type

/** One link of a profile. [platform] is a key of LinkPlatform, [photo] only for "other". */
@Parcelize
data class ServerProfileLink(
    val platform: String? = null,
    val url: String? = null,
    val title: String? = null,
    val photo: String? = null
) : Parcelable

/** Anything but a list of links reads as "not sent": it must never stop the profile from opening. */
class ProfileLinksReader : JsonDeserializer<List<ServerProfileLink>?> {
    override fun deserialize(json: JsonElement, type: Type, context: JsonDeserializationContext): List<ServerProfileLink>? {
        if (!json.isJsonArray) return null
        return json.asJsonArray.mapNotNull { item ->
            runCatching { context.deserialize<ServerProfileLink>(item, ServerProfileLink::class.java) }.getOrNull()
        }
    }
}
