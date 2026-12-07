package com.example

import com.example.data.model.HelpRequest
import com.example.data.model.RequestStatus
import com.example.data.model.UeCampusData
import com.example.data.model.UserRole
import com.example.data.repository.AuthAndProfileRepository
import com.example.data.repository.HelpRequestRepository
import com.example.location.CampusLocationManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sun.misc.Unsafe

class SightCoreAndLocationTest {

    @Suppress("UNCHECKED_CAST")
    private fun <T> allocateWithoutInit(clazz: Class<T>): T {
        val field = Unsafe::class.java.getDeclaredField("theUnsafe")
        field.isAccessible = true
        val unsafe = field.get(null) as Unsafe
        return unsafe.allocateInstance(clazz) as T
    }

    private fun newUnconnectedAuthRepo(): AuthAndProfileRepository {
        return allocateWithoutInit(AuthAndProfileRepository::class.java)
    }

    private fun newUnconnectedRequestRepo(): HelpRequestRepository {
        return allocateWithoutInit(HelpRequestRepository::class.java)
    }

    @Test
    fun allElevenUeLandmarksExistAndMatchCorrectly() {
        val expectedNames = listOf(
            "Old Township Block",
            "Admin Block",
            "Education Department",
            "Department of Science and Technology",
            "ORIC",
            "Administration Office",
            "Auditorium",
            "Library",
            "Cafeteria",
            "Mosque",
            "Township College Block"
        )
        assertEquals(11, UeCampusData.landmarks.size)
        expectedNames.forEach { name ->
            val matched = UeCampusData.matchLandmark(name)
            assertNotNull("Expected landmark match for $name", matched)
            assertEquals(name, matched?.name)
        }
        assertEquals("Admin Block", UeCampusData.matchLandmark("take me to admin block")?.name)
        assertEquals("Administration Office", UeCampusData.matchLandmark("administration office")?.name)
        assertEquals("Library", UeCampusData.matchLandmark("central library")?.name)
        assertNull(UeCampusData.matchLandmark("   "))
    }

    @Test
    fun campusBoundsDetectOnCampusVsOffCampusCorrectly() {
        // UE Township Campus center
        assertTrue(UeCampusData.isWithinCampusBounds(UeCampusData.CAMPUS_CENTER_LAT, UeCampusData.CAMPUS_CENTER_LNG))
        // Gulberg Lahore (~7-8 km away) must be off-campus
        assertFalse(UeCampusData.isWithinCampusBounds(31.5102, 74.3441))
        val distMeters = UeCampusData.distanceMeters(
            UeCampusData.CAMPUS_CENTER_LAT,
            UeCampusData.CAMPUS_CENTER_LNG,
            31.5102,
            74.3441
        )
        assertTrue("Expected off-campus distance > 5000m, was $distMeters", distMeters > 5000.0)
    }

    @Test
    fun audioRouteStepsGenerateThreeActionableSteps() {
        val pickup = UeCampusData.landmarks.first { it.id == "old_township_block" }
        val dest = UeCampusData.landmarks.first { it.id == "science_tech_department" }
        val steps = UeCampusData.buildAudioRouteSteps(pickup, dest)
        assertEquals(3, steps.size)
        assertTrue(steps.all { it.instruction.isNotBlank() && it.distanceMeters > 0 })
        assertTrue(steps.first().instruction.contains("Old Township Block"))
        assertTrue(steps.last().instruction.contains("First Floor"))
    }

    @Test
    fun locationUpdateThrottleEmitsOnFirstFixMovementOrTimeout() {
        // First fix must always emit
        assertTrue(CampusLocationManager.shouldEmitLocationUpdate(null, null, 0L, 31.4521, 74.2935, 1000L))
        // Stationary within 3 seconds must not emit
        assertFalse(CampusLocationManager.shouldEmitLocationUpdate(31.4521, 74.2935, 1000L, 31.452101, 74.293501, 4000L))
        // Moved >= 5 meters (~11m north) within 1 second must emit
        assertTrue(CampusLocationManager.shouldEmitLocationUpdate(31.4521, 74.2935, 1000L, 31.4522, 74.2935, 2000L))
        // Stationary >= 6 seconds must emit
        assertTrue(CampusLocationManager.shouldEmitLocationUpdate(31.4521, 74.2935, 1000L, 31.4521, 74.2935, 7000L))
    }

    @Test
    fun registrationValidationEnforces11CharRollNumberUeEmailAndStudentEmergencyContact() = runBlocking {
        val repo = newUnconnectedAuthRepo()

        val badEmail = repo.saveRegistrationProfile(
            fullName = "Ayesha Khan",
            ueEmail = "ayesha@gmail.com",
            rollNumber = "BSCSF22M012",
            department = "Computer Science",
            role = UserRole.STUDENT,
            emergencyContact = "+923001234567"
        )
        assertTrue(badEmail.isFailure)
        assertTrue(badEmail.exceptionOrNull()?.message.orEmpty().contains("ue.edu.pk"))

        val shortRoll = repo.saveRegistrationProfile(
            fullName = "Ayesha Khan",
            ueEmail = "ayesha@ue.edu.pk",
            rollNumber = "BSCS123",
            department = "Computer Science",
            role = UserRole.STUDENT,
            emergencyContact = "+923001234567"
        )
        assertTrue(shortRoll.isFailure)
        assertTrue(shortRoll.exceptionOrNull()?.message.orEmpty().contains("11 characters"))

        val longRoll = repo.saveRegistrationProfile(
            fullName = "Ayesha Khan",
            ueEmail = "ayesha@ue.edu.pk",
            rollNumber = "BSCSF22M01234",
            department = "Computer Science",
            role = UserRole.STUDENT,
            emergencyContact = "+923001234567"
        )
        assertTrue(longRoll.isFailure)

        val missingEmergency = repo.saveRegistrationProfile(
            fullName = "Ayesha Khan",
            ueEmail = "ayesha@ue.edu.pk",
            rollNumber = "BSCSF22M012",
            department = "Computer Science",
            role = UserRole.STUDENT,
            emergencyContact = ""
        )
        assertTrue(missingEmergency.isFailure)
        assertTrue(missingEmergency.exceptionOrNull()?.message.orEmpty().contains("emergency contact", ignoreCase = true))
    }

    @Test
    fun otpAndHelpRequestRejectInvalidFormatsEarly() = runBlocking {
        val authRepo = newUnconnectedAuthRepo()
        val shortOtp = authRepo.verifyOtpCode("12345")
        assertTrue(shortOtp.isFailure)

        val reqRepo = newUnconnectedRequestRepo()
        val blankPickup = reqRepo.createHelpRequest(
            studentName = "Ayesha",
            pickupLandmark = "A",
            pickupLat = 31.45175,
            pickupLng = 74.29375,
            destination = "Library",
            destLat = 31.45255,
            destLng = 74.29320
        )
        assertTrue(blankPickup.isFailure)
    }

    @Test
    fun enumParsingAndHelpRequestModelFieldsBehaveAsExpected() {
        assertEquals(UserRole.STUDENT, UserRole.fromRaw("student"))
        assertEquals(UserRole.VOLUNTEER, UserRole.fromRaw("VOLUNTEER"))
        assertEquals(RequestStatus.ACCEPTED, RequestStatus.fromRaw("accepted"))
        assertEquals(RequestStatus.CANCELLED, RequestStatus.fromRaw("CANCELLED"))

        val req = HelpRequest(
            id = "req_1",
            studentId = "stu_1",
            studentName = "Ali",
            pickupLandmark = "Admin Block",
            pickupLat = 31.45175,
            pickupLng = 74.29375,
            destination = "Library",
            destLat = 31.45255,
            destLng = 74.29320,
            status = RequestStatus.OPEN.wireValue
        )
        assertEquals("Admin Block", req.pickupLandmark)
        assertEquals(31.45175, req.pickupLat, 0.00001)
        assertEquals(74.29375, req.pickupLng, 0.00001)
        assertEquals("Library", req.destination)
    }

    @Test
    fun shortNonLocationVoiceWordsDoNotMatchCampusLandmarks() {
        assertNull(UeCampusData.matchLandmark("no"))
        assertNull(UeCampusData.matchLandmark("ok"))
        assertNull(UeCampusData.matchLandmark("no thanks"))
        assertEquals("ORIC", UeCampusData.matchLandmark("oric")?.name)
        assertEquals("Department of Science and Technology", UeCampusData.matchLandmark("dst")?.name)
        assertEquals("Department of Science and Technology", UeCampusData.matchLandmark("science")?.name)
    }
}
