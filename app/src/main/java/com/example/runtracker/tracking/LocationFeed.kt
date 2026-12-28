package com.example.runtracker.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.runtracker.core.RawSample
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Priority

/**
 * Location updates from Fused Location when Google Play services is present,
 * otherwise from the platform GPS provider.
 */
class LocationFeed(
    private val context: Context,
    private val onSample: (RawSample) -> Unit,
) {
    companion object {
        /** One fix per second while a run or the Run screen preview is active. */
        const val UPDATE_MS = 1_000L
        const val MIN_UPDATE_MS = 500L
    }

    private var fused: FusedLocationProviderClient? = null
    private var fusedCallback: LocationCallback? = null
    private var manager: LocationManager? = null
    private var listener: LocationListener? = null

    /** Only precise (fine) location is accepted. Approximate location is too coarse for distance. */
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (!hasPermission()) return false
        stop()
        val play = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        return if (play) startFused() || startPlatform() else startPlatform()
    }

    @SuppressLint("MissingPermission")
    private fun startFused(): Boolean = try {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_MS)
            .setMinUpdateIntervalMillis(MIN_UPDATE_MS)
            .build()
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { deliver(it) }
            }
        }
        client.requestLocationUpdates(request, cb, Looper.getMainLooper())
        fused = client
        fusedCallback = cb
        true
    } catch (e: Exception) {
        false
    }

    @SuppressLint("MissingPermission")
    private fun startPlatform(): Boolean {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val l = LocationListener { deliver(it) }
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                false
            } else {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, UPDATE_MS, 0f, l, Looper.getMainLooper())
                manager = lm
                listener = l
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        fusedCallback?.let { fused?.removeLocationUpdates(it) }
        fusedCallback = null
        fused = null
        listener?.let { manager?.removeUpdates(it) }
        listener = null
        manager = null
    }

    private fun deliver(loc: Location) {
        onSample(
            RawSample(
                lat = loc.latitude,
                lon = loc.longitude,
                altM = if (loc.hasAltitude()) loc.altitude else null,
                timeMs = loc.elapsedRealtimeNanos / 1_000_000L,
                wallMs = loc.time,
                accuracyM = if (loc.hasAccuracy()) loc.accuracy else Float.MAX_VALUE,
                speedMps = if (loc.hasSpeed()) loc.speed else null,
            ),
        )
    }
}
