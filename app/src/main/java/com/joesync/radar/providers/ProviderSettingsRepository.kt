package com.joesync.radar.providers

import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.functions.invoke
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject
import com.joesync.radar.data.remote.SupabaseClientProvider

data class ProviderCredential(
    val providerId: String,
    val displayName: String,
    val model: String?,
    val enabled: Boolean,
    val freeTierConfirmed: Boolean,
    val hasKey: Boolean,
    val updatedAt: String?
)

data class ProviderOption(val providerId: String, val displayName: String)

data class ProviderSettingsSnapshot(
    val providers: List<ProviderCredential>,
    val supportedProviders: List<ProviderOption>
)

class ProviderSettingsRepository {
    private val client get() = SupabaseClientProvider.client

    suspend fun load(): ProviderSettingsSnapshot {
        val response = client.functions.invoke(
            function = "provider-credentials",
            body = buildJsonObject { put("action", "list") }
        )
        return parseSnapshot(response.bodyAsText())
    }

    suspend fun test(providerId: String, apiKey: String): String {
        val response = client.functions.invoke(
            function = "provider-credentials",
            body = buildJsonObject {
                put("action", "test")
                put("provider_id", providerId)
                put("api_key", apiKey)
            }
        )
        val payload = JSONObject(response.bodyAsText())
        if (!payload.optBoolean("valid")) throw ProviderSettingsException(payload.optString("error", "Provider key validation failed."))
        return payload.optString("message", "Provider key accepted. No inference was run.")
    }

    suspend fun save(providerId: String, apiKey: String, displayName: String): String {
        val response = client.functions.invoke(
            function = "provider-credentials",
            body = buildJsonObject {
                put("action", "save")
                put("provider_id", providerId)
                put("api_key", apiKey)
                put("display_name", displayName)
            }
        )
        val payload = JSONObject(response.bodyAsText())
        if (!payload.optBoolean("saved")) throw ProviderSettingsException(payload.optString("error", "Could not save provider key."))
        return payload.optString("message", "Provider settings saved.")
    }

    suspend fun disable(providerId: String) {
        val response = client.functions.invoke(
            function = "provider-credentials",
            body = buildJsonObject {
                put("action", "disable")
                put("provider_id", providerId)
            }
        )
        val payload = JSONObject(response.bodyAsText())
        if (payload.optBoolean("enabled", true)) throw ProviderSettingsException(payload.optString("error", "Could not disable provider."))
    }

    private fun parseSnapshot(raw: String): ProviderSettingsSnapshot {
        val root = JSONObject(raw)
        root.optJSONObject("error")?.let { throw ProviderSettingsException(it.optString("message", "Could not load providers.")) }
        val providers = root.optJSONArray("providers").toCredentialList()
        val options = root.optJSONArray("supported_providers").toOptionList()
        return ProviderSettingsSnapshot(providers, options)
    }

    private fun JSONArray?.toCredentialList(): List<ProviderCredential> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            val item = optJSONObject(index) ?: return@mapNotNull null
            ProviderCredential(
                providerId = item.optString("provider_id"),
                displayName = item.optString("display_name"),
                model = item.optString("model").takeIf { it.isNotBlank() },
                enabled = item.optBoolean("enabled"),
                freeTierConfirmed = item.optBoolean("free_tier_confirmed"),
                hasKey = item.optBoolean("has_key"),
                updatedAt = item.optString("updated_at").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }

    private fun JSONArray?.toOptionList(): List<ProviderOption> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            val item = optJSONObject(index) ?: return@mapNotNull null
            ProviderOption(item.optString("provider_id"), item.optString("display_name"))
        }
    }
}

class ProviderSettingsException(message: String) : Exception(message)
