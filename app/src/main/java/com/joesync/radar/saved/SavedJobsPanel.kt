package com.joesync.radar.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.joesync.radar.chat.SAVED_JOB_STAGES
import com.joesync.radar.chat.SavedJobOpportunity

private enum class ApplicationFilter(val label: String, val stages: Set<String>? = null) {
    ALL("All"),
    SAVED("Saved", setOf("saved")),
    PREPARING("Preparing", setOf("ready_to_apply")),
    APPLIED("Applied", setOf("applied", "contacted", "response_received")),
    INTERVIEW("Interview", setOf("interview")),
    OFFER("Offer", setOf("offer")),
    HIRED("Hired", setOf("hired")),
    CLOSED("Rejected / closed", setOf("rejected", "closed"))
}

@Composable
fun SavedJobsPanel(
    state: SavedJobsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onUpdateStage: (SavedJobOpportunity, String) -> Unit,
    onManageDrafts: (SavedJobOpportunity) -> Unit
) {
    var selectedFilterName by rememberSaveable { mutableStateOf(ApplicationFilter.ALL.name) }
    val selectedFilter = ApplicationFilter.values().firstOrNull { it.name == selectedFilterName }
        ?: ApplicationFilter.ALL
    val visibleJobs = state.jobs.filter { job ->
        selectedFilter.stages == null || job.stage in selectedFilter.stages
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onBack) { Text("Back to assistant") }
            TextButton(onClick = onRefresh, enabled = !state.isLoading) { Text("Refresh") }
        }
        Text("Applications", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Track the roles you saved and move each one through your application stages. Changes stay in your private workspace.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ApplicationFilter.values().toList(), key = { it.name }) { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilterName = filter.name },
                    label = { Text(filter.label) }
                )
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            state.isLoading && state.jobs.isEmpty() -> CircularProgressIndicator()
            state.jobs.isEmpty() -> {
                Text(
                    "No saved jobs yet. Save an opportunity from your assistant conversation and it will appear here.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (visibleJobs.isEmpty()) {
                    item {
                        Text(
                            "No applications in the " + selectedFilter.label.lowercase() + " stage yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(visibleJobs, key = { it.savedJobId }) { saved ->
                    SavedJobCard(
                        saved = saved,
                        busy = saved.savedJobId in state.busySavedJobIds,
                        onStageChange = { onUpdateStage(saved, it) },
                        onManageDrafts = { onManageDrafts(saved) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedJobCard(
    saved: SavedJobOpportunity,
    busy: Boolean,
    onStageChange: (String) -> Unit,
    onManageDrafts: () -> Unit
) {
    val opportunity = saved.opportunity
    val uriHandler = LocalUriHandler.current
    var expanded by rememberSaveable(saved.savedJobId) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(opportunity.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(opportunity.company, style = MaterialTheme.typography.bodyMedium)
            Text(
                listOfNotNull(opportunity.location, opportunity.countryCode, opportunity.workArrangement)
                    .distinct().joinToString(" · ").ifBlank { "Location not provided" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("Source: ${opportunity.sourcePlatform}", style = MaterialTheme.typography.labelMedium)
            Text(
                "Stage: ${saved.stage.replace('_', ' ').replaceFirstChar { it.uppercase() }}",
                style = MaterialTheme.typography.bodyMedium
            )
            opportunity.salary?.let { Text("Salary: $it", style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { runCatching { uriHandler.openUri(opportunity.sourceUrl) } }) {
                Text("Open original listing")
            }
            OutlinedButton(onClick = onManageDrafts) { Text("Manage application drafts") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { expanded = true }, enabled = !busy) {
                    Text(if (busy) "Updating…" else "Update stage")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    SAVED_JOB_STAGES.forEach { stage ->
                        DropdownMenuItem(
                            text = { Text(stage.replace('_', ' ').replaceFirstChar { it.uppercase() }) },
                            onClick = { expanded = false; onStageChange(stage) }
                        )
                    }
                }
            }
        }
    }
}
