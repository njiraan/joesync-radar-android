package com.joesync.radar.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun WorkspaceOnboardingPanel(
    state: WorkspaceOnboardingUiState,
    onFormChange: (WorkspaceOnboardingForm) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    if (state.isLoading) {
        CircularProgressIndicator()
        return
    }

    val form = state.form
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Set up your Radar",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Tell JoeSync Radar what your business does and which real-world opportunities it should find. You can change these settings later.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )

        FormField("Your role / profession", form.profession, "e.g. Founder, Automation Engineer") {
            onFormChange(form.copy(profession = it))
        }
        FormField("Industry", form.industry, "e.g. B2B SaaS, fintech, professional services") {
            onFormChange(form.copy(industry = it))
        }
        FormField("What does your business offer?", form.businessDescription, "Describe the service, product or outcome you provide.", minLines = 3) {
            onFormChange(form.copy(businessDescription = it))
        }
        FormField("Ideal target audience", form.targetAudience, "Which companies, teams or decision-makers should Radar find?", minLines = 3) {
            onFormChange(form.copy(targetAudience = it))
        }
        FormField("Target company size", form.targetCompanySize, "e.g. 1–50 employees, early-stage startups, PE/VC portfolio companies") {
            onFormChange(form.copy(targetCompanySize = it))
        }
        FormField("Products / services offered", form.offerings, "Separate multiple items with commas.", minLines = 2) {
            onFormChange(form.copy(offerings = it))
        }
        FormField("Business problems to detect", form.problemsToDetect, "e.g. manual operations, slow lead follow-up, fragmented CRM, repetitive reporting", minLines = 3) {
            onFormChange(form.copy(problemsToDetect = it))
        }
        FormField("Buying signals", form.buyingSignals, "e.g. hiring for operations roles, public complaints, expansion, requests for workflow help", minLines = 3) {
            onFormChange(form.copy(buyingSignals = it))
        }
        FormField("Target countries", form.targetCountries, "e.g. United States, United Kingdom, Germany, France, Netherlands") {
            onFormChange(form.copy(targetCountries = it))
        }
        FormField("Preferred public sources", form.preferredSources, "e.g. Reddit, Hacker News, Indie Hackers, Indeed, Glassdoor", minLines = 2) {
            onFormChange(form.copy(preferredSources = it))
        }
        FormField("Keywords to prioritise", form.targetKeywords, "e.g. workflow automation, CRM, lead response, manual reporting", minLines = 2) {
            onFormChange(form.copy(targetKeywords = it))
        }
        FormField("Exclude these results", form.exclusions, "e.g. tutorials, generic advice, affiliate posts, job-seeker requests", minLines = 2) {
            onFormChange(form.copy(exclusions = it))
        }
        FormField("Qualification instructions", form.qualificationInstructions, "What makes a problem worth pursuing? Mention evidence, urgency and business impact.", minLines = 3) {
            onFormChange(form.copy(qualificationInstructions = it))
        }
        FormField("Writing tone", form.writingTone, "e.g. Professional, direct, friendly") {
            onFormChange(form.copy(writingTone = it))
        }

        Text(
            text = "Separate list items with commas. Radar will only search sources that are actually configured and available in your workspace.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Button(
            onClick = onSave,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSaving,
            shape = RoundedCornerShape(14.dp)
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(end = 8.dp),
                    strokeWidth = 2.dp
                )
                Text("Saving setup…")
            } else {
                Text("Save and continue")
            }
        }

        OutlinedButton(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isSaving
        ) {
            Text("Reload workspace setup")
        }
        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Sign out")
        }
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    placeholder: String,
    minLines: Int = 1,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        minLines = minLines,
        maxLines = if (minLines == 1) 2 else 5,
        shape = RoundedCornerShape(12.dp)
    )
}
