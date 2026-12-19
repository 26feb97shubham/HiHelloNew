package com.app.hihlo.model.get_profile

data class Payload2(
    val posts: Posts,
    val reels: Posts,
    val userDetails: UserDetailsX,
    /**
     * Own profile (Ajay 2026-12-19): what I reposted, {data: [{target_type, target_id,
     * reposted_at, repostCount, originalContent: {...}}], pagination}. Read by RepostedStore.
     */
    val reposts: com.google.gson.JsonElement? = null,
    /** Own profile: saved items page 1 (the Saved page reads fetch-saved-content instead). */
    val savedPosts: com.google.gson.JsonElement? = null,
)