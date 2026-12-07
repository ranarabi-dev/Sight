package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class UserRole(val wireValue: String, val displayLabel: String) {
    STUDENT("student", "Visually Impaired Student"),
    VOLUNTEER("volunteer", "Student Volunteer");

    companion object {
        fun fromRaw(raw: String?): UserRole {
            return entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: STUDENT
        }
    }
}

enum class RequestStatus(val wireValue: String) {
    OPEN("open"),
    ACCEPTED("accepted"),
    COMPLETED("completed"),
    CANCELLED("cancelled");

    companion object {
        fun fromRaw(raw: String?): RequestStatus {
            return entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: OPEN
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val ueEmail: String = "",
    val rollNumber: String = "",
    val department: String = "",
    val role: String = UserRole.STUDENT.wireValue,
    val emergencyContact: String = "",
    val emailVerified: Boolean = false,
    val available: Boolean = false,
    val activeSchedule: String = "Mon-Fri 08:30 AM - 04:00 PM",
    val averageRating: Double = 0.0,
    val ratingCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmailOtpRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ueEmail: String = "",
    val otpHash: String = "",
    val attempts: Long = 0L,
    val hourlySendCount: Long = 1L,
    val windowStartMs: Long = 0L,
    val expiresAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HelpRequest(
    @DocumentId val id: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val pickupLandmark: String = "",
    val pickupLat: Double = 0.0,
    val pickupLng: Double = 0.0,
    val destination: String = "",
    val destLat: Double = 0.0,
    val destLng: Double = 0.0,
    val status: String = RequestStatus.OPEN.wireValue,
    val volunteerId: String? = null,
    val volunteerName: String? = null,
    val notes: String? = null,
    val expiresAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ActiveLocation(
    @DocumentId val id: String = "",
    val requestId: String = "",
    val studentId: String = "",
    val volunteerId: String = "",
    val status: String = RequestStatus.ACCEPTED.wireValue,
    val studentLat: Double = 0.0,
    val studentLng: Double = 0.0,
    val volunteerLat: Double = 0.0,
    val volunteerLng: Double = 0.0,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VolunteerRating(
    @DocumentId val id: String = "",
    val requestId: String = "",
    val studentId: String = "",
    val volunteerId: String = "",
    val behaviour: Long = 5L,
    val cooperation: Long = 5L,
    val punctuality: Long = 5L,
    val helpfulness: Long = 5L,
    val averageScore: Double = 5.0,
    val comment: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppFeedback(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = UserRole.STUDENT.wireValue,
    val category: String = "navigation",
    val message: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class CampusLandmark(
    val id: String,
    val name: String,
    val zone: String,
    val floorInfo: String,
    val lat: Double,
    val lng: Double,
    val aliases: List<String> = emptyList()
)

data class NavigationStep(
    val index: Int,
    val instruction: String,
    val distanceMeters: Int
)

object UeCampusData {
    // UE Township Campus, College Road, Lahore approximate center
    const val CAMPUS_CENTER_LAT = 31.45215
    const val CAMPUS_CENTER_LNG = 74.29355

    val departments = listOf(
        "Computer Science & IT",
        "Software Engineering",
        "Education",
        "Mathematics",
        "Physics",
        "Chemistry",
        "English",
        "Economics & Business"
    )

    val landmarks = listOf(
        CampusLandmark(
            id = "old_township_block",
            name = "Old Township Block",
            zone = "Old Township Wing",
            floorInfo = "Ground Floor",
            lat = 31.45145,
            lng = 74.29295,
            aliases = listOf("old township block", "old township", "old block")
        ),
        CampusLandmark(
            id = "admin_block",
            name = "Admin Block",
            zone = "Administration",
            floorInfo = "Ground Floor",
            lat = 31.45175,
            lng = 74.29375,
            aliases = listOf("admin block", "admin")
        ),
        CampusLandmark(
            id = "education_department",
            name = "Education Department",
            zone = "Department of Education",
            floorInfo = "Ground Floor",
            lat = 31.45200,
            lng = 74.29325,
            aliases = listOf("education department", "education", "dept of education")
        ),
        CampusLandmark(
            id = "science_tech_department",
            name = "Department of Science and Technology",
            zone = "Science & Technology Wing",
            floorInfo = "First Floor",
            lat = 31.45235,
            lng = 74.29370,
            aliases = listOf("department of science and technology", "science and technology", "science department", "dst")
        ),
        CampusLandmark(
            id = "oric",
            name = "ORIC",
            zone = "Research & Innovation",
            floorInfo = "First Floor",
            lat = 31.45222,
            lng = 74.29390,
            aliases = listOf("oric", "office of research", "research office")
        ),
        CampusLandmark(
            id = "administration_office",
            name = "Administration Office",
            zone = "Administration Wing",
            floorInfo = "Ground Floor",
            lat = 31.45182,
            lng = 74.29395,
            aliases = listOf("administration office", "administration", "admin office", "registrar")
        ),
        CampusLandmark(
            id = "auditorium",
            name = "Auditorium",
            zone = "Main Lawn",
            floorInfo = "Ground Floor",
            lat = 31.45265,
            lng = 74.29405,
            aliases = listOf("auditorium", "hall", "seminar hall")
        ),
        CampusLandmark(
            id = "library",
            name = "Library",
            zone = "Library Courtyard",
            floorInfo = "Ground Floor",
            lat = 31.45255,
            lng = 74.29320,
            aliases = listOf("library", "central library", "reading hall")
        ),
        CampusLandmark(
            id = "cafeteria",
            name = "Cafeteria",
            zone = "Student Plaza",
            floorInfo = "Ground Floor",
            lat = 31.45205,
            lng = 74.29420,
            aliases = listOf("cafeteria", "canteen", "cafe", "tuck shop")
        ),
        CampusLandmark(
            id = "mosque",
            name = "Mosque",
            zone = "West Courtyard",
            floorInfo = "Ground Floor",
            lat = 31.45185,
            lng = 74.29275,
            aliases = listOf("mosque", "masjid", "prayer hall")
        ),
        CampusLandmark(
            id = "township_college_block",
            name = "Township College Block",
            zone = "College Wing",
            floorInfo = "Ground Floor",
            lat = 31.45280,
            lng = 74.29345,
            aliases = listOf("township college block", "college block", "township college")
        )
    )

    fun matchLandmark(spokenOrTyped: String): CampusLandmark? {
        val query = spokenOrTyped.trim().lowercase().replace(Regex("\\s+"), " ")
        if (query.isBlank()) return null
        // Exact match on name or alias first
        landmarks.firstOrNull { lm ->
            lm.name.lowercase() == query || lm.aliases.any { it.lowercase() == query }
        }?.let { return it }

        // Require at least 3 characters for fuzzy/partial matching so short words like "no"/"ok" never match
        if (query.length < 3) return null

        val queryRegex = Regex("\\b${Regex.escape(query)}\\b")
        return landmarks
            .mapNotNull { lm ->
                val terms = listOf(lm.name.lowercase()) + lm.aliases.map { it.lowercase() }
                val matchedTerm = terms
                    .filter { term ->
                        val termRegex = Regex("\\b${Regex.escape(term)}\\b")
                        termRegex.containsMatchIn(query) || queryRegex.containsMatchIn(term)
                    }
                    .maxByOrNull { it.length }
                if (matchedTerm != null) lm to matchedTerm.length else null
            }
            .maxByOrNull { it.second }
            ?.first
    }

    fun nearestLandmark(lat: Double, lng: Double): CampusLandmark {
        return landmarks.minByOrNull { lm -> distanceMeters(lat, lng, lm.lat, lm.lng) }
            ?: landmarks.first()
    }

    fun isWithinCampusBounds(lat: Double, lng: Double): Boolean {
        return distanceMeters(lat, lng, CAMPUS_CENTER_LAT, CAMPUS_CENTER_LNG) <= 1200.0
    }

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadius = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadius * c
    }

    fun buildAudioRouteSteps(pickup: CampusLandmark, destination: CampusLandmark): List<NavigationStep> {
        val totalDist = distanceMeters(pickup.lat, pickup.lng, destination.lat, destination.lng)
            .toInt().coerceAtLeast(25)
        val bearingDesc = compassDirection(pickup.lat, pickup.lng, destination.lat, destination.lng)
        val steps = mutableListOf<NavigationStep>()
        steps.add(
            NavigationStep(
                index = 1,
                instruction = "Start at ${pickup.name} (${pickup.floorInfo}). Follow the tactile pathway heading $bearingDesc toward ${destination.zone}.",
                distanceMeters = (totalDist * 0.45).toInt().coerceAtLeast(10)
            )
        )
        steps.add(
            NavigationStep(
                index = 2,
                instruction = "Continue straight along the shaded campus walkway for ${(totalDist * 0.4).toInt().coerceAtLeast(12)} meters. Watch for gentle curb transitions near the courtyard.",
                distanceMeters = (totalDist * 0.4).toInt().coerceAtLeast(12)
            )
        )
        val floorHint = if (destination.floorInfo.contains("Ground", ignoreCase = true)) {
            "Enter the ground-level entrance directly ahead."
        } else {
            "Use the right-hand handrail staircase or accessible ramp to reach the ${destination.floorInfo}."
        }
        steps.add(
            NavigationStep(
                index = 3,
                instruction = "You are approaching ${destination.name}. $floorHint",
                distanceMeters = (totalDist * 0.15).toInt().coerceAtLeast(8)
            )
        )
        return steps
    }

    private fun compassDirection(lat1: Double, lng1: Double, lat2: Double, lng2: Double): String {
        val dLat = lat2 - lat1
        val dLng = lng2 - lng1
        return when {
            kotlin.math.abs(dLat) > kotlin.math.abs(dLng) && dLat > 0 -> "north"
            kotlin.math.abs(dLat) > kotlin.math.abs(dLng) && dLat <= 0 -> "south"
            dLng > 0 -> "east"
            else -> "west"
        }
    }
}
