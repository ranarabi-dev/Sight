package com.example.ui.screens

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.OvalShape
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.ActiveLocation
import com.example.data.model.HelpRequest
import com.example.data.model.UeCampusData
import com.example.data.model.UserRole
import com.example.location.LocationTrackingService
import com.example.ui.theme.CrimsonSos
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.TealAcoustic
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

@Composable
fun VolunteerLiveMapScreen(
    mission: HelpRequest,
    activeLocation: ActiveLocation?,
    volunteerCurrentLat: Double,
    volunteerCurrentLng: Double,
    onCompleteMission: () -> Unit,
    onCancelMission: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showLeaveWarning by remember { mutableStateOf(false) }

    // Predictive Back / BackHandler protection so volunteer never exits active mission accidentally
    BackHandler {
        showLeaveWarning = true
    }

    // Start foreground location service while escort mission is active
    DisposableEffect(mission.id) {
        Configuration.getInstance().userAgentValue = context.packageName
        LocationTrackingService.start(context, mission.id, UserRole.VOLUNTEER)
        onDispose {
            LocationTrackingService.stop(context)
        }
    }

    val studentLat = activeLocation?.studentLat?.takeIf { it != 0.0 }
        ?: mission.pickupLat.takeIf { it != 0.0 }
        ?: mission.destLat
    val studentLng = activeLocation?.studentLng?.takeIf { it != 0.0 }
        ?: mission.pickupLng.takeIf { it != 0.0 }
        ?: mission.destLng
    val volLat = activeLocation?.volunteerLat?.takeIf { it != 0.0 } ?: volunteerCurrentLat
    val volLng = activeLocation?.volunteerLng?.takeIf { it != 0.0 } ?: volunteerCurrentLng

    val distanceToStudent = UeCampusData.distanceMeters(volLat, volLng, studentLat, studentLng).toInt()
    val distanceToDest = UeCampusData.distanceMeters(studentLat, studentLng, mission.destLat, mission.destLng).toInt()

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(18.0)
            controller.setCenter(GeoPoint(studentLat, studentLng))
        }
    }

    var centeredLiveStudent by remember(mission.id) { mutableStateOf(false) }
    LaunchedEffect(activeLocation?.studentLat, activeLocation?.studentLng) {
        val liveLat = activeLocation?.studentLat?.takeIf { it != 0.0 }
        val liveLng = activeLocation?.studentLng?.takeIf { it != 0.0 }
        if (!centeredLiveStudent && liveLat != null && liveLng != null) {
            centeredLiveStudent = true
            mapView.controller.animateTo(GeoPoint(liveLat, liveLng))
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Top Mission Header
        Surface(
            color = NavyPrimary,
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "ACTIVE ESCORT • LIVE CAMPUS MAP",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFFBBF24)
                )
                Text(
                    text = "Assisting ${mission.studentName}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${mission.pickupLandmark} → ${mission.destination}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null, tint = Color(0xFF5EEAD4))
                        Spacer(Modifier.width(4.dp))
                        Text("$distanceToStudent m to student", style = MaterialTheme.typography.labelLarge)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color(0xFFFBBF24))
                        Spacer(Modifier.width(4.dp))
                        Text("$distanceToDest m trip", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // OpenStreetMap Interactive View
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { mapView },
                update = { view ->
                    view.overlays.clear()

                    val volPoint = GeoPoint(volLat, volLng)
                    val studentPoint = GeoPoint(studentLat, studentLng)
                    val destPoint = GeoPoint(mission.destLat, mission.destLng)

                    // Route line: Volunteer -> Student -> Destination
                    val routeLine = Polyline(view).apply {
                        setPoints(listOf(volPoint, studentPoint, destPoint))
                        outlinePaint.color = AndroidColor.parseColor("#0B1F3A")
                        outlinePaint.strokeWidth = 8f
                    }
                    view.overlays.add(routeLine)

                    // Volunteer Blue Marker
                    val volMarker = Marker(view).apply {
                        position = volPoint
                        title = "You (Volunteer)"
                        icon = createDotDrawable(AndroidColor.parseColor("#2563EB"), 38)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    }
                    view.overlays.add(volMarker)

                    // Student Red Beacon Marker
                    val studentMarker = Marker(view).apply {
                        position = studentPoint
                        title = "${mission.studentName} (${mission.pickupLandmark})"
                        icon = createDotDrawable(AndroidColor.parseColor("#DC2626"), 44)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    }
                    view.overlays.add(studentMarker)

                    // Destination Green Pin
                    val destMarker = Marker(view).apply {
                        position = destPoint
                        title = "Destination: ${mission.destination}"
                        icon = createDotDrawable(AndroidColor.parseColor("#0D9488"), 40)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    }
                    view.overlays.add(destMarker)

                    view.invalidate()
                },
                modifier = Modifier.fillMaxSize().testTag("volunteer_osm_map")
            )

            // Legend Pill
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.94f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Blue: You", color = Color(0xFF2563EB), style = MaterialTheme.typography.labelMedium)
                    Text("Red: Student", color = CrimsonSos, style = MaterialTheme.typography.labelMedium)
                    Text("Teal: Destination", color = TealAcoustic, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Bottom Controls: Google Maps Walking Intent + Complete / Cancel
        Surface(
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val gmmUri = Uri.parse(
                            "https://www.google.com/maps/dir/?api=1&destination=$studentLat,$studentLng&travelmode=walking"
                        )
                        val mapIntent = Intent(Intent.ACTION_VIEW, gmmUri)
                        context.startActivity(mapIntent)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("launch_google_maps_button")
                ) {
                    Icon(Icons.Default.Navigation, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Turn-by-Turn Google Maps Walking")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showLeaveWarning = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("volunteer_cancel_mission_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = CrimsonSos)
                        Spacer(Modifier.width(6.dp))
                        Text("Cancel", color = CrimsonSos)
                    }
                    Button(
                        onClick = onCompleteMission,
                        colors = ButtonDefaults.buttonColors(containerColor = TealAcoustic, contentColor = Color.White),
                        modifier = Modifier
                            .weight(1.6f)
                            .height(52.dp)
                            .testTag("volunteer_complete_mission_button")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Mark Escort Completed", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showLeaveWarning) {
        AlertDialog(
            onDismissRequest = { showLeaveWarning = false },
            title = { Text("Active Volunteer Session") },
            text = { Text("You are currently assisting ${mission.studentName}. Do you want to stay on this escort or cancel it?") },
            confirmButton = {
                Button(onClick = { showLeaveWarning = false }) {
                    Text("Stay on Escort")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showLeaveWarning = false
                        onCancelMission()
                    }
                ) {
                    Text("Cancel Escort", color = CrimsonSos)
                }
            }
        )
    }
}

private fun createDotDrawable(colorInt: Int, sizePx: Int): ShapeDrawable {
    return ShapeDrawable(OvalShape()).apply {
        intrinsicWidth = sizePx
        intrinsicHeight = sizePx
        paint.color = colorInt
        paint.style = Paint.Style.FILL
        paint.isAntiAlias = true
    }
}
