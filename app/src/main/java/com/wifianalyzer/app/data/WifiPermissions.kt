package com.wifianalyzer.app.data

import android.Manifest
import android.os.Build

/** Runtime permissions this app needs, resolved per Android version. */
object WifiPermissions {

    /** Permissions to request so Wi-Fi scan results are readable. */
    val required: Array<String>
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.NEARBY_WIFI_DEVICES,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
}
