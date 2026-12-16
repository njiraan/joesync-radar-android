package com.joesync.radar.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private enum class DiscoveryFilter(val label: String) {
    ALL("All"),
    WORLDWIDE_REMOTE("Worldwide remote"),
    REGION_RESTRICTED("Region-restricted"),
    HYBRID("Hybrid")
}

/**
 * Discovery and listing details use only persisted opportunity data returned by
 * the authenticated search session. Empty states never fabricate sample jobs.
 */
@Composable
fun JobDiscoveryPanel(
    state: JobChatUiState,
    onOpenAssistant: () -> Unit,
    onSaveOpportunity: (JobOpportunity) -> Unit,
    onRejectOpportunity: (JobOpportunity) -> Unit,
    onUpdateOpportunityStage: (JobOpportunity, String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(DiscoveryFilter.ALL.name) }
    var selectedOpportunityId by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = DiscoveryFilter.values().firstOrNull { it.name == filterName } ?: DiscoveryFilter.ALL
    val selectedOpportunity = state.opportunities.firstOrNull { it.id == selectedOpportunityId }
    val visible = state.opportunities.filter { opportunity ->
        val textMatches = query.isBlank() ||
            opportunity.title.contains(query, ignoreCase = true) ||
            opportunity.company.contains(query, ignoreCase = true) ||
            opportunity.description.orEmpty().contains(query, ignoreCase = true) ||
            opportunity.location.orEmpty().contains(query, ignoreCase = true) ||
            opportunity.sourcePlatform.contains(query, ignoreCase = true)
        val arrangement = opportunity.workArrangement.orEmpty().lowercase()
        val arrangementMatches = when (filter) {
            DiscoveryFilter.ALL -> true
            DiscoveryFilter.WORLDWIDE_REMOTE -> arrangement.contains("worldwide") ||
                arrangement.contains("global") || arrangement == "remote"
            DiscoveryFilter.REGION_RESTRICTED -> arrangement.contains("region") ||
                arrangement.contains("country") || arrangement.contains("restricted")
            DiscoveryFilter.HYBRID -> arrangement.contains("hybrid")
        }
        textMatches && arrangementMatches
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (selectedOpportunity != null) {
            val opportunity = selectedOpportunity
            val uriHandler = LocalUriHandler.current
            var stageMenuExpanded by rememberSaveable(opportunity.id) { mutableStateOf(false) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { selectedOpportunityId = null }) { Text("Back to Discover") }
                Text("Listing details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(opportunity.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(opportunity.company, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOfNotNull(opportunity.location, opportunity.countryCode, opportunity.workArrangement)
                                    .distinct().joinToString(" · ").ifBlank { "Location not provided" },
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                listOfNotNull(opportunity.employmentType, opportunity.experienceLevel, opportunity.sourcePlatform)
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text("Salary: ${opportunity.salary ?: "Not listed"}", style = MaterialTheme.typography.bodyMedium)
                            Text("Listing legitimacy: ${opportunity.legitimacyStatus}", fontWeight = FontWeight.SemiBold)
                            opportunity.legitimacyReasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("AI suitability estimate", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                opportunity.candidateMatchScore?.let { "Candidate match score: $it" }
                                    ?: "Candidate match: not assessed",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text("Qualification: ${opportunity.qualificationStatus}")
                            opportunity.qualificationEvidence?.let { evidence ->
                                evidence.fitSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                evidence.strengths.forEach { Text("Strength: $it", style = MaterialTheme.typography.bodySmall) }
                                evidence.gaps.forEach { Text("Gap: $it", style = MaterialTheme.typography.bodySmall) }
                                evidence.redFlags.forEach { Text("Caution: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                evidence.limitations.forEach { Text("Not verified: $it", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                            } ?: Text(
                                "No AI assessment is available for this listing yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Job description", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(opportunity.description ?: "The source did not provide a description.")
                            TextButton(onClick = { runCatching { uriHandler.openUri(opportunity.sourceUrl) } }) {
                                Text("Open original listing")
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.savedJobIds.containsKey(opportunity.id)) {
                            androidx.compose.foundation.layout.Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(
                                    onClick = { stageMenuExpanded = true },
                                    enabled = opportunity.id !in state.busyOpportunityIds,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Manage application") }
                                DropdownMenu(
                                    expanded = stageMenuExpanded,
                                    onDismissRequest = { stageMenuExpanded = false }
                                ) {
                                    listOf("ready_to_apply", "applied", "contacted", "response_received", "interview", "offer", "hired", "rejected", "closed").forEach { stage ->
                                        DropdownMenuItem(
                                            text = { Text(stage.replace('_', ' ').replaceFirstChar { it.uppercase() }) },
                                            onClick = {
                                                stageMenuExpanded = false
                                                onUpdateOpportunityStage(opportunity, stage)
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            Button(
                                onClick = { onSaveOpportunity(opportunity) },
                                enabled = opportunity.id !in state.busyOpportunityIds,
                                modifier = Modifier.weight(1f)
                            ) { Text("Save job") }
                        }
                        OutlinedButton(
                            onClick = { onRejectOpportunity(opportunity); selectedOpportunityId = null },
                            enabled = opportunity.id !in state.busyOpportunityIds
                        ) { Text("Not relevant") }
                    }
                }
            }
        } else {
            Text("Discover", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Review opportunities collected from your approved searches.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search role, skill, company or region…") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DiscoveryFilter.values().forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filterName = option.name },
                        label = { Text(option.label) }
                    )
                }
            }
            if (state.isCollecting || state.isExecuting) {
                Text("Updating your search results…", color = MaterialTheme.colorScheme.primary)
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (visible.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    if (state.opportunities.isEmpty()) "No live listings yet"
                                    else "No matching opportunities",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (state.opportunities.isEmpty())
                                        "JoeSync will show real listings here after a search is prepared, approved and collected. No sample jobs are being presented as real opportunities."
                                    else "Try another search term or change the location filter.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (state.opportunities.isEmpty()) {
                                    Button(onClick = onOpenAssistant, modifier = Modifier.fillMaxWidth()) {
                                        Text("Ask JoeSync to search")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(visible, key = { it.id }) { opportunity ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            onClick = { selectedOpportunityId = opportunity.id }
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(opportunity.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(opportunity.company, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    listOfNotNull(opportunity.workArrangement, opportunity.location, opportunity.countryCode)
                                        .distinct().joinToString(" · ").ifBlank { "Location not provided" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        opportunity.salary ?: "Salary not listed",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        opportunity.qualificationStatus.replace('_', ' '),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text("View listing details →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            state.status?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
