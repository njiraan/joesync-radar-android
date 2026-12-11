package com.joesync.radar.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

data class WorkspaceOnboardingForm(
    val profession: String = "",
    val industry: String = "",
    val businessDescription: String = "",
    val targetAudience: String = "",
    val targetCompanySize: String = "",
    val offerings: String = "",
    val problemsToDetect: String = "",
    val buyingSignals: String = "",
    val targetCountries: String = "",
    val preferredSources: String = "",
    val targetKeywords: String = "",
    val exclusions: String = "",
    val qualificationInstructions: String = "",
    val writingTone: String = "Professional"
)

data class WorkspaceOnboardingUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val completed: Boolean = false,
    val form: WorkspaceOnboardingForm = WorkspaceOnboardingForm(),
    val error: String? = null
)

class WorkspaceOnboardingViewModel : ViewModel() {
    private val _uiState = kotlinx.coroutines.flow.MutableStateFlow(WorkspaceOnboardingUiState())
    val uiState = _uiState.asStateFlow()

    private var workspaceId: String? = null

    fun updateForm(form: WorkspaceOnboardingForm) {
        _uiState.value = _uiState.value.copy(form = form, error = null)
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val profile = withContext(Dispatchers.IO) {
                    // Keep first-time and returning accounts on the same secure provisioning path.
                    SupabaseClientProvider.client.functions.invoke("clerk-account-bootstrap")

                    val memberships = SupabaseClientProvider.client
                        .from("workspace_members")
                        .select()
                        .decodeList<JsonObject>()

                    val id = memberships.firstOrNull()
                        ?.get("workspace_id")?.jsonPrimitive?.contentOrNull
                        ?: throw IllegalStateException("No workspace is linked to this account.")

                    val rows = SupabaseClientProvider.client
                        .from("workspace_intelligence_profiles")
                        .select {
                            filter { eq("workspace_id", id) }
                        }
                        .decodeList<JsonObject>()

                    workspaceId = id
                    rows.firstOrNull()
                        ?: throw IllegalStateException("Your workspace profile could not be loaded. Refresh and try again.")
                }

                val completedAt = profile["onboarding_completed_at"]
                    ?.jsonPrimitive?.contentOrNull

                _uiState.value = WorkspaceOnboardingUiState(
                    isLoading = false,
                    completed = !completedAt.isNullOrBlank(),
                    form = profile.toForm()
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = error.message?.take(220)
                        ?: "Unable to load workspace setup. Check your connection and retry."
                )
            }
        }
    }

    fun save() {
        val form = _uiState.value.form
        val validationError = validate(form)
        if (validationError != null) {
            _uiState.value = _uiState.value.copy(error = validationError)
            return
        }

        val id = workspaceId
        if (id.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(
                error = "Your workspace is not ready yet. Please reload setup."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null)
            try {
                withContext(Dispatchers.IO) {
                    val now = java.time.Instant.now().toString()
                    SupabaseClientProvider.client
                        .from("workspace_intelligence_profiles")
                        .update({
                            set("profession", form.profession.trim())
                            set("industry", form.industry.trim())
                            set("business_description", form.businessDescription.trim())
                            set("target_audience", form.targetAudience.trim())
                            set("target_company_size", form.targetCompanySize.trim())
                            set("offerings", form.offerings.toEntries())
                            set("problems_to_detect", form.problemsToDetect.toEntries())
                            set("buying_signals", form.buyingSignals.toEntries())
                            set("target_locations", form.targetCountries.toEntries())
                            set("preferred_sources", form.preferredSources.toEntries())
                            set("target_keywords", form.targetKeywords.toEntries())
                            set("exclusions", form.exclusions.toEntries())
                            set("qualification_instructions", form.qualificationInstructions.trim())
                            set("writing_tone", form.writingTone.trim().ifBlank { "Professional" })
                            set("onboarding_completed_at", now)
                            set("updated_at", now)
                        }) {
                            filter { eq("workspace_id", id) }
                        }

                    val saved = SupabaseClientProvider.client
                        .from("workspace_intelligence_profiles")
                        .select {
                            filter { eq("workspace_id", id) }
                        }
                        .decodeList<JsonObject>()
                        .firstOrNull()
                        ?: throw IllegalStateException("We could not verify your saved workspace profile.")

                    if (saved["onboarding_completed_at"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) {
                        throw IllegalStateException("Your workspace setup was not confirmed as saved. Please try again.")
                    }
                }

                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    completed = true,
                    error = null
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = error.message?.take(220)
                        ?: "Unable to save your workspace setup. Please try again."
                )
            }
        }
    }

    private fun validate(form: WorkspaceOnboardingForm): String? = when {
        form.profession.isBlank() -> "Enter your role or profession."
        form.industry.isBlank() -> "Enter the industry you want Radar to focus on."
        form.businessDescription.isBlank() -> "Describe your company, role or investment thesis."
        form.targetAudience.isBlank() -> "Describe the businesses or people you want to find."
        form.problemsToDetect.toEntries().isEmpty() -> "Add at least one business problem Radar should detect."
        form.buyingSignals.toEntries().isEmpty() -> "Add at least one buying signal."
        form.targetCountries.toEntries().isEmpty() -> "Add at least one target country."
        else -> null
    }

    private fun String.toEntries(): List<String> =
        split(",", "\n", ";").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun JsonObject.toForm() = WorkspaceOnboardingForm(
        profession = stringValue("profession"),
        industry = stringValue("industry"),
        businessDescription = stringValue("business_description"),
        targetAudience = stringValue("target_audience"),
        targetCompanySize = stringValue("target_company_size"),
        offerings = listValue("offerings"),
        problemsToDetect = listValue("problems_to_detect"),
        buyingSignals = listValue("buying_signals"),
        targetCountries = listValue("target_locations"),
        preferredSources = listValue("preferred_sources"),
        targetKeywords = listValue("target_keywords"),
        exclusions = listValue("exclusions"),
        qualificationInstructions = stringValue("qualification_instructions"),
        writingTone = stringValue("writing_tone").ifBlank { "Professional" }
    )

    private fun JsonObject.stringValue(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun JsonObject.listValue(key: String): String =
        (this[key] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?.joinToString(", ")
            .orEmpty()
}
