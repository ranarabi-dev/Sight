package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsPaused
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.ActiveLocation
import com.example.data.model.HelpRequest
import com.example.data.model.RequestStatus
import com.example.data.model.UeCampusData
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.VolunteerRating
import com.example.location.CampusLocationManager
import com.example.location.CampusLocationState
import com.example.location.VolunteerNotificationHelper
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.TealAcoustic
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.launch

@Composable
fun VolunteerDashboardScreen(
    profile: UserProfile,
    openRequestsState: UiState<List<HelpRequest>>,
    volunteerMissionsState: UiState<List<HelpRequest>>,
    ratingsState: UiState<List<VolunteerRating>>,
    activeLocation: ActiveLocation?,
    statusMessage: String?,
    onUpdateAvailability: (Boolean, String) -> Unit,
    onAcceptRequest: (HelpRequest, Double, Double) -> Unit,
    onCompleteMission: (HelpRequest) -> Unit,
    onCancelMission: (HelpRequest) -> Unit,
    onSubmitFeedback: (String, String) -> Unit,
    onResetAccountForRoleSwitch: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locationManager = remember(context) { CampusLocationManager(context) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val missions = (volunteerMissionsState as? UiState.Success)?.data.orEmpty()
    val activeMission = missions.firstOrNull { RequestStatus.fromRaw(it.status) == RequestStatus.ACCEPTED }

    var volunteerLat by remember { mutableStateOf(UeCampusData.CAMPUS_CENTER_LAT) }
    var volunteerLng by remember { mutableStateOf(UeCampusData.CAMPUS_CENTER_LNG) }
    var hasLocationPermission by remember { mutableStateOf(locationManager.hasLocationPermission()) }

    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasLocationPermission = locationManager.hasLocationPermission()
        if (hasLocationPermission) {
            scope.launch {
                val st = locationManager.resolveCurrentCampusLocation()
                if (st is CampusLocationState.Resolved) {
                    volunteerLat = st.lat
                    volunteerLng = st.lng
                }
            }
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {}

    LaunchedEffect(Unit) {
        if (locationManager.hasLocationPermission()) {
            hasLocationPermission = true
            val st = locationManager.resolveCurrentCampusLocation()
            if (st is CampusLocationState.Resolved) {
                volunteerLat = st.lat
                volunteerLng = st.lng
            }
        } else {
            locationPermLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasLocationPermission = locationManager.hasLocationPermission()
                if (hasLocationPermission) {
                    scope.launch {
                        val st = locationManager.resolveCurrentCampusLocation()
                        if (st is CampusLocationState.Resolved) {
                            volunteerLat = st.lat
                            volunteerLng = st.lng
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            locationManager.observeLocationUpdates().collect { loc ->
                volunteerLat = loc.latitude
                volunteerLng = loc.longitude
            }
        }
    }

    // Show Volunteer-Only Live Map immediately when a request is accepted
    if (activeMission != null) {
        VolunteerLiveMapScreen(
            mission = activeMission,
            activeLocation = activeLocation,
            volunteerCurrentLat = volunteerLat,
            volunteerCurrentLng = volunteerLng,
            onCompleteMission = { onCompleteMission(activeMission) },
            onCancelMission = { onCancelMission(activeMission) }
        )
        return
    }

    // Trigger local alert notification when Available and new open request arrives
    val openRequests = (openRequestsState as? UiState.Success)?.data.orEmpty()
    var seenRequestIds by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(openRequests, profile.available) {
        if (profile.available) {
            val newOnes = openRequests.filter { it.id !in seenRequestIds }
            newOnes.forEach { req ->
                VolunteerNotificationHelper.notifyNewRequest(context, req)
            }
        }
        seenRequestIds = openRequests.map { it.id }.toSet()
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }

    val ratings = (ratingsState as? UiState.Success)?.data.orEmpty()
    val avgRating = if (ratings.isNotEmpty()) ratings.map { it.averageScore }.average() else profile.averageRating
    val completedEscortsCount = missions.count { RequestStatus.fromRaw(it.status) == RequestStatus.COMPLETED }

    if (selectedTab != 0) {
        BackHandler { selectedTab = 0 }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home") },
                    modifier = Modifier.testTag("volunteer_nav_home")
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Star, contentDescription = "History and Ratings") },
                    label = { Text("History") },
                    modifier = Modifier.testTag("volunteer_nav_history")
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Person, contentDescription = "Account") },
                    label = { Text("Account") },
                    modifier = Modifier.testTag("volunteer_nav_account")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (selectedTab == 2) {
                AccountTabContent(
                    profile = profile,
                    role = UserRole.VOLUNTEER,
                    completedEscortsCount = completedEscortsCount,
                    averageRating = avgRating,
                    onOpenFeedback = { showFeedbackDialog = true },
                    onResetAccountForRoleSwitch = onResetAccountForRoleSwitch,
                    onSignOut = onSignOut,
                    modifier = Modifier.widthIn(max = 600.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                item {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "SIGHT • VOLUNTEER",
                            style = MaterialTheme.typography.labelMedium,
                            color = TealAcoustic
                        )
                        Text(
                            text = profile.fullName,
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "${profile.department} • ${profile.rollNumber}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Availability & Schedule Control Card (Quiet Sighted-First Visual UI)
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (profile.available) TealAcoustic.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        imageVector = if (profile.available) Icons.Default.NotificationsActive else Icons.Default.NotificationsPaused,
                                        contentDescription = null,
                                        tint = if (profile.available) TealAcoustic else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = if (profile.available) "Available for Escorts" else "Currently Unavailable",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (profile.available) "Receiving live campus requests" else "Incoming request alerts paused",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = profile.available,
                                    onCheckedChange = { wantAvailable ->
                                        if (wantAvailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !VolunteerNotificationHelper.hasNotificationPermission(context)
                                        ) {
                                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        onUpdateAvailability(wantAvailable, profile.activeSchedule)
                                    },
                                    modifier = Modifier.testTag("volunteer_availability_switch")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = profile.activeSchedule.ifBlank { "Set active hours" },
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                OutlinedButton(
                                    onClick = { showScheduleDialog = true },
                                    modifier = Modifier.testTag("edit_schedule_button")
                                ) {
                                    Text("Edit Hours")
                                }
                            }
                        }
                    }
                }

                statusMessage?.let { msg ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = msg, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                if (selectedTab == 0) {
                    item {
                        Text(
                            text = "Nearby Confirmed Requests",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    if (!profile.available) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp).fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        Icons.Default.NotificationsPaused,
                                        contentDescription = null,
                                        modifier = Modifier.size(40.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "You are marked Unavailable",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Toggle Available above whenever you are on UE Township Campus and ready to assist.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        when (openRequestsState) {
                            is UiState.Loading -> {
                                item {
                                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                }
                            }
                            is UiState.Error -> {
                                item {
                                    Text(
                                        text = openRequestsState.message,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            is UiState.Success -> {
                                if (openRequests.isEmpty()) {
                                    item {
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(24.dp).fillMaxWidth(),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = TealAcoustic,
                                                    modifier = Modifier.size(40.dp)
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                Text(
                                                    text = "No pending requests right now",
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                                Text(
                                                    text = "You will be notified immediately when a student confirms a help request.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    items(openRequests, key = { it.id }) { req ->
                                        val targetLat = req.pickupLat.takeIf { it != 0.0 } ?: req.destLat
                                        val targetLng = req.pickupLng.takeIf { it != 0.0 } ?: req.destLng
                                        val estDist = UeCampusData.distanceMeters(
                                            volunteerLat, volunteerLng, targetLat, targetLng
                                        ).toInt()
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(18.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = req.studentName,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Surface(
                                                        color = AmberBeacon.copy(alpha = 0.2f),
                                                        shape = RoundedCornerShape(8.dp)
                                                    ) {
                                                        Text(
                                                            text = "~$estDist m",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = "Pickup: ${req.pickupLandmark}",
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                Text(
                                                    text = "Destination: ${req.destination}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Button(
                                                    onClick = { onAcceptRequest(req, volunteerLat, volunteerLng) },
                                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(52.dp)
                                                        .testTag("accept_request_${req.id}")
                                                ) {
                                                    Text("Accept & Open Live Campus Map", fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = AmberBeacon, modifier = Modifier.size(36.dp))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Average Rating: ${"%.1f".format(avgRating)} / 5.0",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "${ratings.size} student review(s) • ${missions.count { RequestStatus.fromRaw(it.status) == RequestStatus.COMPLETED }} completed escorts",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    items(ratings, key = { it.id }) { rating ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Score: ${"%.2f".format(rating.averageScore)} / 5.0",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Behaviour ${rating.behaviour} • Cooperation ${rating.cooperation} • Punctuality ${rating.punctuality} • Helpfulness ${rating.helpfulness}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (rating.comment.isNotBlank()) {
                                    Text(text = "\"${rating.comment}\"", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }

    if (showScheduleDialog) {
        var scheduleDraft by remember { mutableStateOf(profile.activeSchedule) }
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            title = { Text("Active Campus Schedule") },
            text = {
                OutlinedTextField(
                    value = scheduleDraft,
                    onValueChange = { scheduleDraft = it },
                    label = { Text("Weekly / Daily Active Hours") },
                    placeholder = { Text("Mon-Fri 08:30 AM - 04:00 PM") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateAvailability(profile.available, scheduleDraft)
                        showScheduleDialog = false
                    }
                ) {
                    Text("Save Schedule")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showScheduleDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showFeedbackDialog) {
        var feedbackText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFeedbackDialog = false },
            title = { Text("Volunteer Feedback") },
            text = {
                OutlinedTextField(
                    value = feedbackText,
                    onValueChange = { feedbackText = it },
                    label = { Text("Share campus or app feedback") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitFeedback("volunteer", feedbackText)
                        showFeedbackDialog = false
                    },
                    enabled = feedbackText.trim().length >= 3
                ) {
                    Text("Submit")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showFeedbackDialog = false }) { Text("Close") }
            }
        )
    }
}
