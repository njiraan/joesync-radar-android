package com.joesync.radar.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SourcesPanel(
    state: SourceRegistryUiState,
    onRefresh: () -> Unit,
    onInspectLiveSchemas: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Discovery Sources",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Review the real source registry before enabling searches. Opening this screen does not start an Actor run or spend credits.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (state.isLoading && state.sources.isEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
        }

        Text(
            text = "${state.sources.count { it.enabled }} enabled · ${state.sources.count { it.configurationStatus.equals("Valid", true) }} config-validated · ${state.sources.count { it.testStatus.equals("passed", true) }} execution-tested · ${state.sources.size} registered",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )

        Text(
            text = "Important: Enabled only means the source is switched on in the registry. It is not ready to run until its actor configuration is validated and an execution test passes. No paid runs start from this screen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        state.inspectionSummary?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        state.inspectionError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(
            onClick = onInspectLiveSchemas,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isInspecting && !state.isLoading,
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(if (state.isInspecting) "Inspecting live actor schemas…" else "Inspect live Apify schemas (admin)")
        }

        state.sources.forEach { source ->
            SourceCard(source)
        }

        if (!state.isLoading && state.sources.isEmpty() && state.error == null) {
            Text(
                text = "No discovery sources are registered yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Button(
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isLoading,
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(if (state.isLoading) "Refreshing…" else "Refresh sources")
        }
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Back to dashboard")
        }
    }
}

@Composable
private fun SourceCard(source: RadarSource) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(source.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = source.platform,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(source.actorId, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "Configuration: ${source.configurationStatus} · Execution test: ${source.testStatus}",
                style = MaterialTheme.typography.bodyMedium
            )
            if (source.purpose.isNotBlank()) {
                Text(source.purpose, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (source.countries.isNotEmpty()) {
                Text(
                    text = "Markets: ${source.countries.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (source.enabled) "Registry enabled" else "Registry disabled",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (source.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Text(
                    text = "Max results: ${source.maxItemsPerRun}",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Text(
                text = "Pricing: ${source.pricingModel}${source.maxRunCostUsd?.let { " · Max/run USD $it" } ?: ""}",
                style = MaterialTheme.typography.bodySmall
            )
            if (source.manualCostApprovalRequired) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Manual cost approval required before execution.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
