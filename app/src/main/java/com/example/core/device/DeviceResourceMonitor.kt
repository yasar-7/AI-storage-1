package com.example.core.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

data class DeviceTelemetry(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val appHeapUsedMb: Long,
    val appHeapMaxMb: Long,
    val isLowMemory: Boolean,
    val isLowRamDevice: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isPowerSaveMode: Boolean,
    val thermalStatusLabel: String,
    val isThermalThrottling: Boolean,
    val isWifiConnected: Boolean,
    val isOnline: Boolean
)

class DeviceResourceMonitor(private val context: Context) {
    fun snapshot(): DeviceTelemetry {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val runtime = Runtime.getRuntime()
        val heapUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)
        val heapMaxMb = runtime.maxMemory() / (1024L * 1024L)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val isPowerSave = pm.isPowerSaveMode
        val (thermalLabel, isHot) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Cool" to false
                PowerManager.THERMAL_STATUS_LIGHT -> "Warm" to false
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate" to false
                PowerManager.THERMAL_STATUS_SEVERE -> "Hot (Throttling)" to true
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical Heat" to true
                else -> "Normal" to false
            }
        } else {
            "Normal" to false
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null
        val isOnline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        return DeviceTelemetry(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            appHeapUsedMb = heapUsedMb,
            appHeapMaxMb = heapMaxMb,
            isLowMemory = memInfo.lowMemory || availRamMb < 260L,
            isLowRamDevice = am.isLowRamDevice || totalRamMb <= 4300L,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            isPowerSaveMode = isPowerSave,
            thermalStatusLabel = thermalLabel,
            isThermalThrottling = isHot,
            isWifiConnected = isWifi,
            isOnline = isOnline
        )
    }
}
