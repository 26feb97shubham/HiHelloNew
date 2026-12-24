package com.app.hihlo.model.follow

import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter

/** Reads an on/off flag sent as 1/0, "1"/"0" or true/false into 1/0; anything else is null. */
class FlagAdapter : TypeAdapter<Int>() {

    override fun read(reader: JsonReader): Int? = when (reader.peek()) {
        JsonToken.BOOLEAN -> if (reader.nextBoolean()) 1 else 0
        JsonToken.NUMBER -> if (reader.nextDouble().toInt() == 1) 1 else 0
        JsonToken.STRING -> when (reader.nextString().trim().lowercase()) {
            "1", "true" -> 1
            "0", "false" -> 0
            else -> null
        }
        else -> { reader.skipValue(); null }
    }

    override fun write(writer: JsonWriter, value: Int?) {
        writer.value(value)
    }
}
