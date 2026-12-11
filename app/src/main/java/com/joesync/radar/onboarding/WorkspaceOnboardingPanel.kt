package com.joesync.radar.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Configure your Radar",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Set the market context and opportunity signals Radar should use to discover and qualify relevant opportunities.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeading("01 · WORKSPACE PROFILE", "Tell Radar who you are and which market matters.")
                FormField("Your role", form.profession, "Founder, investor, operator, analyst…") {
                    onFormChange(form.copy(profession = it))
                }
                FormField("Industry / sector focus", form.industry, "B2B SaaS, fintech, healthcare, professional services…") {
                    onFormChange(form.copy(industry = it))
                }
                FormField(
                    "Company, role or investment thesis",
                    form.businessDescription,
                    "Describe what your organisation does, the service you provide, or the investment thesis you follow.",
                    minLines = 3
                ) {
                    onFormChange(form.copy(businessDescription = it))
                }
                FormField(
                    "Ideal companies or teams",
                    form.targetAudience,
                    "Which businesses, founders, teams or decision-makers should Radar find?",
                    minLines = 3
                ) {
                    onFormChange(form.copy(targetAudience = it))
                }
                FormField(
                    "Target company size (optional)",
                    form.targetCompanySize,
                    "1–50 employees, early-stage startups, growth-stage companies…"
                ) {
                    onFormChange(form.copy(targetCompanySize = it))
                }
                FormField(
                    "Products, services or investment themes",
                    form.offerings,
                    "Separate multiple items with commas.",
                    minLines = 2
                ) {
                    onFormChange(form.copy(offerings = it))
                }
            }
        }

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeading("02 · OPPORTUNITY SIGNALS", "Describe the problems and evidence that indicate a worthwhile opportunity.")
                FormField(
                    "Business problems to detect",
                    form.problemsToDetect,
                    "Manual operations, slow lead follow-up, fragmented CRM, repetitive reporting…",
                    minLines = 3
                ) {
                    onFormChange(form.copy(problemsToDetect = it))
                }
                FormField(
                    "Buying and urgency signals",
                    form.buyingSignals,
                    "Public complaints, hiring for operations roles, expansion, requests for help…",
                    minLines = 3
                ) {
                    onFormChange(form.copy(buyingSignals = it))
                }
                FormField(
                    "Target countries",
                    form.targetCountries,
                    "United States, United Kingdom, Germany, France, Netherlands…"
                ) {
                    onFormChange(form.copy(targetCountries = it))
                }
                FormField(
                    "Preferred public sources (optional)",
                    form.preferredSources,
                    "Reddit, Hacker News, Indie Hackers, Indeed, Glassdoor…",
                    minLines = 2
                ) {
                    onFormChange(form.copy(preferredSources = it))
                }
            }
        }

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeading("03 · QUALIFICATION RULES", "Help the AI distinguish strong, actionable signals from noise.")
                FormField(
                    "Keywords to prioritise (optional)",
                    form.targetKeywords,
                    "Workflow automation, CRM, lead response, manual reporting…",
                    minLines = 2
                ) {
                    onFormChange(form.copy(targetKeywords = it))
                }
                FormField(
                    "Exclude these results (optional)",
                    form.exclusions,
                    "Tutorials, generic advice, affiliate posts, job-seeker requests…",
                    minLines = 2
                ) {
                    onFormChange(form.copy(exclusions = it))
                }
                FormField(
                    "What makes an opportunity worth pursuing? (optional)",
                    form.qualificationInstructions,
                    "Mention evidence quality, urgency, business impact and fit.",
                    minLines = 3
                ) {
                    onFormChange(form.copy(qualificationInstructions = it))
                }
                FormField(
                    "Outreach writing tone",
                    form.writingTone,
                    "Professional, direct, friendly…"
                ) {
                    onFormChange(form.copy(writingTone = it))
                }
            }
        }

        Text(
            text = "Separate list items with commas or new lines. Radar will only use sources that are actually configured and available in your workspace.",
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
private fun SectionHeading(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
