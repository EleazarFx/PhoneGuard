package mw.phoneguard.app.services

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location

object LocationHelper {
    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(context: Context, timeoutMs: Long = 8000L): Location? {
        return AdaptiveLocationManager.fetchLocationBlocking(context, timeoutMs)
            ?: AdaptiveLocationManager.fallbackLocationManager(context)
            ?: AdaptiveLocationManager.getCachedOrStoredLocation(context)
    }

    fun formatMapsUrl(location: Location?): String {
        return AdaptiveLocationManager.formatMapsUrl(location)
    }
}
