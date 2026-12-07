package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ActiveLocation
import com.example.data.model.CampusLandmark
import com.example.data.model.HelpRequest
import com.example.data.model.RequestStatus
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.VolunteerRating
import com.example.data.repository.AuthAndProfileRepository
import com.example.data.repository.HelpRequestRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@OptIn(ExperimentalCoroutinesApi::class)
class SightViewModel(
    private val authRepo: AuthAndProfileRepository,
    private val requestRepo: HelpRequestRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _otpSentToEmail = MutableStateFlow<String?>(null)
    val otpSentToEmail: StateFlow<String?> = _otpSentToEmail.asStateFlow()

    private val _pendingRatingRequest = MutableStateFlow<HelpRequest?>(null)
    val pendingRatingRequest: StateFlow<HelpRequest?> = _pendingRatingRequest.asStateFlow()

    private val profileRetryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val isBrevoConfigured: Boolean = authRepo.isBrevoConfigured()

    val profileState: StateFlow<UiState<UserProfile?>> = profileRetryTrigger
        .onStart { emit(Unit) }
        .flatMapLatest {
            authRepo.observeUserProfile(currentUserId)
                .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing profile", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to load user profile"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    fun retryProfile() {
        profileRetryTrigger.tryEmit(Unit)
    }

    val studentRequestsState: StateFlow<UiState<List<HelpRequest>>> = profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null && profile.emailVerified && UserRole.fromRaw(profile.role) == UserRole.STUDENT) {
                requestRepo.observeStudentRequests(currentUserId)
                    .map<List<HelpRequest>, UiState<List<HelpRequest>>> { UiState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreError(error, "Failed to load requests")) }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val openRequestsState: StateFlow<UiState<List<HelpRequest>>> = profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null && profile.emailVerified && UserRole.fromRaw(profile.role) == UserRole.VOLUNTEER) {
                requestRepo.observeOpenRequests()
                    .map<List<HelpRequest>, UiState<List<HelpRequest>>> { UiState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreError(error, "Failed to load open requests")) }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val volunteerMissionsState: StateFlow<UiState<List<HelpRequest>>> = profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null && profile.emailVerified && UserRole.fromRaw(profile.role) == UserRole.VOLUNTEER) {
                requestRepo.observeVolunteerMissions(currentUserId)
                    .map<List<HelpRequest>, UiState<List<HelpRequest>>> { UiState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreError(error, "Failed to load missions")) }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val volunteerRatingsState: StateFlow<UiState<List<VolunteerRating>>> = profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null && profile.emailVerified && UserRole.fromRaw(profile.role) == UserRole.VOLUNTEER) {
                requestRepo.observeVolunteerRatings(currentUserId)
                    .map<List<VolunteerRating>, UiState<List<VolunteerRating>>> { UiState.Success(it) }
                    .catch { error -> emit(unwrapFirestoreError(error, "Failed to load ratings")) }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val activeLocationState: StateFlow<ActiveLocation?> = profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile == null || !profile.emailVerified) {
                flowOf(null)
            } else if (UserRole.fromRaw(profile.role) == UserRole.STUDENT) {
                studentRequestsState.flatMapLatest { reqState ->
                    val accepted = (reqState as? UiState.Success)?.data?.firstOrNull {
                        RequestStatus.fromRaw(it.status) == RequestStatus.ACCEPTED
                    }
                    if (accepted != null) {
                        requestRepo.observeActiveLocation(accepted.id).catch { emit(null) }
                    } else {
                        flowOf(null)
                    }
                }
            } else {
                volunteerMissionsState.flatMapLatest { missionState ->
                    val accepted = (missionState as? UiState.Success)?.data?.firstOrNull {
                        RequestStatus.fromRaw(it.status) == RequestStatus.ACCEPTED
                    }
                    if (accepted != null) {
                        requestRepo.observeActiveLocation(accepted.id).catch { emit(null) }
                    } else {
                        flowOf(null)
                    }
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    private fun <T> unwrapFirestoreError(error: Throwable, fallback: String): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, fallback, rootError)
        return UiState.Error(rootError.message ?: fallback)
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun setPendingRatingRequest(request: HelpRequest?) {
        _pendingRatingRequest.value = request
    }

    fun registerAndSendOtp(
        fullName: String,
        ueEmail: String,
        rollNumber: String,
        department: String,
        role: UserRole,
        emergencyContact: String = "",
        onOtpDispatched: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = null
            val saveRes = authRepo.saveRegistrationProfile(
                fullName = fullName,
                ueEmail = ueEmail,
                rollNumber = rollNumber,
                department = department,
                role = role,
                emergencyContact = emergencyContact
            )
            if (saveRes.isFailure) {
                _statusMessage.value = saveRes.exceptionOrNull()?.localizedMessage ?: "Registration failed."
                _isBusy.value = false
                return@launch
            }
            val otpRes = authRepo.sendVerificationOtp(fullName, ueEmail)
            _isBusy.value = false
            if (otpRes.isSuccess) {
                _otpSentToEmail.value = ueEmail.trim().lowercase()
                _statusMessage.value = "6-digit verification code sent to ${ueEmail.trim().lowercase()}."
                onOtpDispatched()
            } else {
                _statusMessage.value = otpRes.exceptionOrNull()?.localizedMessage ?: "Failed to send OTP."
            }
        }
    }

    fun resendOtp(fullName: String, ueEmail: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = authRepo.sendVerificationOtp(fullName, ueEmail)
            _isBusy.value = false
            _statusMessage.value = if (res.isSuccess) {
                "New 6-digit verification code sent to $ueEmail."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to resend OTP."
            }
        }
    }

    fun verifyOtp(code: String, onVerified: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = authRepo.verifyOtpCode(code)
            _isBusy.value = false
            if (res.isSuccess) {
                _otpSentToEmail.value = null
                _statusMessage.value = null
                onVerified()
            } else {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Verification failed."
            }
        }
    }

    fun updateVolunteerAvailability(available: Boolean, activeSchedule: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = authRepo.updateVolunteerAvailability(available, activeSchedule)
            _isBusy.value = false
            if (res.isFailure) {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update availability."
            }
        }
    }

    fun createConfirmedHelpRequest(
        studentName: String,
        pickupLandmark: String,
        pickupLat: Double,
        pickupLng: Double,
        destination: CampusLandmark,
        notes: String? = null,
        onCreated: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = requestRepo.createHelpRequest(
                studentName = studentName,
                pickupLandmark = pickupLandmark,
                pickupLat = pickupLat,
                pickupLng = pickupLng,
                destination = destination.name,
                destLat = destination.lat,
                destLng = destination.lng,
                notes = notes
            )
            _isBusy.value = false
            res.onSuccess { id ->
                _statusMessage.value = "Help request dispatched to nearby UE volunteers."
                onCreated(id)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Could not create help request."
            }
        }
    }

    fun acceptHelpRequest(
        request: HelpRequest,
        volunteerName: String,
        volunteerLat: Double,
        volunteerLng: Double
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = requestRepo.acceptHelpRequest(request, volunteerName, volunteerLat, volunteerLng)
            _isBusy.value = false
            if (res.isFailure) {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Could not accept request."
            }
        }
    }

    fun completeRequest(request: HelpRequest, isStudent: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = requestRepo.completeRequest(request.id)
            _isBusy.value = false
            if (res.isSuccess) {
                if (isStudent && request.volunteerId != null) {
                    _pendingRatingRequest.value = request
                }
                _statusMessage.value = "Escort marked completed. Live location sharing ended."
            } else {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to complete request."
            }
        }
    }

    fun cancelRequest(request: HelpRequest) {
        viewModelScope.launch {
            _isBusy.value = true
            val wasAccepted = RequestStatus.fromRaw(request.status) == RequestStatus.ACCEPTED
            val res = requestRepo.cancelRequest(request.id, wasAccepted)
            _isBusy.value = false
            if (res.isSuccess) {
                _statusMessage.value = "Request cancelled."
            } else {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to cancel request."
            }
        }
    }

    fun submitRating(
        request: HelpRequest,
        behaviour: Int,
        cooperation: Int,
        punctuality: Int,
        helpfulness: Int,
        comment: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = requestRepo.submitRating(
                request = request,
                behaviour = behaviour,
                cooperation = cooperation,
                punctuality = punctuality,
                helpfulness = helpfulness,
                comment = comment
            )
            _isBusy.value = false
            if (res.isSuccess) {
                _pendingRatingRequest.value = null
                _statusMessage.value = "Thank you! Your volunteer rating has been submitted."
            } else {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Could not submit rating."
            }
        }
    }

    fun submitFeedback(role: UserRole, category: String, message: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = requestRepo.submitFeedback(role, category, message)
            _isBusy.value = false
            if (res.isSuccess) {
                _statusMessage.value = "Feedback saved. Thank you for improving Sight!"
                onDone()
            } else {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to send feedback."
            }
        }
    }

    fun resetAccountForRoleSwitch() {
        viewModelScope.launch {
            _isBusy.value = true
            val activeStudentReq = (studentRequestsState.value as? UiState.Success)?.data?.firstOrNull {
                val st = RequestStatus.fromRaw(it.status)
                st == RequestStatus.OPEN || st == RequestStatus.ACCEPTED
            }
            if (activeStudentReq != null) {
                requestRepo.cancelRequest(
                    activeStudentReq.id,
                    RequestStatus.fromRaw(activeStudentReq.status) == RequestStatus.ACCEPTED
                )
            }
            val activeVolunteerMission = (volunteerMissionsState.value as? UiState.Success)?.data?.firstOrNull {
                RequestStatus.fromRaw(it.status) == RequestStatus.ACCEPTED
            }
            if (activeVolunteerMission != null) {
                requestRepo.cancelRequest(activeVolunteerMission.id, wasAccepted = true)
            }

            val res = authRepo.deleteAccountAndReset()
            _isBusy.value = false
            if (res.isSuccess) {
                _otpSentToEmail.value = null
                _pendingRatingRequest.value = null
                _statusMessage.value = null
            } else {
                _statusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Could not reset account data."
            }
        }
    }

    private companion object {
        const val TAG = "SightVM"
        const val STOP_TIMEOUT_MILLIS = 0L
    }
}
