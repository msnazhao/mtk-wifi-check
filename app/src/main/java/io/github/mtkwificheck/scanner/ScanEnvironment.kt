package io.github.mtkwificheck.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat

data class ScanEnvironmentStatus(
    val hasFineLocationPermission: Boolean,
    val requiresNearbyWifiPermission: Boolean,
    val hasNearbyWifiPermission: Boolean,
    val isLocationEnabled: Boolean,
    val isWifiAvailable: Boolean,
    val isWifiEnabled: Boolean,
) {
    val missingPermissions: List<String>
        get() = buildList {
            if (!hasFineLocationPermission) add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (requiresNearbyWifiPermission && !hasNearbyWifiPermission) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }

    val hasRequiredPermissions: Boolean
        get() = missingPermissions.isEmpty()

    val isReadyToScan: Boolean
        get() = hasRequiredPermissions && isLocationEnabled && isWifiAvailable && isWifiEnabled
}

object ScanEnvironment {
    fun inspect(context: Context): ScanEnvironmentStatus {
        val hasFineLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        val requiresNearby = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val hasNearby = if (requiresNearby) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val isLocationEnabled = locationManager?.isLocationEnabled ?: false

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val isWifiAvailable = wifiManager != null
        val isWifiEnabled = wifiManager?.isWifiEnabled ?: false

        return ScanEnvironmentStatus(
            hasFineLocationPermission = hasFineLocation,
            requiresNearbyWifiPermission = requiresNearby,
            hasNearbyWifiPermission = hasNearby,
            isLocationEnabled = isLocationEnabled,
            isWifiAvailable = isWifiAvailable,
            isWifiEnabled = isWifiEnabled,
        )
    }
}
