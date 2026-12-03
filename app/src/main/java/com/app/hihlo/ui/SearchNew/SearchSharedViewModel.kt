package com.app.hihlo.ui.SearchNew

import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.model.home.response.Creator
import com.app.hihlo.model.home.response.Story

class SearchSharedViewModel : HomeViewModel() {
    var searchScrollPosition = 0
    var creatorList: ArrayList<Creator> = ArrayList()
    var fullCreatorList: ArrayList<Creator> = ArrayList()
    var allStory: List<Story>? = null
    var isDataLoaded = false
    var hasMorePages = true
    var isFetchingNextPage = false
}
