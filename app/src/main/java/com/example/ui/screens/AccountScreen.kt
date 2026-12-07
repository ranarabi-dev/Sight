package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.UserProfile
import com.example.data.model.UserRole

@Composable
fun AccountTabContent(
    profile: UserProfile,
    role: UserRole,
    completedEscortsCount: Int? = null,
    averageRating: Double? = null,
    onOpenFeedback: () -> Unit,
    onSpeakAnnouncement: ((String) -> Unit)? = null,
    onResetAccountForRoleSwitch: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showProfileDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val initials = remember(profile.fullName) {
        profile.fullName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "UE" }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Account & Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() }
        )

        // Verified Account Summary Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.fullName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = profile.ueEmail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = role.displayLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Primary Settings Group
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                AccountSettingRow(
                    icon = Icons.Default.Person,
                    title = "Profile",
                    testTag = "account_profile_item",
                    onClick = {
                        showProfileDialog = true
                        onSpeakAnnouncement?.invoke(
                            "Profile details for ${profile.fullName}, ${role.displayLabel}, department ${profile.department}, roll number ${profile.rollNumber}."
                        )
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                if (role == UserRole.STUDENT && onSpeakAnnouncement != null) {
                    AccountSettingRow(
                        icon = Icons.Default.RecordVoiceOver,
                        title = "Test Voice Guidance",
                        testTag = "account_voice_test_item",
                        onClick = {
                            onSpeakAnnouncement.invoke(
                                "Sight voice guidance is active for ${profile.fullName}. Return to Home to request a volunteer or start navigation."
                            )
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                } else if (role == UserRole.VOLUNTEER) {
                    AccountSettingRow(
                        icon = Icons.Default.School,
                        title = "Volunteer Service Summary",
                        testTag = "account_volunteer_summary_item",
                        onClick = { showProfileDialog = true }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                }

                AccountSettingRow(
                    icon = Icons.Default.PrivacyTip,
                    title = "Privacy of Data",
                    testTag = "account_privacy_item",
                    onClick = {
                        showPrivacyDialog = true
                        onSpeakAnnouncement?.invoke("Privacy of data opened.")
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                AccountSettingRow(
                    icon = Icons.Default.Info,
                    title = "About Sight",
                    testTag = "account_about_item",
                    onClick = {
                        showAboutDialog = true
                        onSpeakAnnouncement?.invoke("About Sight opened.")
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                AccountSettingRow(
                    icon = Icons.Default.Feedback,
                    title = "Send Feedback",
                    testTag = "account_feedback_item",
                    onClick = onOpenFeedback
                )
            }
        }

        // Account Management & Sign Out Group
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                AccountSettingRow(
                    icon = Icons.Default.DeleteSweep,
                    title = "Reset Account & Switch Role",
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    testTag = "account_reset_role_item",
                    onClick = {
                        showResetConfirmDialog = true
                        onSpeakAnnouncement?.invoke("Reset account dialog opened. Confirm to clear stored profile data.")
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                AccountSettingRow(
                    icon = Icons.AutoMirrored.Filled.Logout,
                    title = "Sign Out",
                    iconTint = MaterialTheme.colorScheme.error,
                    titleColor = MaterialTheme.colorScheme.error,
                    testTag = "account_sign_out_item",
                    onClick = onSignOut
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    // View-Only Profile Dialog
    if (showProfileDialog) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            icon = { Icon(Icons.Default.Lock, contentDescription = null) },
            title = { Text("Profile") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    ProfileReadOnlyField(label = "Full Name", value = profile.fullName)
                    ProfileReadOnlyField(label = "Official UE Email", value = profile.ueEmail)
                    ProfileReadOnlyField(label = "Roll Number", value = profile.rollNumber)
                    ProfileReadOnlyField(label = "Department", value = profile.department)
                    ProfileReadOnlyField(label = "Account Role", value = role.displayLabel)
                    if (role == UserRole.STUDENT && profile.emergencyContact.isNotBlank()) {
                        ProfileReadOnlyField(label = "Emergency Contact", value = profile.emergencyContact)
                    }
                    ProfileReadOnlyField(
                        label = "Verification Status",
                        value = if (profile.emailVerified) "Verified (@ue.edu.pk)" else "Pending"
                    )
                    if (role == UserRole.VOLUNTEER) {
                        ProfileReadOnlyField(
                            label = "Active Schedule",
                            value = profile.activeSchedule.ifBlank { "Not set" }
                        )
                        ProfileReadOnlyField(
                            label = "Volunteer Rating",
                            value = "${"%.1f".format(averageRating ?: profile.averageRating)} / 5.0 (${completedEscortsCount ?: 0} completed escorts)"
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Profile information is tied to your verified university registration and cannot be edited here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showProfileDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close")
                }
            }
        )
    }

    // Privacy of Data Dialog
    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            icon = { Icon(Icons.Default.PrivacyTip, contentDescription = null) },
            title = { Text("Privacy of Data") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "1. University Email & OTP Security",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Your 6-digit @ue.edu.pk verification code is SHA-256 hashed, expires after 10 minutes, and is deleted immediately once verified.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "2. Strict Live GPS Gating",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Open help requests only display your chosen campus pickup landmark and destination. Live GPS coordinates are shared solely between the matched student and volunteer after acceptance, and stop immediately upon completion or cancellation.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "3. Zero Third-Party Tracking",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Sight contains no ads, no analytics trackers, and never sells or shares student data outside UE campus assistance.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPrivacyDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Understood")
                }
            }
        )
    }

    // About Sight Dialog
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            icon = { Icon(Icons.Default.Info, contentDescription = null) },
            title = { Text("About Sight") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Sight (v${BuildConfig.VERSION_NAME})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Accessible Campus Navigation & Volunteer Escort platform built for the University of Education (UE), Township Campus, Lahore.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "• Student Mode: Hands-free speech guidance, Volume Up trigger, TalkBack support, offline step routes, and Emergency SOS.\n• Volunteer Mode: Quiet sighted dashboard, availability schedule, and live OpenStreetMap escort tracking.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showAboutDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close")
                }
            }
        )
    }

    // Reset Account & Switch Role Confirmation Dialog
    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            icon = { Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Reset Account Data?") },
            text = {
                Text(
                    "This removes your stored profile (${profile.ueEmail}) from Sight's database so you can re-register and switch between Visually Impaired Student and Volunteer roles."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        onResetAccountForRoleSwitch()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_reset_account_button")
                ) {
                    Text("Clear & Switch Role", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showResetConfirmDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AccountSettingRow(
    icon: ImageVector,
    title: String,
    testTag: String,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag)
            .semantics { contentDescription = title },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfileReadOnlyField(
    label: String,
    value: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
