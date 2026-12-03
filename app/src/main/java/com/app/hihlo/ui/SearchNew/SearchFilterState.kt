package com.app.hihlo.ui.SearchNew

/**
 * Persistent in-memory store for search filter selections.
 * Survives fragment recreation so the user's last filter state is always restored.
 */
object SearchFilterState {
    /** "All", "Male", "Female", "Other" */
    var gender: String = "All"

    /** City name, empty = no filter */
    var city: String = ""

    /** Category name, empty = no filter */
    var category: String = ""

    /** Only show verified profiles */
    var onlyVerified: Boolean = false

    /** Only show online users */
    var onlyOnline: Boolean = false

    fun hasActiveFilter(): Boolean =
        gender != "All" || city.isNotEmpty() || category.isNotEmpty() || onlyVerified || onlyOnline

    fun reset() {
        gender = "All"
        city = ""
        category = ""
        onlyVerified = false
        onlyOnline = false
    }
}
