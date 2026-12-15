package com.app.hihlo.model.comments_off

import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter

/**
 * Backend sends is_comment_enabled (1 = comments on, 0 = turned off) on posts and reels
 * (Ajay 2026-12-15). The app keeps the older "isCommentOff" meaning (1 = off), so this
 * adapter flips the value when reading and flips it back when writing.
 * Accepts a number, a string ("0" / "1") or a boolean.
 */
class CommentEnabledAdapter : TypeAdapter<Int>() {

    override fun read(reader: JsonReader): Int? {
        val enabled: Int? = when (reader.peek()) {
            JsonToken.NULL -> { reader.nextNull(); null }
            JsonToken.BOOLEAN -> if (reader.nextBoolean()) 1 else 0
            JsonToken.NUMBER -> reader.nextDouble().toInt()
            JsonToken.STRING -> {
                val s = reader.nextString().trim().lowercase()
                when (s) {
                    "true" -> 1
                    "false" -> 0
                    else -> s.toDoubleOrNull()?.toInt()
                }
            }
            else -> { reader.skipValue(); null }
        }
        return enabled?.let { if (it == 0) 1 else 0 }
    }

    override fun write(writer: JsonWriter, value: Int?) {
        if (value == null) writer.nullValue() else writer.value(if (value == 1) 0 else 1)
    }
}
