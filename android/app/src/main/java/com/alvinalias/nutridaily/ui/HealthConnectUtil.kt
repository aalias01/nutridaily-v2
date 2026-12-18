package com.alvinalias.nutridaily.ui

import android.content.Context
import androidx.health.connect.client.HealthConnectClient

object HealthConnectUtil {
    fun checkHealthConnectAvailability(context: Context): Int {
        return HealthConnectClient.getSdkStatus(context)
    }

    fun isHealthConnectAvailable(context: Context): Boolean {
        return checkHealthConnectAvailability(context) == HealthConnectClient.SDK_AVAILABLE
    }
}
