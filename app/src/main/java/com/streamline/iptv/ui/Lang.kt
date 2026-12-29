package com.streamline.iptv.ui

import androidx.compose.runtime.mutableStateOf

val serbian = mutableStateOf(false)
fun t(en: String, sr: String) = if (serbian.value) sr else en
