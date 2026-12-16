package com.joesync.radar.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalUriHandler
import java.util.Locale

@Composable
fun JobChatPanel(
    state: JobChatUiState,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onSuggestedPrompt: (String) -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onApproveSources: () -> Unit,
    onExecuteApproved: () -> Unit,
    onCollectResults: () -> Unit,
    onSaveOpportunity: (JobOpportunity) -> Unit,
    onRejectOpportunity: (JobOpportunity) -> Unit,
    onUpdateOpportunityStage: (JobOpportunity, String) -> Unit,
    onOpenSavedJobs: () -> Unit,
    onOpenOverview: () -> Unit,
    onOpenSources: () -> Unit
) {
    var confirmExecution by rememberSaveable { mutableStateOf(false) }

    if (confirmExecution) {
        AlertDialog(
            onDismissRequest = { confirmExecution = false },
            title = { Text("Start paid job discovery?") },
            text = {
                Text(
                    "This will start ${state.selectedSources.sumOf { it.plannedRunCount }} Apify actor run(s). " +
                        "The maximum approved spend is ${state.approvedTotalCapUsd?.money() ?: state.selectedMaximumSpendUsd.money()} USD. " +
                        "This action is separate from approval and may incur charges up to that cap."
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmExecution = false
                    onExecuteApproved()
                }) { Text("Start paid search") }
            },
            dismissButton = {
                TextButton(onClick = { confirmExecution = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ChatHeader(onOpenOverview = onOpenOverview, onOpenSources = onOpenSources, onOpenSavedJobs = onOpenSavedJobs)
        IntroCard()

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.messages, key = { it.id }) { message ->
                MessageBubble(message)
            }

            if (state.isLoadingHistory || state.isSending || state.isPreparing || state.isApproving ||
                state.isExecuting || state.isCollecting) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = when {
                                state.isLoadingHistory -> "Restoring your previous conversation…"
                                state.isSending -> "Thinking…"
                                state.isPreparing -> "Validating live actor schemas…"
                                state.isApproving -> "Recording cost approval…"
                                state.isExecuting -> "Submitting approved actor runs…"
                                else -> "Checking runs and collecting results…"
                            },
                            modifier = Modifier.padding(start = 10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (state.sources.isNotEmpty()) {
                item { SourceSummary(state) }
                items(state.sources, key = { it.actorRegistryId }) { source ->
                    SourcePreviewCard(
                        source = source,
                        selectionEnabled = state.approvalId == null && !state.executionStarted,
                        onToggle = { onToggleSource(source.actorRegistryId, it) }
                    )
                }

                if (state.approvalId == null && !state.executionStarted) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Selected search budget", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${state.selectedSources.size} source(s) selected · ${state.selectedSources.sumOf { it.plannedRunCount }} run(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "${state.selectedMaximumSpendUsd.money()} USD maximum",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Selecting sources does not spend money. Approval records this exact maximum for 15 minutes; it does not start an actor.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = onApproveSources,
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = state.selectedSources.isNotEmpty() &&
                                        !state.isApproving && !state.isPreparing
                                ) {
                                    Text(if (state.isApproving) "Approving…" else "Approve selected budget")
                                }
                            }
                        }
                    }
                }

                if (state.approvalId != null && !state.executionStarted) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Budget approved", fontWeight = FontWeight.Bold)
                                Text(
                                    "Maximum: ${state.approvedTotalCapUsd?.money() ?: "0.0000"} USD",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    "Expires: ${state.approvalExpiresAt ?: "15 minutes after approval"}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "No actor has started yet. Starting the search is a separate paid action.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(
                                    onClick = { confirmExecution = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.isExecuting
                                ) {
                                    Text("Review and start paid search")
                                }
                            }
                        }
                    }
                }

                if (state.executionStarted) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Search execution", fontWeight = FontWeight.Bold)
                                Text(
                                    state.runStatusSummary ?: "Actor runs submitted.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                state.resultsFound?.let {
                                    Text("$it job listing(s) collected", style = MaterialTheme.typography.titleMedium)
                                }
                                state.searchStatus?.let {
                                    Text("Search status: $it", style = MaterialTheme.typography.bodySmall)
                                }
                                Button(
                                    onClick = onCollectResults,
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.isCollecting && !state.isExecuting
                                ) {
                                    Text(if (state.isCollecting) "Refreshing…" else "Refresh run status and collect results")
                                }
                            }
                        }
                    }
                }
            }

            if (state.opportunities.isNotEmpty()) {
                item {
                    Text(
                        "Persisted opportunities",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(state.opportunities, key = { it.id }) { opportunity ->
                    OpportunityCard(
                        opportunity = opportunity,
                        saved = state.savedJobIds.containsKey(opportunity.id),
                        busy = opportunity.id in state.busyOpportunityIds,
                        onSave = { onSaveOpportunity(opportunity) },
                        onReject = { onRejectOpportunity(opportunity) },
                        onStageChange = { onUpdateOpportunityStage(opportunity, it) }
                    )
                }
            } else if (state.executionStarted && (state.resultsFound ?: 0) > 0) {
                item {
                    Text(
                        "The run ledger reports results, but no persisted listing rows were returned for this search session. Refresh after collection completes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        state.status?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        state.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        if (state.messages.size <= 1) QuickPrompts(onSuggestedPrompt)

        ChatComposer(
            value = state.draft,
            enabled = !state.isLoadingHistory && !state.isSending && !state.isPreparing && !state.isApproving &&
                !state.isExecuting && !state.isCollecting,
            onValueChange = onDraftChange,
            onSend = onSend
        )
    }
}

@Composable
private fun OpportunityCard(
    opportunity: JobOpportunity,
    saved: Boolean,
    busy: Boolean,
    onSave: () -> Unit,
    onReject: () -> Unit,
    onStageChange: (String) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var stageMenuExpanded by rememberSaveable(opportunity.id) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(opportunity.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(opportunity.company, style = MaterialTheme.typography.bodyMedium)
            Text(
                listOfNotNull(opportunity.location, opportunity.countryCode, opportunity.workArrangement).distinct().joinToString(" · ").ifBlank { "Location not provided" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(listOfNotNull(opportunity.sourcePlatform, opportunity.employmentType, opportunity.experienceLevel).joinToString(" · "), style = MaterialTheme.typography.labelMedium)
            opportunity.salary?.let { Text("Salary: $it", style = MaterialTheme.typography.bodySmall) }
            Text("Legitimacy: ${opportunity.legitimacyStatus}", style = MaterialTheme.typography.bodySmall)
            opportunity.legitimacyReasons.take(2).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            Text(if (opportunity.candidateMatchScore == null) "Candidate fit: not assessed" else "Candidate fit score: ${opportunity.candidateMatchScore}", style = MaterialTheme.typography.bodySmall)
            Text("Qualification: ${opportunity.qualificationStatus}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            opportunity.qualificationEvidence?.let { evidence ->
                Spacer(Modifier.height(4.dp))
                Text("AI assessment details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                evidence.fitSummary?.let { Text("Candidate fit: $it", style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Fit confidence: ${evidence.fitConfidence?.let { "${(it * 100).toInt()}%" } ?: "Not provided"} · Location eligibility: ${evidence.locationEligibility ?: "Unclear"}",
                    style = MaterialTheme.typography.bodySmall
                )
                evidence.strengths.take(3).forEach { Text("Strength: $it", style = MaterialTheme.typography.bodySmall) }
                evidence.gaps.take(3).forEach { Text("Gap: $it", style = MaterialTheme.typography.bodySmall) }
                evidence.fitReasons.take(3).forEach { Text("Fit reason: $it", style = MaterialTheme.typography.bodySmall) }
                evidence.legitimacySummary?.let { Text("Listing assessment: $it", style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Legitimacy confidence: ${evidence.legitimacyConfidence?.let { "${(it * 100).toInt()}%" } ?: "Not provided"}",
                    style = MaterialTheme.typography.bodySmall
                )
                evidence.redFlags.take(4).forEach { Text("Warning: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                evidence.positiveSignals.take(3).forEach { Text("Positive signal: $it", style = MaterialTheme.typography.bodySmall) }
                evidence.limitations.take(3).forEach { Text("Not verified: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                evidence.overallSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                listOfNotNull(evidence.provider, evidence.model).takeIf { it.isNotEmpty() }?.let {
                    Text("Assessment model: ${it.joinToString(" · ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            opportunity.description?.take(360)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { runCatching { uriHandler.openUri(opportunity.sourceUrl) } }) { Text("Open original listing") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!saved) {
                    Button(onClick = onSave, enabled = !busy) { Text(if (busy) "Saving…" else "Save job") }
                    TextButton(onClick = onReject, enabled = !busy) { Text("Not relevant") }
                } else {
                    Box {
                        OutlinedButton(onClick = { stageMenuExpanded = true }, enabled = !busy) { Text(if (busy) "Updating…" else "Manage application") }
                        DropdownMenu(expanded = stageMenuExpanded, onDismissRequest = { stageMenuExpanded = false }) {
                            listOf("ready_to_apply", "applied", "contacted", "response_received", "interview", "offer", "hired", "rejected", "closed").forEach { stage ->
                                DropdownMenuItem(
                                    text = { Text(stage.replace('_', ' ').replaceFirstChar { it.uppercase() }) },
                                    onClick = { stageMenuExpanded = false; onStageChange(stage) }
                                )
                            }
                        }
                    }
                    Text("Saved to tracker", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
@Composable
private fun ChatHeader(onOpenOverview: () -> Unit, onOpenSources: () -> Unit, onOpenSavedJobs: () -> Unit) {
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "JOESYNC",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(text = "Job assistant", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(imageVector = Icons.Filled.Menu, contentDescription = "Open navigation menu")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("Overview") },
                    onClick = { menuExpanded = false; onOpenOverview() }
                )
                DropdownMenuItem(
                    text = { Text("Discovery Sources") },
                    onClick = { menuExpanded = false; onOpenSources() }
                )
                DropdownMenuItem(
                    text = { Text("Saved Jobs") },
                    onClick = { menuExpanded = false; onOpenSavedJobs() }
                )
                DropdownMenuItem(
                    text = { Text("Applications · Coming soon") },
                    onClick = {},
                    enabled = false
                )
                DropdownMenuItem(
                    text = { Text("Profile · Coming soon") },
                    onClick = {},
                    enabled = false
                )
                DropdownMenuItem(
                    text = { Text("Settings · Coming soon") },
                    onClick = {},
                    enabled = false
                )
            }
        }
    }
}

@Composable
private fun IntroCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Find work through conversation.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Describe the roles you want. I'll clarify missing details, build a search brief and check which sources are ready.",
                modifier = Modifier.padding(top = 5.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.88f),
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(
                topStart = 18.dp, topEnd = 18.dp,
                bottomEnd = if (isUser) 5.dp else 18.dp,
                bottomStart = if (isUser) 18.dp else 5.dp
            ),
            tonalElevation = if (isUser) 0.dp else 1.dp
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    if (isUser) "YOU" else "JOESYNC AI",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    message.content,
                    modifier = Modifier.padding(top = 5.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun QuickPrompts(onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("START WITH A ROLE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PromptChip("Virtual assistant", onSelect)
            PromptChip("Data entry", onSelect)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PromptChip("Customer support", onSelect)
            PromptChip("Automation", onSelect)
        }
    }
}

@Composable
private fun PromptChip(label: String, onSelect: (String) -> Unit) {
    OutlinedButton(
        onClick = { onSelect("I'm looking for remote $label opportunities. Ask me for any important details you still need.") },
        shape = RoundedCornerShape(50)
    ) { Text(label, style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun ChatComposer(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            placeholder = { Text("Tell me what kind of work you want…") },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(18.dp)
        )
        Button(
            onClick = onSend,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled && value.isNotBlank(),
            shape = RoundedCornerShape(14.dp)
        ) { Text(if (enabled) "Send message" else "Please wait…") }
    }
}

@Composable
private fun SourceSummary(state: JobChatUiState) {
    val ready = state.sources.count { it.readiness == "ready_for_explicit_approval" }
    val blocked = state.sources.size - ready
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Live discovery source check", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                SourceCount("Ready", ready)
                SourceCount("Blocked", blocked)
            }
            Text(
                "Live actor schemas and input previews have been checked. No paid actor runs have started.",
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun SourceCount(label: String, count: Int) {
    Column {
        Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SourcePreviewCard(
    source: DiscoverySourcePreview,
    selectionEnabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val ready = source.readiness == "ready_for_explicit_approval"
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(source.name, fontWeight = FontWeight.SemiBold)
                    Text(source.platform, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    if (ready) "Ready" else "Blocked",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                if (ready && selectionEnabled) {
                    Checkbox(checked = source.selected, onCheckedChange = onToggle)
                }
            }
            Text(
                "Maximum per run: ${source.maxRunCostUsd.money()} USD · Planned runs: ${source.plannedRunCount}",
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                "If selected: ${source.approvalCostUsd.money()} USD maximum",
                modifier = Modifier.padding(top = 3.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                source.countryScope,
                modifier = Modifier.padding(top = 5.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (source.firstPaidRunIsTest) {
                Text(
                    "First paid run for this actor — review its output carefully before expanding usage.",
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            source.blockers.take(5).forEach { blocker ->
                Text(
                    "• $blocker",
                    modifier = Modifier.padding(top = 5.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun Double.money(): String = String.format(Locale.US, "%.4f", this)
