package com.example.location

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.UserRole
import com.example.data.repository.HelpRequestRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class LocationTrackingService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trackingJob: Job? = null

    private var lastLat: Double? = null
    private var lastLng: Double? = null
    private var lastWriteMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                trackingJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val requestId = intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty()
                val roleRaw = intent.getStringExtra(EXTRA_ROLE).orEmpty()
                val role = UserRole.fromRaw(roleRaw)
                if (requestId.isBlank()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val hasLocPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (!hasLocPerm) {
                    Log.w(TAG, "Location permission missing; skipping foreground tracking service.")
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureNotificationChannel()
                try {
                    startForeground(NOTIFICATION_ID, buildNotification(role))
                } catch (e: SecurityException) {
                    Log.w(TAG, "Foreground location service denied by OS: ${e.message}")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startTracking(requestId, role)
            }
        }
        return START_STICKY
    }

    private fun startTracking(requestId: String, role: UserRole) {
        trackingJob?.cancel()
        val databaseId = getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        val auth = FirebaseAuth.getInstance()
        val repo = HelpRequestRepository(db, auth)
        val locationManager = CampusLocationManager(this)

        trackingJob = serviceScope.launch {
            locationManager.observeLocationUpdates()
                .catch { e -> Log.w(TAG, "Location tracking flow stopped: ${e.message}") }
                .collect { loc ->
                    val now = System.currentTimeMillis()
                    if (CampusLocationManager.shouldEmitLocationUpdate(
                            lastLat = lastLat,
                            lastLng = lastLng,
                            lastTimestampMs = lastWriteMs,
                            newLat = loc.latitude,
                            newLng = loc.longitude,
                            nowMs = now
                        )
                    ) {
                        lastLat = loc.latitude
                        lastLng = loc.longitude
                        lastWriteMs = now
                        if (role == UserRole.STUDENT) {
                            repo.updateStudentCoordinates(requestId, loc.latitude, loc.longitude)
                        } else {
                            repo.updateVolunteerCoordinates(requestId, loc.latitude, loc.longitude)
                        }
                    }
                }
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sight Active Escort Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps live campus GPS tracking active during an ongoing volunteer escort."
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(role: UserRole): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = if (role == UserRole.VOLUNTEER) {
            "Sharing live campus route to student"
        } else {
            "Sharing live campus location with assigned volunteer"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Sight Escort Active")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    override fun onDestroy() {
        trackingJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LocationTrackingSvc"
        private const val CHANNEL_ID = "sight_escort_tracking"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.sight.START_TRACKING"
        const val ACTION_STOP = "com.example.sight.STOP_TRACKING"
        const val EXTRA_REQUEST_ID = "extra_request_id"
        const val EXTRA_ROLE = "extra_role"

        fun start(context: Context, requestId: String, role: UserRole) {
            val hasLocPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!hasLocPerm) {
                Log.w(TAG, "Cannot start LocationTrackingService without location permission")
                return
            }
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_REQUEST_ID, requestId)
                putExtra(EXTRA_ROLE, role.wireValue)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
