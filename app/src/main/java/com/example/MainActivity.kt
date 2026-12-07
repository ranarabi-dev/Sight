package com.example

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.CredentialAuthHelper
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.repository.AuthAndProfileRepository
import com.example.data.repository.HelpRequestRepository
import com.example.ui.screens.GoogleAuthScreen
import com.example.ui.screens.OnboardingAndOtpScreen
import com.example.ui.screens.SightSplashScreen
import com.example.ui.screens.StudentDashboardScreen
import com.example.ui.screens.VolunteerDashboardScreen
import com.example.ui.theme.SightTheme
import com.example.ui.viewmodel.SightViewModel
import com.example.ui.viewmodel.UiState
import com.example.voice.VoiceEngine
import com.example.voice.VolumeTriggerBus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    private var isStudentVoiceActive: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SightAppRoot(
                onStudentModeActiveChanged = { active ->
                    isStudentVoiceActive = active
                }
            )
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isStudentVoiceActive &&
            event.keyCode == KeyEvent.KEYCODE_VOLUME_UP &&
            event.action == KeyEvent.ACTION_DOWN &&
            event.repeatCount == 0
        ) {
            VolumeTriggerBus.emitTrigger()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
fun SightAppRoot(
    onStudentModeActiveChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val voiceEngine = remember(context) { VoiceEngine(context) }

    var showSplash by remember { mutableStateOf(true) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var authSessionEpoch by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val prevUid = currentUser?.uid
            val nextUser = auth.currentUser
            if (prevUid != nextUser?.uid || (prevUid == null && nextUser != null)) {
                authSessionEpoch++
            }
            currentUser = nextUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    DisposableEffect(lifecycleOwner, voiceEngine) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> voiceEngine.pauseForLifecycle()
                Lifecycle.Event.ON_RESUME -> voiceEngine.resumeFromLifecycle()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            voiceEngine.release()
        }
    }

    if (showSplash) {
        SightTheme {
            SightSplashScreen(
                voiceEngine = voiceEngine,
                onFinished = { showSplash = false }
            )
        }
        return
    }

    val user = currentUser
    if (user == null) {
        LaunchedEffect(Unit) {
            onStudentModeActiveChanged(false)
            voiceEngine.pauseForLifecycle()
        }
        SightTheme {
            GoogleAuthScreen(
                onAuthSuccess = {
                    val nextUser = Firebase.auth.currentUser
                    if (currentUser?.uid != nextUser?.uid) {
                        authSessionEpoch++
                        currentUser = nextUser
                    }
                }
            )
        }
    } else {
        val uid = user.uid
        val sessionKey = "$uid#$authSessionEpoch"
        key(sessionKey) {
            AuthenticatedSightFlow(
                currentUserId = uid,
                sessionKey = sessionKey,
                voiceEngine = voiceEngine,
                onStudentModeActiveChanged = onStudentModeActiveChanged
            )
        }
    }
}

@Composable
private fun AuthenticatedSightFlow(
    currentUserId: String,
    sessionKey: String,
    voiceEngine: VoiceEngine,
    onStudentModeActiveChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: SightViewModel = viewModel(
        key = sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val auth = Firebase.auth
                SightViewModel(
                    authRepo = AuthAndProfileRepository(db, auth),
                    requestRepo = HelpRequestRepository(db, auth),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val otpSentToEmail by viewModel.otpSentToEmail.collectAsStateWithLifecycle()

    val handleSignOut: () -> Unit = {
        voiceEngine.pauseForLifecycle()
        onStudentModeActiveChanged(false)
        CredentialAuthHelper.signOut(credentialManager, scope)
    }

    when (val state = profileState) {
        is UiState.Loading -> {
            SightTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }

        is UiState.Error -> {
            SightTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = state.message)
                    Button(
                        onClick = { viewModel.retryProfile() },
                        modifier = Modifier.padding(top = 16.dp)
                    ) {
                        Text("Retry")
                    }
                    Button(
                        onClick = handleSignOut,
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Text("Sign Out")
                    }
                }
            }
        }

        is UiState.Success -> {
            val profile: UserProfile? = state.data
            if (profile == null || !profile.emailVerified) {
                LaunchedEffect(Unit) { onStudentModeActiveChanged(false) }
                SightTheme {
                    OnboardingAndOtpScreen(
                        existingProfile = profile,
                        isBusy = isBusy,
                        statusMessage = statusMessage,
                        otpSentToEmail = otpSentToEmail,
                        isBrevoConfigured = viewModel.isBrevoConfigured,
                        voiceEngine = voiceEngine,
                        onSubmitRegistration = { name, email, roll, dept, role, emergencyContact, onSent ->
                            viewModel.registerAndSendOtp(name, email, roll, dept, role, emergencyContact, onSent)
                        },
                        onVerifyOtp = { code -> viewModel.verifyOtp(code) },
                        onResendOtp = { name, email -> viewModel.resendOtp(name, email) },
                        onSignOut = handleSignOut
                    )
                }
            } else {
                val role = UserRole.fromRaw(profile.role)
                if (role == UserRole.STUDENT) {
                    val studentRequestsState by viewModel.studentRequestsState.collectAsStateWithLifecycle()
                    val activeLocation by viewModel.activeLocationState.collectAsStateWithLifecycle()
                    val pendingRatingRequest by viewModel.pendingRatingRequest.collectAsStateWithLifecycle()

                    LaunchedEffect(Unit) {
                        onStudentModeActiveChanged(true)
                        voiceEngine.resumeFromLifecycle()
                    }

                    SightTheme(highContrastStudentMode = true) {
                        StudentDashboardScreen(
                            profile = profile,
                            requestsState = studentRequestsState,
                            activeLocation = activeLocation,
                            pendingRatingRequest = pendingRatingRequest,
                            statusMessage = statusMessage,
                            voiceEngine = voiceEngine,
                            onCreateConfirmedRequest = { pickup, pickupLat, pickupLng, dest, notes ->
                                viewModel.createConfirmedHelpRequest(
                                    studentName = profile.fullName,
                                    pickupLandmark = pickup,
                                    pickupLat = pickupLat,
                                    pickupLng = pickupLng,
                                    destination = dest,
                                    notes = notes
                                )
                            },
                            onCompleteRequest = { req -> viewModel.completeRequest(req, isStudent = true) },
                            onCancelRequest = { req -> viewModel.cancelRequest(req) },
                            onSubmitRating = { req, b, c, p, h, comment ->
                                viewModel.submitRating(req, b, c, p, h, comment)
                            },
                            onDismissRating = { viewModel.setPendingRatingRequest(null) },
                            onSubmitFeedback = { cat, msg ->
                                viewModel.submitFeedback(UserRole.STUDENT, cat, msg)
                            },
                            onResetAccountForRoleSwitch = { viewModel.resetAccountForRoleSwitch() },
                            onSignOut = handleSignOut
                        )
                    }
                } else {
                    val openRequestsState by viewModel.openRequestsState.collectAsStateWithLifecycle()
                    val volunteerMissionsState by viewModel.volunteerMissionsState.collectAsStateWithLifecycle()
                    val volunteerRatingsState by viewModel.volunteerRatingsState.collectAsStateWithLifecycle()
                    val activeLocation by viewModel.activeLocationState.collectAsStateWithLifecycle()

                    // Volunteer mode: strictly keep auto-TTS & auto-mic loop OFF
                    LaunchedEffect(Unit) {
                        onStudentModeActiveChanged(false)
                        voiceEngine.pauseForLifecycle()
                    }

                    SightTheme(highContrastStudentMode = false) {
                        VolunteerDashboardScreen(
                            profile = profile,
                            openRequestsState = openRequestsState,
                            volunteerMissionsState = volunteerMissionsState,
                            ratingsState = volunteerRatingsState,
                            activeLocation = activeLocation,
                            statusMessage = statusMessage,
                            onUpdateAvailability = { avail, sched ->
                                viewModel.updateVolunteerAvailability(avail, sched)
                            },
                            onAcceptRequest = { req, lat, lng ->
                                viewModel.acceptHelpRequest(req, profile.fullName, lat, lng)
                            },
                            onCompleteMission = { req -> viewModel.completeRequest(req, isStudent = false) },
                            onCancelMission = { req -> viewModel.cancelRequest(req) },
                            onSubmitFeedback = { cat, msg ->
                                viewModel.submitFeedback(UserRole.VOLUNTEER, cat, msg)
                            },
                            onResetAccountForRoleSwitch = { viewModel.resetAccountForRoleSwitch() },
                            onSignOut = handleSignOut
                        )
                    }
                }
            }
        }
    }
}
