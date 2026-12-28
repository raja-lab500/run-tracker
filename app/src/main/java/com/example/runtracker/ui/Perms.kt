package com.example.runtracker.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/** How much location the user allowed. Only [PRECISE] is enough for run tracking. */
enum class Precision { NONE, APPROXIMATE, PRECISE }

/** Permission checks for run tracking. Precise location is required; notifications are asked for but optional. */
object Perms {
    fun precision(context: Context): Precision = when {
        granted(context, Manifest.permission.ACCESS_FINE_LOCATION) -> Precision.PRECISE
        granted(context, Manifest.permission.ACCESS_COARSE_LOCATION) -> Precision.APPROXIMATE
        else -> Precision.NONE
    }

    /** True when the phone's GPS or network location is switched on. */
    fun locationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    fun notificationsGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS)

    /** First ask: precise and approximate together, plus notifications on Android 13 and later. */
    fun runRequest(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    /** Asks for precise location only, used when the user chose approximate. */
    fun preciseRequest(): Array<String> = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun appSettings(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun locationSettings(): Intent =
        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun exactAlarmSettings(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
