package com.app.hihlo.model.add_post.request

import com.google.gson.annotations.SerializedName


data class AddPostRequest(
    @SerializedName("thumbnail")
    var thumbnail: String? = null,

    @SerializedName("assetType")
    var assetType: String,

    @SerializedName("assetUrl")
    var assetUrl: String,

    @SerializedName("caption")
    var caption: String,

    @SerializedName("postHeightSize")
    var postHeightSize: Int


){
    /** Thought posts: who can see it (everyone / followers / following). Left out when null. */
    @SerializedName("visibility")
    var visibility: String? = null

    /** 1 = comments on, 0 = turned off on the caption page (Ajay 2026-12-18). */
    @SerializedName("isCommentEnabled")
    var isCommentEnabled: Int? = null

    fun setAllThumbnailFields(url: String?) {
        this.thumbnail = url
    }
}


/*
data class AddPostRequest(
    @SerializedName("assetUrl") var assetUrl: String,
    @SerializedName("asset_url") var asset_url: String? = null,
    @SerializedName("assetType") var assetType: String,
    @SerializedName("asset_type") var asset_type: String? = null,
    @SerializedName("caption") var caption: String,
    @SerializedName("postHeightSize") var postHeightSize: Int? = null,
    @SerializedName("thumbnail") var thumbnail: String? = null,
    @SerializedName("thumbnailUrl") var thumbnailUrl: String? = null,
    @SerializedName("thumbnail_url") var thumbnail_url: String? = null,
    @SerializedName("thumb") var thumb: String? = null,
    @SerializedName("cover_photo") var cover_photo: String? = null,
    @SerializedName("coverPhoto") var coverPhoto: String? = null,
    @SerializedName("cover_image") var cover_image: String? = null,
    @SerializedName("coverImage") var coverImage: String? = null,
    @SerializedName("cover") var cover: String? = null,
    @SerializedName("cover_url") var cover_url: String? = null,
    @SerializedName("coverUrl") var coverUrl: String? = null
) {
    fun setAllThumbnailFields(url: String?) {
        this.thumbnail = url
        this.thumbnailUrl = url
        this.thumbnail_url = url
        this.thumb = url
        this.cover_photo = url
        this.coverPhoto = url
        this.cover_image = url
        this.coverImage = url
        this.cover = url
        this.cover_url = url
        this.coverUrl = url
        this.asset_url = this.assetUrl
        this.asset_type = this.assetType
    }
}
*/

