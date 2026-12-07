package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.data.model.CampusLandmark
import com.example.data.model.UeCampusData
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

sealed interface CampusLocationState {
    data object Checking : CampusLocationState
    data class Resolved(
        val lat: Double,
        val lng: Double,
        val nearestLandmark: CampusLandmark,
        val onCampus: Boolean,
        val placeLabel: String,
        val distanceFromCampusMeters: Int
    ) : CampusLocationState

    data class Unavailable(val reason: String) : CampusLocationState
}

class CampusLocationManager(context: Context) {
    private val appContext = context.applicationContext
    private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
    private val systemLocationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isDeviceLocationEnabled(): Boolean {
        return systemLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            systemLocationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    @SuppressLint("MissingPermission")
    suspend fun resolveCurrentCampusLocation(): CampusLocationState {
        if (!hasLocationPermission()) {
            return CampusLocationState.Unavailable("Location permission not granted.")
        }
        if (!isDeviceLocationEnabled()) {
            return CampusLocationState.Unavailable("Device GPS/Location is turned off.")
        }
        return try {
            val freshToken = CancellationTokenSource()
            val freshReq = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(0L)
                .setDurationMillis(7000L)
                .build()

            val loc: Location? = runCatching {
                fusedClient.getCurrentLocation(freshReq, freshToken.token).await()
            }.getOrNull()
                ?: runCatching {
                    val balancedReq = CurrentLocationRequest.Builder()
                        .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                        .setMaxUpdateAgeMillis(15_000L)
                        .setDurationMillis(5000L)
                        .build()
                    fusedClient.getCurrentLocation(balancedReq, CancellationTokenSource().token).await()
                }.getOrNull()
                ?: runCatching { fusedClient.lastLocation.await() }.getOrNull()
                ?: runCatching {
                    listOfNotNull(
                        systemLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER),
                        systemLocationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    ).maxByOrNull { it.time }
                }.getOrNull()

            if (loc != null) {
                buildResolvedState(loc)
            } else {
                CampusLocationState.Unavailable("Unable to obtain location fix right now.")
            }
        } catch (e: Exception) {
            CampusLocationState.Unavailable(e.localizedMessage ?: "Location unavailable.")
        }
    }

    suspend fun buildResolvedState(loc: Location): CampusLocationState.Resolved {
        val landmark = UeCampusData.nearestLandmark(loc.latitude, loc.longitude)
        val distanceFromCampus = UeCampusData.distanceMeters(
            loc.latitude,
            loc.longitude,
            UeCampusData.CAMPUS_CENTER_LAT,
            UeCampusData.CAMPUS_CENTER_LNG
        ).toInt()
        val onCampus = UeCampusData.isWithinCampusBounds(loc.latitude, loc.longitude)
        val placeLabel = if (onCampus) {
            landmark.name
        } else {
            reverseGeocodeLabel(loc.latitude, loc.longitude)
                ?: "${"%.5f".format(Locale.US, loc.latitude)}, ${"%.5f".format(Locale.US, loc.longitude)}"
        }
        return CampusLocationState.Resolved(
            lat = loc.latitude,
            lng = loc.longitude,
            nearestLandmark = landmark,
            onCampus = onCampus,
            placeLabel = placeLabel,
            distanceFromCampusMeters = distanceFromCampus
        )
    }

    private suspend fun reverseGeocodeLabel(lat: Double, lng: Double): String? {
        if (!Geocoder.isPresent()) return null
        return kotlinx.coroutines.withTimeoutOrNull(2500L) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val geocoder = Geocoder(appContext, Locale.getDefault())
                    val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        suspendCancellableCoroutine { cont ->
                            geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (cont.isActive) cont.resume(addresses.firstOrNull())
                                }

                                override fun onError(errorMessage: String?) {
                                    if (cont.isActive) cont.resume(null)
                                }
                            })
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                    }
                    address?.let { addr ->
                        listOfNotNull(
                            addr.featureName?.takeIf { !it.matches(Regex("^\\d+$")) },
                            addr.thoroughfare,
                            addr.subLocality,
                            addr.locality
                        ).distinct().take(2).joinToString(", ").ifBlank {
                            addr.getAddressLine(0)?.take(80)
                        }
                    }
                }.getOrNull()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(): Flow<Location> = callbackFlow {
        if (!hasLocationPermission() || !isDeviceLocationEnabled()) {
            close()
            return@callbackFlow
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
            .setMinUpdateIntervalMillis(3000L)
            .setMinUpdateDistanceMeters(3f)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(it) }
            }
        }
        fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        awaitClose { fusedClient.removeLocationUpdates(callback) }
    }

    companion object {
        // Quota protection: emit Firestore GPS update only every 6 seconds or >= 5 meters moved
        fun shouldEmitLocationUpdate(
            lastLat: Double?,
            lastLng: Double?,
            lastTimestampMs: Long,
            newLat: Double,
            newLng: Double,
            nowMs: Long
        ): Boolean {
            if (lastLat == null || lastLng == null) return true
            val elapsedMs = nowMs - lastTimestampMs
            if (elapsedMs >= 6000L) return true
            val movedMeters = UeCampusData.distanceMeters(lastLat, lastLng, newLat, newLng)
            return movedMeters >= 5.0
        }
    }
}
