package com.app.hihlo.musicbrainz

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface CustomMusicApi {
    @GET("search")
    suspend fun searchSongs(
        @Query("q") query: String,
        @Query("searchEngine") searchEngine: String = "seevn" // Default to seevn (JioSaavn) for MP3s
    ): Response<MusicSearchResponse>

    @GET("fetch")
    suspend fun fetchSong(
        @Query("id") songId: String
    ): Response<MusicFetchResponse>
}
