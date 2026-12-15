package com.joesync.radar.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun CandidateProfilePanel(
    state: CandidateProfileUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onProfileChange: (CandidateProfile) -> Unit,
    onPreferencesChange: (JobPreferences) -> Unit,
    onSave: () -> Unit,
    onResetLearning: () -> Unit,
    onOpenSettings: () -> Unit,
    onUploadAvatar: () -> Unit,
    onUploadCvPortrait: () -> Unit
) {
    val profile = state.snapshot.profile
    val preferences = state.snapshot.explicit
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            OutlinedButton(onClick = onRefresh, enabled = !state.loading) { Text("Reload") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenSettings) { Text("Settings") }
        }
        Text("Candidate profile", style = MaterialTheme.typography.headlineSmall)
        Text(if (profile.avatarStoragePath.isBlank()) "No profile photo uploaded" else "Profile photo stored privately", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onUploadAvatar, enabled = !state.saving) { Text("Upload profile photo") }
        Text(if (profile.cvPhotoStoragePath.isBlank()) "No CV portrait uploaded" else "CV portrait stored privately", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onUploadCvPortrait, enabled = !state.saving) { Text("Upload CV portrait") }
        Text("Your professional details help qualify roles accurately.")
        if (state.loading) CircularProgressIndicator()
        ProfileField("Full name", profile.fullName) { onProfileChange(profile.copy(fullName = it)) }
        ProfileField("Professional headline", profile.headline) { onProfileChange(profile.copy(headline = it)) }
        ProfileField("Professional summary", profile.summary, true) { onProfileChange(profile.copy(summary = it)) }
        ProfileField("Current location", profile.location) { onProfileChange(profile.copy(location = it)) }
        ProfileField("Skills (comma separated)", profile.skills.joinToString(", ")) { onProfileChange(profile.copy(skills = it.entries())) }
        ProfileField("Experience level (entry_level, junior, mid_level, senior, executive)", profile.experienceLevel) { onProfileChange(profile.copy(experienceLevel = it)) }
        ProfileField("Years of experience", profile.yearsExperience) { onProfileChange(profile.copy(yearsExperience = it)) }
        ProfileField("Availability", profile.availability) { onProfileChange(profile.copy(availability = it)) }
        ProfileField("Résumé text (optional)", profile.resumeText, true) { onProfileChange(profile.copy(resumeText = it)) }

        Text("Explicit job preferences", style = MaterialTheme.typography.titleLarge)
        Text("These are your instructions. Learning never overwrites them.")
        ProfileField("Preferred job categories", preferences.preferredCategories.joinToString(", ")) { onPreferencesChange(preferences.copy(preferredCategories = it.entries())) }
        ProfileField("Excluded job categories", preferences.excludedCategories.joinToString(", ")) { onPreferencesChange(preferences.copy(excludedCategories = it.entries())) }
        ProfileField("Preferred countries", preferences.preferredCountries.joinToString(", ")) { onPreferencesChange(preferences.copy(preferredCountries = it.entries())) }
        ProfileField("Work arrangements (remote, hybrid, onsite)", preferences.workArrangements.joinToString(", ")) { onPreferencesChange(preferences.copy(workArrangements = it.entries())) }
        ProfileField("Minimum salary", preferences.salaryMin) { onPreferencesChange(preferences.copy(salaryMin = it)) }
        ProfileField("Maximum salary", preferences.salaryMax) { onPreferencesChange(preferences.copy(salaryMax = it)) }
        ProfileField("Currency (3 letters)", preferences.salaryCurrency) { onPreferencesChange(preferences.copy(salaryCurrency = it.uppercase().take(3))) }
        ProfileField("Preferred experience level", preferences.experienceLevel) { onPreferencesChange(preferences.copy(experienceLevel = it)) }

        Text("Learned preferences", style = MaterialTheme.typography.titleLarge)
        Text("Radar keeps these signals separate from your explicit choices.")
        if (state.snapshot.learnedPreferences.isEmpty()) {
            Text("No learned preferences have been recorded yet.")
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.snapshot.learnedPreferences.forEach { (key, value) ->
                        Text("$key: $value", style = MaterialTheme.typography.bodyMedium)
                    }
                    state.snapshot.lastLearnedAt?.let { Text("Last updated: $it", style = MaterialTheme.typography.labelSmall) }
                }
            }
            OutlinedButton(onClick = onResetLearning, enabled = !state.resettingLearning) {
                Text(if (state.resettingLearning) "Resetting…" else "Reset learned preferences")
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Button(onClick = onSave, enabled = !state.saving && !state.loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.saving) "Saving…" else "Save profile and preferences")
        }
    }
}

@Composable
private fun ProfileField(label: String, value: String, multiline: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth().then(if (multiline) Modifier.heightIn(min = 100.dp) else Modifier),
        minLines = if (multiline) 3 else 1,
        maxLines = if (multiline) 6 else 1
    )
}

private fun String.entries(): List<String> =
    split(",", ";", "\n").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
