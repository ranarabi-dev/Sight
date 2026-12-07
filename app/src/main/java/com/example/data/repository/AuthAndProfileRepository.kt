package com.example.data.repository

import com.example.data.model.EmailOtpRecord
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.remote.BrevoEmailService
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
import java.security.MessageDigest
import java.security.SecureRandom

class AuthAndProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val brevoEmailService: BrevoEmailService = BrevoEmailService()
) {
    private val random = SecureRandom()

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun isBrevoConfigured(): Boolean = brevoEmailService.isConfigured()

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid != userId) {
                        // Signed out or switched user while snapshot listener was tearing down
                        emit(null)
                        return@catch
                    }
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveRegistrationProfile(
        fullName: String,
        ueEmail: String,
        rollNumber: String,
        department: String,
        role: UserRole,
        emergencyContact: String = ""
    ): Result<Unit> {
        val cleanName = fullName.trim()
        val cleanEmail = ueEmail.trim().lowercase()
        val cleanRoll = rollNumber.trim().uppercase()
        val cleanDept = department.trim()
        val cleanEmergency = if (role == UserRole.STUDENT) emergencyContact.trim() else ""

        if (cleanName.length !in 2..80) {
            return Result.failure(IllegalArgumentException("Full name must be between 2 and 80 characters."))
        }
        if (!Regex("^[a-zA-Z0-9._%+\\-]+@([a-zA-Z0-9\\-]+\\.)*ue\\.edu\\.pk$").matches(cleanEmail) || cleanEmail.length !in 12..100) {
            return Result.failure(IllegalArgumentException("Please enter a valid @ue.edu.pk university email."))
        }
        if (cleanRoll.length != 11) {
            return Result.failure(IllegalArgumentException("Roll number must be exactly 11 characters (e.g., BSCSF22M012)."))
        }
        if (cleanDept.length !in 2..60) {
            return Result.failure(IllegalArgumentException("Department must be between 2 and 60 characters."))
        }
        if (role == UserRole.STUDENT &&
            (cleanEmergency.length !in 7..25 || !Regex("^[0-9+\\-() ]{7,25}$").matches(cleanEmergency))
        ) {
            return Result.failure(IllegalArgumentException("Please enter a valid emergency contact phone number."))
        }

        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "fullName" to cleanName,
                    "ueEmail" to cleanEmail,
                    "rollNumber" to cleanRoll,
                    "department" to cleanDept,
                    "role" to role.wireValue,
                    "emergencyContact" to cleanEmergency,
                    "emailVerified" to false,
                    "available" to false,
                    "activeSchedule" to "Mon-Fri 08:30 AM - 04:00 PM",
                    "averageRating" to 0.0,
                    "ratingCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val verified = existing.getBoolean("emailVerified") ?: false
                if (!verified) {
                    docRef.update(
                        mapOf(
                            "fullName" to cleanName,
                            "ueEmail" to cleanEmail,
                            "rollNumber" to cleanRoll,
                            "department" to cleanDept,
                            "role" to role.wireValue,
                            "emergencyContact" to cleanEmergency,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendVerificationOtp(
        fullName: String,
        ueEmail: String
    ): Result<Unit> {
        val cleanEmail = ueEmail.trim().lowercase()
        if (!Regex("^[a-zA-Z0-9._%+\\-]+@([a-zA-Z0-9\\-]+\\.)*ue\\.edu\\.pk$").matches(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Only official @ue.edu.pk email addresses are allowed."))
        }

        var docPath = "email_otps/unauthenticated"
        return try {
            val uid = requireUserId()
            val otpRef = db.collection("email_otps").document(uid)
            docPath = otpRef.path
            val existingSnap = otpRef.get().await()
            val nowMs = System.currentTimeMillis()
            val oneHourMs = 3600_000L

            var nextSendCount = 1L
            var windowStartMs = nowMs
            val exists = existingSnap.exists()
            if (exists) {
                val existingOtp = existingSnap.toObject(EmailOtpRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val prevWindow = existingOtp?.windowStartMs ?: nowMs
                val prevCount = existingOtp?.hourlySendCount ?: 0L
                if (nowMs - prevWindow < oneHourMs) {
                    if (prevCount >= 10L) {
                        return Result.failure(
                            IllegalStateException("Hourly OTP limit reached (10 emails/hour). Please wait before requesting another code.")
                        )
                    }
                    nextSendCount = prevCount + 1L
                    windowStartMs = prevWindow
                }
            }

            val otpCode = (100000 + random.nextInt(900000)).toString()
            val otpHash = sha256Hex("$uid:$otpCode")
            val expiresAtMs = nowMs + 10 * 60_000L

            val signedInEmail = auth.currentUser?.email?.takeIf { it.isNotBlank() }
                ?: auth.currentUser?.providerData?.firstOrNull { !it.email.isNullOrBlank() }?.email

            // Dispatch email via Brevo API before persisting OTP record
            val emailResult = brevoEmailService.sendOtpEmail(
                recipientName = fullName,
                recipientEmail = cleanEmail,
                otpCode = otpCode,
                fallbackSenderEmail = signedInEmail
            )
            if (emailResult.isFailure) {
                return Result.failure(
                    emailResult.exceptionOrNull() ?: IllegalStateException("Failed to send OTP email")
                )
            }

            if (!exists) {
                otpRef.set(
                    mapOf(
                        "userId" to uid,
                        "ueEmail" to cleanEmail,
                        "otpHash" to otpHash,
                        "attempts" to 0L,
                        "hourlySendCount" to nextSendCount,
                        "windowStartMs" to windowStartMs,
                        "expiresAtMs" to expiresAtMs,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                otpRef.update(
                    mapOf(
                        "ueEmail" to cleanEmail,
                        "otpHash" to otpHash,
                        "attempts" to 0L,
                        "hourlySendCount" to nextSendCount,
                        "windowStartMs" to windowStartMs,
                        "expiresAtMs" to expiresAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun verifyOtpCode(enteredCode: String): Result<Unit> {
        val cleanCode = enteredCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Please enter the 6-digit verification code."))
        }

        var docPath = "email_otps/unauthenticated"
        return try {
            val uid = requireUserId()
            val otpRef = db.collection("email_otps").document(uid)
            val userRef = db.collection("users").document(uid)
            docPath = otpRef.path

            val otpSnap = otpRef.get().await()
            if (!otpSnap.exists()) {
                return Result.failure(IllegalStateException("No active verification code found. Please request a new code."))
            }

            val otpRecord = otpSnap.toObject(EmailOtpRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Invalid verification record."))

            if (System.currentTimeMillis() > otpRecord.expiresAtMs) {
                return Result.failure(IllegalStateException("This verification code has expired. Please request a new code."))
            }
            if (otpRecord.attempts >= 3L) {
                return Result.failure(IllegalStateException("Maximum verification attempts (3) reached. Please resend a new code."))
            }

            val expectedHash = otpRecord.otpHash
            val candidateHash = sha256Hex("$uid:$cleanCode")
            if (!expectedHash.equals(candidateHash, ignoreCase = true)) {
                otpRef.update(
                    mapOf(
                        "attempts" to (otpRecord.attempts + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                val remaining = (2L - otpRecord.attempts).coerceAtLeast(0L)
                return Result.failure(
                    IllegalArgumentException("Incorrect 6-digit code. $remaining attempt(s) remaining.")
                )
            }

            // Atomic batch: delete email_otps/{uid} and set emailVerified = true on users/{uid}
            val batch = db.batch()
            batch.delete(otpRef)
            batch.update(
                userRef,
                mapOf(
                    "emailVerified" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateVolunteerAvailability(
        available: Boolean,
        activeSchedule: String
    ): Result<Unit> {
        val cleanSchedule = activeSchedule.trim().take(120)
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            userRef.update(
                mapOf(
                    "available" to available,
                    "activeSchedule" to cleanSchedule,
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

    suspend fun deleteAccountAndReset(): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            val otpRef = db.collection("email_otps").document(uid)
            docPath = userRef.path
            val batch = db.batch()
            batch.delete(userRef)
            batch.delete(otpRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
