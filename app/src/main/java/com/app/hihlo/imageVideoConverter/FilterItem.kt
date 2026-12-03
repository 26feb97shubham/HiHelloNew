package com.app.hihlo.imageVideoConverter

import android.graphics.ColorMatrix

data class FilterItem(
    val name: String,
    val colorMatrix: ColorMatrix? // null means Normal
)
