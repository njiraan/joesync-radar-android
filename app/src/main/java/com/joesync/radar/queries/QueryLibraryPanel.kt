package com.joesync.radar.queries

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val queryCategories = listOf(
    "Job: Virtual Assistance",
    "Job: Data Entry & Data Management",
    "Job: Administrative Support",
    "Job: Customer Support",
    "Job: Sales Support & Sales Operations",
    "Job: Copywriting & Ghostwriting",
    "Job: Transcription & Documentation",
    "Job: Web & App Development",
    "Service: AI Automation & Workflow Engineering",
    "Founder Pain: Startup & Operational Problems"
)

@Composable
fun QueryLibraryPanel(
    state: QueryLibraryUiState,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onCreate: (NewSearchQuery) -> Unit,
    onAssignSource: (String, String, String) -> Unit,
    onSetActive: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(queryCategories.first()) }
    var platform by rememberSaveable { mutableStateOf("Unassigned") }
    var phrase by rememberSaveable { mutableStateOf("") }
    var keywords by rememberSaveable { mutableStateOf("") }
    var countryCode by rememberSaveable { mutableStateOf("US") }
    var maxResults by rememberSaveable { mutableStateOf("25") }
    var priority by rememberSaveable { mutableStateOf("medium") }
    var categoryExpanded by rememberSaveable { mutableStateOf(false) }
    var platformExpanded by rememberSaveable { mutableStateOf(false) }
    var countryExpanded by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<SavedSearchQuery?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Query Library", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Create and organise search instructions. Saving a query does not run a search or spend actor credits.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("NEW QUERY DRAFT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Query name") },
                    placeholder = { Text("US — Remote virtual assistant roles") },
                    singleLine = true
                )

                Text("Opportunity category", style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { categoryExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(category)
                }
                DropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                    queryCategories.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                            category = option
                            platform = "Unassigned"
                            categoryExpanded = false
                        }
                        )
                    }
                }

                Text("Source (optional)", style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { platformExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (platform == "Unassigned") "Unassigned — choose later" else platform)
                }
                DropdownMenu(expanded = platformExpanded, onDismissRequest = { platformExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Unassigned — choose later") },
                        onClick = { platform = "Unassigned"; platformExpanded = false }
                    )
                    state.sources
                        .filter { isJobQuery(category) && countryCode in it.countries }
                        .forEach { source ->
                        DropdownMenuItem(
                            text = { Text("${source.name} · ${source.platform} · ${source.testStatus}") },
                            onClick = { platform = source.actorId; platformExpanded = false }
                        )
                    }
                }
                val compatibleSources = state.sources.filter {
                    isJobQuery(category) && countryCode in it.countries
                }
                if (compatibleSources.isEmpty()) {
                    Text(
                        if (isJobQuery(category)) {
                            "No enabled, schema-validated job source is available for this country yet. Save as an unassigned draft."
                        } else {
                            "Current registered actors are job-board sources and have not passed an execution test yet. Service or founder-pain sources also need to be registered before assignment."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search phrase / intent") },
                    placeholder = { Text("remote virtual assistant hiring OR need a virtual assistant") },
                    minLines = 2,
                    maxLines = 4
                )
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { keywords = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Keywords (optional)") },
                    placeholder = { Text("remote, virtual assistant, executive assistant") },
                    minLines = 2,
                    maxLines = 4
                )

                Text("One target country per query", style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { countryExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(state.countries.firstOrNull { it.code == countryCode }?.name ?: "Select country")
                }
                DropdownMenu(expanded = countryExpanded, onDismissRequest = { countryExpanded = false }) {
                    state.countries.forEach { country ->
                        DropdownMenuItem(
                            text = { Text(country.name) },
                            onClick = {
                                countryCode = country.code
                                if (state.sources.none { it.actorId == platform && country.code in it.countries }) {
                                    platform = "Unassigned"
                                }
                                countryExpanded = false
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = maxResults,
                    onValueChange = { maxResults = it.filter(Char::isDigit).take(4) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Maximum results (1–2000)") },
                    singleLine = true
                )
                Text("Priority", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("low", "medium", "high").forEach { value ->
                        OutlinedButton(
                            onClick = { priority = value },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (priority == value) "✓ ${value.replaceFirstChar(Char::uppercase)}" else value.replaceFirstChar(Char::uppercase))
                        }
                    }
                }

                Button(
                    onClick = {
                        onCreate(
                            NewSearchQuery(
                                name = name,
                                category = category,
                                platform = platform,
                                searchPhrase = phrase,
                                keywords = keywords,
                                countryCode = countryCode,
                                maxResults = maxResults.toIntOrNull() ?: 25,
                                priority = priority
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSaving && !state.isLoading,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(if (state.isSaving) "Saving draft…" else "Save query draft")
                }
                Text(
                    "New queries are saved inactive and pending review. Execution is not available from this screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("SAVED QUERIES · ${state.queries.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            TextButton(onClick = onRefresh, enabled = !state.isLoading) { Text("Refresh") }
        }

        if (state.isLoading && state.queries.isEmpty()) {
            Text("Loading your saved queries…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (state.queries.isEmpty()) {
            Text("No saved queries yet. Create your first query draft above.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        state.queries.forEach { query ->
            var assignmentCountry by rememberSaveable(query.id) {
                mutableStateOf(query.countryCode.ifBlank { state.countries.firstOrNull { it.code == "US" }?.code ?: state.countries.firstOrNull()?.code.orEmpty() })
            }
            var assignmentActor by rememberSaveable(query.id) {
                mutableStateOf(query.apifyActorId)
            }
            var assignmentCountryExpanded by rememberSaveable(query.id) { mutableStateOf(false) }
            var assignmentActorExpanded by rememberSaveable(query.id) { mutableStateOf(false) }
            val jobQuery = isJobQuery(query.category)
            val compatibleSources = state.sources.filter { assignmentCountry in it.countries }
            val selectedSource = compatibleSources.firstOrNull { it.actorId == assignmentActor }

            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(query.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(query.category, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Text("${query.platform} · ${query.countryName.ifBlank { query.countryCode }}", style = MaterialTheme.typography.bodySmall)
                    Text(query.searchPhrase, style = MaterialTheme.typography.bodyMedium)
                    if (query.keywords.isNotEmpty()) {
                        Text("Keywords: ${query.keywords.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (jobQuery) {
                        Text("SOURCE MAPPING", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text("Choose one target country and a schema-validated actor. Mapping does not run the actor.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(
                            onClick = { assignmentCountryExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(state.countries.firstOrNull { it.code == assignmentCountry }?.name ?: "Select target country")
                        }
                        DropdownMenu(
                            expanded = assignmentCountryExpanded,
                            onDismissRequest = { assignmentCountryExpanded = false }
                        ) {
                            state.countries.forEach { country ->
                                DropdownMenuItem(
                                    text = { Text(country.name) },
                                    onClick = {
                                        assignmentCountry = country.code
                                        if (state.sources.none { it.actorId == assignmentActor && country.code in it.countries }) {
                                            assignmentActor = ""
                                        }
                                        assignmentCountryExpanded = false
                                    }
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { assignmentActorExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = compatibleSources.isNotEmpty()
                        ) {
                            Text(selectedSource?.let { "${it.name} · ${it.testStatus}" } ?: "Select a compatible source")
                        }
                        DropdownMenu(
                            expanded = assignmentActorExpanded,
                            onDismissRequest = { assignmentActorExpanded = false }
                        ) {
                            compatibleSources.forEach { source ->
                                DropdownMenuItem(
                                    text = { Text("${source.name} · ${source.platform} · ${source.testStatus}") },
                                    onClick = {
                                        assignmentActor = source.actorId
                                        assignmentActorExpanded = false
                                    }
                                )
                            }
                        }
                        if (compatibleSources.isEmpty()) {
                            Text("No enabled, schema-validated actor currently supports this country.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Actor execution status: ${selectedSource?.testStatus ?: "Not assigned"}. Paid execution remains behind the separate approval step.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = { onAssignSource(query.id, assignmentActor, assignmentCountry) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isSaving && assignmentActor.isNotBlank() && selectedSource != null
                        ) {
                            Text(if (state.isSaving) "Saving mapping…" else "Save source mapping")
                        }
                    }
                    Text(
                        "${query.maxResults} max results · ${query.priority} priority · ${query.approvalStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Switch(
                                checked = query.isActive,
                                onCheckedChange = { onSetActive(query.id, it) }
                            )
                            Text(if (query.isActive) "Active (manual)" else "Inactive")
                        }
                        TextButton(onClick = { deleteTarget = query }) { Text("Delete") }
                    }
                }
            }
        }

        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back to dashboard") }
    }

    deleteTarget?.let { query ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete query?") },
            text = { Text("Delete “${query.name}” from this workspace? This does not delete discoveries or past search runs.") },
            confirmButton = {
                TextButton(onClick = { onDelete(query.id); deleteTarget = null }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}


private fun isJobQuery(category: String): Boolean {
    val value = category.trim().lowercase()
    return value.startsWith("job:") || value == "job opportunities" || value.endsWith(" jobs")
}
