package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Sos
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ActiveLocation
import com.example.data.model.CampusLandmark
import com.example.data.model.HelpRequest
import com.example.data.model.NavigationStep
import com.example.data.model.RequestStatus
import com.example.data.model.UeCampusData
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.location.CampusLocationManager
import com.example.location.CampusLocationState
import com.example.location.LocationTrackingService
import com.example.ui.theme.AmberBright
import com.example.ui.theme.CrimsonSos
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.StudentDarkBg
import com.example.ui.theme.StudentDarkCard
import com.example.ui.theme.TealBright
import com.example.ui.viewmodel.UiState
import com.example.voice.VoiceEngine
import com.example.voice.VolumeTriggerBus
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudentDashboardScreen(
    profile: UserProfile,
    requestsState: UiState<List<HelpRequest>>,
    activeLocation: ActiveLocation?,
    pendingRatingRequest: HelpRequest?,
    statusMessage: String?,
    voiceEngine: VoiceEngine,
    onCreateConfirmedRequest: (String, Double, Double, CampusLandmark, String?) -> Unit,
    onCompleteRequest: (HelpRequest) -> Unit,
    onCancelRequest: (HelpRequest) -> Unit,
    onSubmitRating: (HelpRequest, Int, Int, Int, Int, String) -> Unit,
    onDismissRating: () -> Unit,
    onSubmitFeedback: (String, String) -> Unit,
    onResetAccountForRoleSwitch: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val locationManager = remember(context) { CampusLocationManager(context) }

    val isListening by voiceEngine.isListening.collectAsStateWithLifecycle()
    val isSpeaking by voiceEngine.isSpeaking.collectAsStateWithLifecycle()
    val lastTranscript by voiceEngine.lastTranscript.collectAsStateWithLifecycle()

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasLocationPermission by remember { mutableStateOf(locationManager.hasLocationPermission()) }

    var locationState by remember { mutableStateOf<CampusLocationState>(CampusLocationState.Checking) }
    var manualPickupLandmark by remember { mutableStateOf<CampusLandmark?>(null) }
    var selectedDestination by remember { mutableStateOf<CampusLandmark?>(null) }
    var awaitingPickupFallback by remember { mutableStateOf(false) }
    var pendingConfirmationTrip by remember { mutableStateOf<PendingConfirmationTrip?>(null) }
    var voiceLoopActive by remember { mutableStateOf(true) }

    var activeAudioRouteSteps by remember { mutableStateOf<List<NavigationStep>>(emptyList()) }
    var activeAudioStepIndex by remember { mutableIntStateOf(0) }

    var showSosConfirmDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }

    val requests = (requestsState as? UiState.Success)?.data.orEmpty()
    val activeRequest = requests.firstOrNull {
        val st = RequestStatus.fromRaw(it.status)
        st == RequestStatus.OPEN || st == RequestStatus.ACCEPTED
    }

    // Resolve GPS automatically whenever location permission & device GPS are enabled
    suspend fun refreshGps() {
        locationState = CampusLocationState.Checking
        val resolved = locationManager.resolveCurrentCampusLocation()
        locationState = resolved
        if (resolved is CampusLocationState.Unavailable) {
            awaitingPickupFallback = true
        } else if (resolved is CampusLocationState.Resolved) {
            awaitingPickupFallback = false
        }
    }

    val studentPermsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAudioPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        hasLocationPermission = locationManager.hasLocationPermission()
        if (hasAudioPermission) {
            scope.launch { refreshGps() }
        } else {
            voiceEngine.speak("Audio permission is mandatory for Visually Impaired Student mode. Please allow microphone access to proceed.")
        }
    }

    fun triggerVoiceCapture() {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            return
        }
        voiceEngine.startListening(
            onResult = { spoken ->
                val lower = spoken.lowercase()
                when {
                    pendingConfirmationTrip != null -> {
                        val trip = pendingConfirmationTrip!!
                        if (lower.contains("confirm") || lower.contains("yes") || lower.contains("send")) {
                            pendingConfirmationTrip = null
                            onCreateConfirmedRequest(trip.pickupName, trip.pickupLat, trip.pickupLng, trip.destination, null)
                            voiceEngine.speak("Confirmed. Request sent to available volunteers. You can say Cancel Request or tap Cancel Request anytime if you change your mind.")
                        } else if (lower.contains("cancel") || lower.contains("no") || lower.contains("change")) {
                            pendingConfirmationTrip = null
                            selectedDestination = null
                            activeAudioRouteSteps = emptyList()
                            voiceEngine.speak("Request cancelled. Say your target destination whenever ready.")
                        } else {
                            voiceEngine.speak("Please say Confirm to send this request, or Cancel to change it.")
                        }
                    }
                    showSosConfirmDialog -> {
                        if (lower.contains("confirm") || lower.contains("yes") || lower.contains("call") || lower.contains("dial")) {
                            showSosConfirmDialog = false
                            val emergencyNum = profile.emergencyContact.trim()
                            if (emergencyNum.isNotEmpty()) {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$emergencyNum")))
                            } else {
                                voiceEngine.speak("No emergency contact number is registered in your profile.")
                            }
                        } else if (lower.contains("cancel") || lower.contains("no")) {
                            showSosConfirmDialog = false
                            voiceEngine.speak("Emergency SOS cancelled.")
                        }
                    }
                    lower.contains("sos") || lower.contains("emergency") || lower.contains("danger") -> {
                        showSosConfirmDialog = true
                        voiceEngine.speak("Emergency SOS opened. Say Confirm to call your emergency contact, or Cancel.")
                    }
                    activeRequest != null -> {
                        if (lower.contains("cancel") || lower.contains("stop")) {
                            onCancelRequest(activeRequest)
                            selectedDestination = null
                            activeAudioRouteSteps = emptyList()
                            activeAudioStepIndex = 0
                            voiceEngine.speak("Your request has been cancelled.")
                        } else if (lower.contains("arrived") || lower.contains("complete")) {
                            if (RequestStatus.fromRaw(activeRequest.status) == RequestStatus.ACCEPTED) {
                                onCompleteRequest(activeRequest)
                                activeAudioRouteSteps = emptyList()
                            } else {
                                voiceEngine.speak("Still waiting for a volunteer. Say Cancel Request anytime if you want to cancel.")
                            }
                        } else {
                            voiceEngine.speak("Your request to ${activeRequest.destination} is active. Say Cancel Request anytime to cancel it.")
                        }
                    }
                    awaitingPickupFallback && manualPickupLandmark == null -> {
                        val matchedPickup = UeCampusData.matchLandmark(spoken)
                        if (matchedPickup != null) {
                            manualPickupLandmark = matchedPickup
                            awaitingPickupFallback = false
                            voiceEngine.speak("Current location set to ${matchedPickup.name}. Now say your target destination.")
                        } else {
                            voiceEngine.speak("I heard $spoken. Please say a campus location like Old Township Block, Admin Block, Library, or Auditorium.")
                        }
                    }
                    else -> {
                        val matchedDest = UeCampusData.matchLandmark(spoken)
                        if (matchedDest != null) {
                            selectedDestination = matchedDest
                            val resolvedLoc = locationState as? CampusLocationState.Resolved
                            val pickupName = manualPickupLandmark?.name ?: resolvedLoc?.placeLabel
                            val pickupLat = manualPickupLandmark?.lat ?: resolvedLoc?.lat
                            val pickupLng = manualPickupLandmark?.lng ?: resolvedLoc?.lng
                            if (pickupName == null || pickupLat == null || pickupLng == null) {
                                awaitingPickupFallback = true
                                voiceEngine.speak("Destination ${matchedDest.name} selected. Device GPS is unavailable. Where are you on campus right now?")
                            } else {
                                pendingConfirmationTrip = PendingConfirmationTrip(pickupName, pickupLat, pickupLng, matchedDest)
                                voiceEngine.speak(
                                    "You are at $pickupName and want to go to ${matchedDest.name}. Say Confirm to send this request to a volunteer, or Cancel to change it."
                                ) {
                                    if (voiceLoopActive) triggerVoiceCapture()
                                }
                            }
                        } else {
                            voiceEngine.speak("Did not match $spoken to a campus location. Try Admin Block, Education Department, Library, Cafeteria, or Auditorium.")
                        }
                    }
                }
            },
            onError = { msg ->
                voiceEngine.speak(msg)
            }
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            triggerVoiceCapture()
        } else {
            voiceEngine.speak("Audio permission is mandatory for Visually Impaired Student mode. Please allow microphone access to continue.")
        }
    }

    // Request mandatory Audio permission + Location permission for Visually Impaired Student
    LaunchedEffect(Unit) {
        val hasLocation = locationManager.hasLocationPermission()
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = hasMic
        if (hasLocation && hasMic) {
            refreshGps()
        }
        val missing = buildList {
            if (!hasMic) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (!hasLocation) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        if (missing.isNotEmpty()) {
            studentPermsLauncher.launch(missing.toTypedArray())
        }
    }

    // Re-check audio & location permissions and auto-measure current location on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val micNow = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val locNow = locationManager.hasLocationPermission()
                hasAudioPermission = micNow
                hasLocationPermission = locNow
                if (micNow && locNow) {
                    scope.launch { refreshGps() }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Stream live GPS updates whenever permission and device Location are ON
    LaunchedEffect(hasAudioPermission, hasLocationPermission) {
        if (hasAudioPermission && hasLocationPermission) {
            locationManager.observeLocationUpdates().collect { loc ->
                locationState = locationManager.buildResolvedState(loc)
                awaitingPickupFallback = false
            }
        }
    }

    // Physical Volume Up trigger
    LaunchedEffect(Unit) {
        VolumeTriggerBus.triggers.collect {
            val micGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (micGranted) triggerVoiceCapture() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Initial hands-free welcome voice loop (speak once after first location resolution)
    var hasSpokenWelcome by remember(profile.userId) { mutableStateOf(false) }
    LaunchedEffect(profile.userId, locationState) {
        if (!hasSpokenWelcome && voiceLoopActive && activeRequest == null && locationState !is CampusLocationState.Checking) {
            val micGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            val prompt = when (val st = locationState) {
                is CampusLocationState.Resolved ->
                    "Welcome ${profile.fullName}. Your location is ${st.placeLabel}. Say your destination, or tap anywhere on the screen to speak."
                is CampusLocationState.Unavailable ->
                    "Welcome ${profile.fullName}. GPS is unavailable. Please say or select your current campus location."
                else -> ""
            }
            if (prompt.isNotBlank()) {
                hasSpokenWelcome = true
                voiceEngine.speak(prompt) {
                    if (voiceLoopActive && micGranted) {
                        triggerVoiceCapture()
                    }
                }
            }
        }
    }

    // Start/Stop foreground location service when volunteer accepts student's request
    val acceptedRequestId = if (activeRequest != null && RequestStatus.fromRaw(activeRequest.status) == RequestStatus.ACCEPTED) {
        activeRequest.id
    } else null

    DisposableEffect(acceptedRequestId, hasLocationPermission) {
        if (acceptedRequestId != null) {
            if (hasLocationPermission) {
                LocationTrackingService.start(context, acceptedRequestId, UserRole.STUDENT)
                voiceEngine.speak("Volunteer ${activeRequest?.volunteerName ?: "assistant"} has accepted your request and is walking toward you.")
            } else {
                voiceEngine.speak("Volunteer ${activeRequest?.volunteerName ?: "assistant"} accepted your request, but location permission is off so live GPS sharing is paused.")
            }
        }
        onDispose {
            if (acceptedRequestId != null) {
                LocationTrackingService.stop(context)
            }
        }
    }

    // Hard block Student dashboard until mandatory audio permission is granted
    if (!hasAudioPermission) {
        LaunchedEffect(Unit) {
            voiceEngine.speak("Audio permission is required for Visually Impaired Student mode. Tap Grant Audio Permission or open App Settings to continue.")
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StudentDarkBg)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudentDarkCard),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .border(2.dp, AmberBright, RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = AmberBright,
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = "Audio Permission Required",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Sight Student mode cannot proceed without microphone access for hands-free voice navigation and emergency commands.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Button(
                        onClick = {
                            val perms = buildList {
                                add(Manifest.permission.RECORD_AUDIO)
                                if (!locationManager.hasLocationPermission()) {
                                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                }
                            }.toTypedArray()
                            studentPermsLauncher.launch(perms)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberBright, contentColor = NavyDeep),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("grant_mandatory_audio_button")
                    ) {
                        Text("Grant Audio Permission", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("open_app_settings_audio_button")
                    ) {
                        Text("Open App Settings", color = Color.White)
                    }
                }
            }
        }
        return
    }

    if (pendingConfirmationTrip != null) {
        BackHandler { pendingConfirmationTrip = null }
    } else if (selectedTab != 0) {
        BackHandler { selectedTab = 0 }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = StudentDarkBg,
        bottomBar = {
            NavigationBar(
                containerColor = StudentDarkCard,
                contentColor = Color.White
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = {
                        selectedTab = 0
                        voiceEngine.speak("Home tab selected.")
                    },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home", fontWeight = FontWeight.SemiBold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NavyDeep,
                        selectedTextColor = AmberBright,
                        indicatorColor = AmberBright,
                        unselectedIconColor = Color.White.copy(alpha = 0.75f),
                        unselectedTextColor = Color.White.copy(alpha = 0.75f)
                    ),
                    modifier = Modifier.testTag("student_nav_home")
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        voiceEngine.stopListening()
                        voiceEngine.speak("Account and settings opened.")
                    },
                    icon = { Icon(Icons.Default.Person, contentDescription = "Account") },
                    label = { Text("Account", fontWeight = FontWeight.SemiBold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NavyDeep,
                        selectedTextColor = AmberBright,
                        indicatorColor = AmberBright,
                        unselectedIconColor = Color.White.copy(alpha = 0.75f),
                        unselectedTextColor = Color.White.copy(alpha = 0.75f)
                    ),
                    modifier = Modifier.testTag("student_nav_account")
                )
            }
        }
    ) { innerPadding ->
        if (selectedTab == 1) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StudentDarkBg)
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                AccountTabContent(
                    profile = profile,
                    role = UserRole.STUDENT,
                    onOpenFeedback = { showFeedbackDialog = true },
                    onSpeakAnnouncement = { msg -> voiceEngine.speak(msg) },
                    onResetAccountForRoleSwitch = onResetAccountForRoleSwitch,
                    onSignOut = onSignOut,
                    modifier = Modifier.widthIn(max = 600.dp)
                )
            }
        } else {
            // Tapping empty screen surface activates voice listening immediately
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StudentDarkBg)
                    .padding(innerPadding)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Tap anywhere to start voice listening"
                    ) {
                        val micGranted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (micGranted) triggerVoiceCapture() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .align(Alignment.TopCenter)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
            // Header
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "SIGHT • STUDENT",
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberBright,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = profile.fullName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
            }

            // Huge Hands-Free Voice Trigger Banner
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isListening) TealBright else StudentDarkCard
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        2.dp,
                        if (isListening) Color.White else AmberBright,
                        RoundedCornerShape(24.dp)
                    )
                    .clickable {
                        val micGranted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (micGranted) triggerVoiceCapture() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                    .testTag("student_voice_trigger_card")
                    .semantics {
                        contentDescription = "Tap anywhere or press Volume Up to speak your campus destination."
                    }
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Default.RecordVoiceOver else Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (isListening) NavyDeep else AmberBright,
                        modifier = Modifier.size(42.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isListening -> "Listening... Speak Destination"
                                isSpeaking -> "Speaking Guidance..."
                                else -> "Tap Anywhere or Volume Up"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = if (isListening) NavyDeep else Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (lastTranscript.isNotBlank()) "Heard: \"$lastTranscript\"" else "Hands-free voice loop is ${if (voiceLoopActive) "ON" else "PAUSED"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isListening) NavyDeep.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.8f)
                        )
                    }
                    Switch(
                        checked = voiceLoopActive,
                        onCheckedChange = {
                            voiceLoopActive = it
                            if (!it) voiceEngine.stopListening()
                        },
                        modifier = Modifier.semantics { contentDescription = "Toggle automatic voice loop" }
                    )
                }
            }

            // Emergency SOS High-Contrast Button
            Button(
                onClick = {
                    showSosConfirmDialog = true
                    voiceEngine.speak("Emergency SOS selected. Confirm to call your emergency contact.")
                },
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonSos, contentColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .testTag("student_sos_button")
                    .semantics { contentDescription = "Emergency SOS Help. Opens confirmation before calling your emergency contact." }
            ) {
                Icon(imageVector = Icons.Default.Sos, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("EMERGENCY SOS HELP", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            statusMessage?.let { msg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E3A5F)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        color = AmberBright,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            // Active Request Card (if open or accepted)
            if (activeRequest != null) {
                val isAccepted = RequestStatus.fromRaw(activeRequest.status) == RequestStatus.ACCEPTED
                val distMeters = if (isAccepted && activeLocation != null) {
                    UeCampusData.distanceMeters(
                        activeLocation.studentLat,
                        activeLocation.studentLng,
                        activeLocation.volunteerLat,
                        activeLocation.volunteerLng
                    ).toInt()
                } else null

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isAccepted) Color(0xFF0F3D3E) else StudentDarkCard
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, if (isAccepted) TealBright else AmberBright, RoundedCornerShape(24.dp))
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (isAccepted) "VOLUNTEER ON THE WAY" else "SEARCHING FOR VOLUNTEER",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isAccepted) TealBright else AmberBright
                        )
                        Text(
                            text = "${activeRequest.pickupLandmark} → ${activeRequest.destination}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        if (isAccepted) {
                            Text(
                                text = "Volunteer: ${activeRequest.volunteerName ?: "Assigned"} • ${distMeters?.let { "$it meters away" } ?: "Live GPS active"}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White
                            )
                            Button(
                                onClick = { onCompleteRequest(activeRequest) },
                                colors = ButtonDefaults.buttonColors(containerColor = TealBright, contentColor = NavyDeep),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("student_complete_escort_button")
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Arrived Safely — Rate Volunteer", fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onCancelRequest(activeRequest)
                                selectedDestination = null
                                activeAudioRouteSteps = emptyList()
                                activeAudioStepIndex = 0
                                voiceEngine.speak("Request cancelled.")
                            },
                            border = BorderStroke(2.dp, CrimsonSos),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("student_cancel_request_button")
                                .semantics { contentDescription = "Cancel confirmed help request" }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("Cancel Request", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                // Smart GPS-First Pickup Card
                val resolvedState = locationState as? CampusLocationState.Resolved
                val resolvedPickupName = manualPickupLandmark?.name ?: resolvedState?.placeLabel
                val resolvedPickupLandmark = manualPickupLandmark ?: resolvedState?.nearestLandmark

                Card(
                    colors = CardDefaults.cardColors(containerColor = StudentDarkCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (resolvedState != null) Icons.Default.MyLocation else Icons.Default.LocationOff,
                                contentDescription = null,
                                tint = if (resolvedState != null) TealBright else AmberBright
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (val st = locationState) {
                                        is CampusLocationState.Checking -> "Detecting your current GPS location..."
                                        is CampusLocationState.Resolved ->
                                            manualPickupLandmark?.let { "Current Location (Selected): ${it.name}" }
                                                ?: "Current Location (GPS): ${st.placeLabel}"
                                        is CampusLocationState.Unavailable ->
                                            manualPickupLandmark?.let { "Current Location (Selected): ${it.name}" }
                                                ?: "GPS Off/Unavailable — Pick Your Current Location:"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                if (resolvedState != null) {
                                    val coordLine = "${"%.5f".format(resolvedState.lat)}, ${"%.5f".format(resolvedState.lng)}"
                                    val zoneInfo = if (resolvedState.onCampus) {
                                        "On UE Township Campus ($coordLine)"
                                    } else {
                                        "Outside UE Township Campus • ${(resolvedState.distanceFromCampusMeters / 1000.0).let { "%.1f".format(it) }} km away ($coordLine)"
                                    }
                                    Text(
                                        text = zoneInfo,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }

                        // Only ask for current location if GPS is OFF or unavailable
                        if (locationState is CampusLocationState.Unavailable) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                UeCampusData.landmarks.forEach { lm ->
                                    val picked = manualPickupLandmark?.id == lm.id
                                    Button(
                                        onClick = {
                                            manualPickupLandmark = lm
                                            awaitingPickupFallback = false
                                            voiceEngine.speak("Current location set to ${lm.name}. Now choose or speak your destination.")
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (picked) AmberBright else Color(0xFF1E3A5F),
                                            contentColor = if (picked) NavyDeep else Color.White
                                        ),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(lm.name)
                                    }
                                }
                            }
                        }
                    }
                }

                // Target Destination Picker (High-Contrast Large Buttons)
                Text(
                    text = "Where do you want to go?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = AmberBright
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    UeCampusData.landmarks.forEach { dest ->
                        val isSelected = selectedDestination?.id == dest.id
                        Button(
                            onClick = {
                                selectedDestination = dest
                                val pickupName = resolvedPickupName
                                val pickupLandmark = resolvedPickupLandmark
                                val pickupLat = manualPickupLandmark?.lat ?: resolvedState?.lat
                                val pickupLng = manualPickupLandmark?.lng ?: resolvedState?.lng
                                if (pickupName == null || pickupLandmark == null || pickupLat == null || pickupLng == null) {
                                    awaitingPickupFallback = true
                                    voiceEngine.speak("Destination ${dest.name} chosen. Please select your current location above first.")
                                } else {
                                    pendingConfirmationTrip = PendingConfirmationTrip(pickupName, pickupLat, pickupLng, dest)
                                    activeAudioRouteSteps = UeCampusData.buildAudioRouteSteps(pickupLandmark, dest)
                                    activeAudioStepIndex = 0
                                    voiceEngine.speak(
                                        "You are at $pickupName and want to go to ${dest.name}. Say Confirm to send this request to a volunteer, or Cancel to change it."
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) AmberBright else StudentDarkCard,
                                contentColor = if (isSelected) NavyDeep else Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .height(56.dp)
                                .border(1.dp, AmberBright.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .testTag("dest_btn_${dest.id}")
                        ) {
                            Text(dest.name, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Offline/Audio Route Guidance Card (No visual maps on student side)
            if (activeAudioRouteSteps.isNotEmpty()) {
                val currentStep = activeAudioRouteSteps.getOrNull(activeAudioStepIndex)
                if (currentStep != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF132D54)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TealBright, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null, tint = TealBright)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Audio Route Step ${currentStep.index} of ${activeAudioRouteSteps.size} (~${currentStep.distanceMeters}m)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TealBright
                                )
                            }
                            Text(
                                text = currentStep.instruction,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { voiceEngine.speak(currentStep.instruction) },
                                    modifier = Modifier.weight(1f).height(52.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = AmberBright)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Repeat", color = AmberBright)
                                }
                                Button(
                                    onClick = {
                                        val nextIdx = (activeAudioStepIndex + 1).coerceAtMost(activeAudioRouteSteps.lastIndex)
                                        activeAudioStepIndex = nextIdx
                                        voiceEngine.speak(activeAudioRouteSteps[nextIdx].instruction)
                                    },
                                    enabled = activeAudioStepIndex < activeAudioRouteSteps.lastIndex,
                                    colors = ButtonDefaults.buttonColors(containerColor = TealBright, contentColor = NavyDeep),
                                    modifier = Modifier.weight(1f).height(52.dp)
                                ) {
                                    Text("Next Step", fontWeight = FontWeight.Bold)
                                    Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    // Mandatory Spoken Confirmation Dialog before dispatching request
    pendingConfirmationTrip?.let { trip ->
        AlertDialog(
            onDismissRequest = { pendingConfirmationTrip = null },
            title = { Text("Confirm Volunteer Request") },
            text = {
                Text(
                    "Pickup: ${trip.pickupName}\nDestination: ${trip.destination.name}\n\nSay \"Confirm\" or tap Confirm Request to notify UE volunteers."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmationTrip = null
                        onCreateConfirmedRequest(
                            trip.pickupName,
                            trip.pickupLat,
                            trip.pickupLng,
                            trip.destination,
                            null
                        )
                        voiceEngine.speak("Confirmed. Request sent to available volunteers. You can say Cancel Request or tap Cancel Request anytime if you change your mind.")
                    },
                    modifier = Modifier.height(52.dp).testTag("confirm_dispatch_button")
                ) {
                    Text("Confirm Request", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        pendingConfirmationTrip = null
                        voiceEngine.speak("Request cancelled.")
                    },
                    modifier = Modifier.height(52.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Mandatory SOS Confirmation Dialog
    if (showSosConfirmDialog) {
        val emergencyPhone = profile.emergencyContact.trim()
        AlertDialog(
            onDismissRequest = { showSosConfirmDialog = false },
            title = { Text("Confirm Emergency SOS", color = CrimsonSos) },
            text = {
                val locInfo = (locationState as? CampusLocationState.Resolved)?.let {
                    "Current GPS: ${it.placeLabel} (${"%.4f".format(it.lat)}, ${"%.4f".format(it.lng)})"
                } ?: "Campus Zone: UE Township Campus, Lahore"
                val contactLine = if (emergencyPhone.isNotEmpty()) {
                    "Emergency Contact: $emergencyPhone"
                } else {
                    "No emergency contact number is registered in your profile."
                }
                Text("$contactLine\n\n$locInfo")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSosConfirmDialog = false
                        if (emergencyPhone.isNotEmpty()) {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$emergencyPhone")))
                        } else {
                            voiceEngine.speak("No emergency contact number is registered in your profile.")
                        }
                    },
                    enabled = emergencyPhone.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonSos, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("sos_emergency_contact_button")
                ) {
                    Icon(Icons.Default.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (emergencyPhone.isNotEmpty()) "Call $emergencyPhone" else "No Contact Saved",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showSosConfirmDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Post-Help 4-Metric Volunteer Rating Dialog
    pendingRatingRequest?.let { req ->
        PostHelpRatingDialog(
            volunteerName = req.volunteerName ?: "Volunteer",
            onDismiss = onDismissRating,
            onSubmit = { b, c, p, h, comment ->
                onSubmitRating(req, b, c, p, h, comment)
            }
        )
    }

    // General Feedback Dialog
    if (showFeedbackDialog) {
        var feedbackText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFeedbackDialog = false },
            title = { Text("Accessibility Feedback") },
            text = {
                OutlinedTextField(
                    value = feedbackText,
                    onValueChange = { feedbackText = it },
                    label = { Text("Share campus navigation or app feedback") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitFeedback("accessibility", feedbackText)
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

@Composable
private fun PostHelpRatingDialog(
    volunteerName: String,
    onDismiss: () -> Unit,
    onSubmit: (Int, Int, Int, Int, String) -> Unit
) {
    var behaviour by remember { mutableIntStateOf(5) }
    var cooperation by remember { mutableIntStateOf(5) }
    var punctuality by remember { mutableIntStateOf(5) }
    var helpfulness by remember { mutableIntStateOf(5) }
    var comment by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rate $volunteerName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                StarMetricRow("Behaviour", behaviour) { behaviour = it }
                StarMetricRow("Cooperation", cooperation) { cooperation = it }
                StarMetricRow("Punctuality", punctuality) { punctuality = it }
                StarMetricRow("Helpfulness", helpfulness) { helpfulness = it }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Feedback (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(behaviour, cooperation, punctuality, helpfulness, comment) },
                modifier = Modifier.height(50.dp).testTag("submit_rating_button")
            ) {
                Text("Submit Rating")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Later") }
        }
    )
}

@Composable
private fun StarMetricRow(
    label: String,
    score: Int,
    onScoreChange: (Int) -> Unit
) {
    Column {
        Text(text = "$label ($score/5)", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1..5).forEach { star ->
                IconButton(
                    onClick = { onScoreChange(star) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (star <= score) Icons.Default.Star else Icons.Default.StarOutline,
                        contentDescription = "$label $star stars",
                        tint = AmberBright
                    )
                }
            }
        }
    }
}

private data class PendingConfirmationTrip(
    val pickupName: String,
    val pickupLat: Double,
    val pickupLng: Double,
    val destination: CampusLandmark
)
