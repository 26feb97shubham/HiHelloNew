package com.app.hihlo.musicbrainz

import com.google.gson.annotations.SerializedName

data class MusicSearchResponse(
    @SerializedName("status") val status: Int,
    @SerializedName("response") val response: List<MusicSong>?,
    @SerializedName("message") val message: String
)

data class MusicSong(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("img") val img: String
)

data class MusicFetchResponse(
    @SerializedName("status") val status: Int,
    @SerializedName("response") val response: String?, // The actual stream URL
    @SerializedName("message") val message: String
)
