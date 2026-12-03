package com.skynav.ui.fly

import kotlinx.coroutines.flow.MutableStateFlow

/** Actions started from Settings or Help that the flying screen carries out when it's shown again. */
object FlyRequest {
    const val EDIT_LAYOUT = "edit"
    const val STOP_GPS = "stopGps"
    const val DEMO = "demo"
    const val CALIBRATE = "calibrate"
    const val BUDDIES = "buddies"
    val pending = MutableStateFlow<String?>(null)
}
