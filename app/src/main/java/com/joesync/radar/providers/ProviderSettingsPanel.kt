package com.joesync.radar.providers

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun ProviderSettingsPanel(
    state: ProviderSettingsUiState,
    onRefresh: () -> Unit,
    onTest: (String, String) -> Unit,
    onSave: (String, String, String) -> Unit,
    onDisable: (String) -> Unit,
    onBack: () -> Unit
) {
    var selectedProvider by rememberSaveable { mutableStateOf("groq") }
    var displayName by rememberSaveable { mutableStateOf("Groq") }
    var apiKey by remember { mutableStateOf("") }
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    val selected = state.supportedProviders.firstOrNull { it.providerId == selectedProvider }

    LaunchedEffect(Unit) { onRefresh() }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            TextButton(onClick = onRefresh, enabled = !state.isLoading && !state.isWorking) { Text("Refresh") }
        }
        Text("AI provider settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Connect a provider key. JoeSync validates it without running an AI inference request. Keys are encrypted on the server and never shown again.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Add or update a provider", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isWorking
                ) {
                    Text(selected?.displayName ?: "Select provider")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    state.supportedProviders.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.displayName) },
                            onClick = {
                                selectedProvider = option.providerId
                                displayName = option.displayName
                                apiKey = ""
                                menuExpanded = false
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Display name") },
                    singleLine = true,
                    enabled = !state.isWorking
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it.take(4096) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !state.isWorking,
                    supportingText = { Text("Only used for validation and encrypted server-side storage.") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onTest(selectedProvider, apiKey) },
                        modifier = Modifier.weight(1f),
                        enabled = apiKey.length >= 12 && !state.isWorking
                    ) { Text("Test key") }
                    Button(
                        onClick = {
                            onSave(selectedProvider, apiKey, displayName)
                            apiKey = ""
                        },
                        modifier = Modifier.weight(1f),
                        enabled = apiKey.length >= 12 && displayName.trim().length >= 2 && !state.isWorking
                    ) { Text("Save key") }
                }
            }
        }

        Text("Configured providers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (state.isLoading) {
            CircularProgressIndicator()
        } else if (state.providers.isEmpty()) {
            Text("No provider keys are configured yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            state.providers.forEach { provider ->
                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(provider.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                !provider.hasKey -> "No key stored"
                                provider.enabled && provider.freeTierConfirmed -> "Enabled · verified zero-cost model"
                                else -> "Stored · disabled for AI routing"
                            },
                            color = if (provider.enabled && provider.freeTierConfirmed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        provider.model?.let { Text("Model: $it", style = MaterialTheme.typography.bodySmall) }
                        if (provider.hasKey) {
                            OutlinedButton(
                                onClick = { onDisable(provider.providerId) },
                                enabled = provider.enabled && !state.isWorking,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Disable provider") }
                        }
                    }
                }
            }
        }

        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (state.isWorking) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator()
                Text("Working securely…")
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
