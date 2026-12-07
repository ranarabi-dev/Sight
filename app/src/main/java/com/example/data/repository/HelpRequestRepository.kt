package com.example.data.repository

import com.example.data.model.ActiveLocation
import com.example.data.model.HelpRequest
import com.example.data.model.RequestStatus
import com.example.data.model.UserRole
import com.example.data.model.VolunteerRating
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class HelpRequestRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeStudentRequests(studentId: String): Flow<List<HelpRequest>> = flow {
        if (studentId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "help_requests"
        emitAll(
            db.collection(path)
                .whereEqualTo("studentId", studentId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(HelpRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == studentId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeOpenRequests(): Flow<List<HelpRequest>> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "help_requests"
        emitAll(
            db.collection(path)
                .whereEqualTo("status", RequestStatus.OPEN.wireValue)
                .snapshots()
                .map { snapshot ->
                    val nowMs = System.currentTimeMillis()
                    snapshot.toObjects(HelpRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.expiresAtMs == 0L || it.expiresAtMs > nowMs }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeVolunteerMissions(volunteerId: String): Flow<List<HelpRequest>> = flow {
        if (volunteerId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "help_requests"
        emitAll(
            db.collection(path)
                .whereEqualTo("volunteerId", volunteerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(HelpRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == volunteerId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeActiveLocation(requestId: String): Flow<ActiveLocation?> = flow {
        if (requestId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "active_locations/$requestId"
        emitAll(
            db.collection("active_locations").document(requestId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(ActiveLocation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        // Location sharing terminated on completion/cancellation
                        emit(null)
                    } else {
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && auth.currentUser != null) {
                            handleFirestoreError(exceptionToLog, OperationType.GET, path)
                        }
                        throw error
                    }
                }
        )
    }

    fun observeVolunteerRatings(volunteerId: String): Flow<List<VolunteerRating>> = flow {
        if (volunteerId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "ratings"
        emitAll(
            db.collection(path)
                .whereEqualTo("volunteerId", volunteerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(VolunteerRating::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == volunteerId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createHelpRequest(
        studentName: String,
        pickupLandmark: String,
        pickupLat: Double,
        pickupLng: Double,
        destination: String,
        destLat: Double,
        destLng: Double,
        notes: String? = null
    ): Result<String> {
        val cleanName = studentName.trim().take(80)
        val cleanPickup = pickupLandmark.trim().take(120)
        val cleanDest = destination.trim().take(120)
        val cleanNotes = notes?.trim()?.take(300)?.takeIf { it.isNotBlank() }

        if (cleanPickup.length < 2 || cleanDest.length < 2) {
            return Result.failure(IllegalArgumentException("Pickup and destination must be at least 2 characters."))
        }

        var docPath = "help_requests"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("help_requests").document()
            docPath = docRef.path

            val payload = mapOf(
                "studentId" to uid,
                "studentName" to cleanName.ifBlank { "UE Student" },
                "pickupLandmark" to cleanPickup,
                "pickupLat" to pickupLat,
                "pickupLng" to pickupLng,
                "destination" to cleanDest,
                "destLat" to destLat,
                "destLng" to destLng,
                "status" to RequestStatus.OPEN.wireValue,
                "notes" to cleanNotes,
                "expiresAtMs" to (System.currentTimeMillis() + 20 * 60_000L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun acceptHelpRequest(
        request: HelpRequest,
        volunteerName: String,
        volunteerLat: Double,
        volunteerLng: Double
    ): Result<Unit> {
        var docPath = "help_requests/${request.id}"
        return try {
            val uid = requireUserId()
            require(request.id.isNotBlank()) { "Request ID cannot be blank" }
            if (request.studentId == uid) {
                return Result.failure(IllegalStateException("You cannot accept your own student request."))
            }

            val reqRef = db.collection("help_requests").document(request.id)
            val locRef = db.collection("active_locations").document(request.id)
            docPath = reqRef.path

            val batch = db.batch()
            batch.update(
                reqRef,
                mapOf(
                    "status" to RequestStatus.ACCEPTED.wireValue,
                    "volunteerId" to uid,
                    "volunteerName" to volunteerName.trim().ifBlank { "UE Volunteer" }.take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val initialStudentLat = request.pickupLat.takeIf { it != 0.0 } ?: request.destLat
            val initialStudentLng = request.pickupLng.takeIf { it != 0.0 } ?: request.destLng
            batch.set(
                locRef,
                mapOf(
                    "requestId" to request.id,
                    "studentId" to request.studentId,
                    "volunteerId" to uid,
                    "status" to RequestStatus.ACCEPTED.wireValue,
                    "studentLat" to initialStudentLat,
                    "studentLng" to initialStudentLng,
                    "volunteerLat" to volunteerLat,
                    "volunteerLng" to volunteerLng,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateStudentCoordinates(requestId: String, lat: Double, lng: Double): Result<Unit> {
        val docPath = "active_locations/$requestId"
        return try {
            requireUserId()
            require(requestId.isNotBlank()) { "Request ID cannot be blank" }
            db.collection("active_locations").document(requestId)
                .update(
                    mapOf(
                        "studentLat" to lat,
                        "studentLng" to lng,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateVolunteerCoordinates(requestId: String, lat: Double, lng: Double): Result<Unit> {
        val docPath = "active_locations/$requestId"
        return try {
            requireUserId()
            require(requestId.isNotBlank()) { "Request ID cannot be blank" }
            db.collection("active_locations").document(requestId)
                .update(
                    mapOf(
                        "volunteerLat" to lat,
                        "volunteerLng" to lng,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun completeRequest(requestId: String): Result<Unit> {
        val docPath = "help_requests/$requestId"
        return try {
            requireUserId()
            require(requestId.isNotBlank()) { "Request ID cannot be blank" }
            val batch = db.batch()
            batch.update(
                db.collection("help_requests").document(requestId),
                mapOf(
                    "status" to RequestStatus.COMPLETED.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("active_locations").document(requestId),
                mapOf(
                    "status" to RequestStatus.COMPLETED.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun cancelRequest(requestId: String, wasAccepted: Boolean): Result<Unit> {
        val docPath = "help_requests/$requestId"
        return try {
            requireUserId()
            require(requestId.isNotBlank()) { "Request ID cannot be blank" }
            if (wasAccepted) {
                val batch = db.batch()
                batch.update(
                    db.collection("help_requests").document(requestId),
                    mapOf(
                        "status" to RequestStatus.CANCELLED.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    db.collection("active_locations").document(requestId),
                    mapOf(
                        "status" to RequestStatus.CANCELLED.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            } else {
                db.collection("help_requests").document(requestId)
                    .update(
                        mapOf(
                            "status" to RequestStatus.CANCELLED.wireValue,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun submitRating(
        request: HelpRequest,
        behaviour: Int,
        cooperation: Int,
        punctuality: Int,
        helpfulness: Int,
        comment: String
    ): Result<Unit> {
        val docPath = "ratings/${request.id}"
        return try {
            val uid = requireUserId()
            val volunteerId = request.volunteerId
                ?: return Result.failure(IllegalStateException("No volunteer assigned to rate."))
            val avg = (behaviour + cooperation + punctuality + helpfulness) / 4.0
            val payload = mapOf(
                "requestId" to request.id,
                "studentId" to uid,
                "volunteerId" to volunteerId,
                "behaviour" to behaviour.coerceIn(1, 5).toLong(),
                "cooperation" to cooperation.coerceIn(1, 5).toLong(),
                "punctuality" to punctuality.coerceIn(1, 5).toLong(),
                "helpfulness" to helpfulness.coerceIn(1, 5).toLong(),
                "averageScore" to avg,
                "comment" to comment.trim().take(500),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("ratings").document(request.id).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun submitFeedback(
        role: UserRole,
        category: String,
        message: String
    ): Result<Unit> {
        val cleanMsg = message.trim().take(1000)
        if (cleanMsg.length < 3) {
            return Result.failure(IllegalArgumentException("Feedback message must be at least 3 characters."))
        }
        var docPath = "feedback"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("feedback").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "role" to role.wireValue,
                    "category" to category,
                    "message" to cleanMsg,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
