package com.app.hihlo.model.staticModel

data class NotificationsTypeModel(
    var general: Boolean? = true,
    var audioCall: Boolean? = true,
    var videoCall: Boolean? = true,
    var payments: Boolean? = true,
    var followers: Boolean? = true,
    var following: Boolean? = true,
    var pauseAll: Boolean? = true,
    var messageOnly: Boolean? = true,
    var post: Boolean? = true,
    var comments: Boolean? = true,
    var stories: Boolean? = true
)
/*
data class NotificationsTypeModel(
    var general: Boolean?=true,
    var audioCall: Boolean?=true,
    var videoCall: Boolean?=true,
    var payments: Boolean?=true,
    var following: Boolean?=true,
    var followers: Boolean?=true
)*/
