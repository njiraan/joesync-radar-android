package com.joesync.radar.profile

import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class CandidateProfile(
    val fullName: String = "",
    val headline: String = "",
    val summary: String = "",
    val location: String = "",
    val skills: List<String> = emptyList(),
    val experienceLevel: String = "unspecified",
    val yearsExperience: String = "",
    val preferredCategories: List<String> = emptyList(),
    val preferredCountries: List<String> = emptyList(),
    val workArrangements: List<String> = emptyList(),
    val salaryMin: String = "",
    val salaryMax: String = "",
    val salaryCurrency: String = "USD",
    val availability: String = "",
    val resumeText: String = "",
    val avatarStoragePath: String = "",
    val cvPhotoStoragePath: String = ""
)

data class JobPreferences(
    val preferredCategories: List<String> = emptyList(),
    val excludedCategories: List<String> = emptyList(),
    val preferredCountries: List<String> = emptyList(),
    val workArrangements: List<String> = emptyList(),
    val salaryMin: String = "",
    val salaryMax: String = "",
    val salaryCurrency: String = "USD",
    val experienceLevel: String = "unspecified"
)

data class ProfileSnapshot(
    val profile: CandidateProfile = CandidateProfile(),
    val explicit: JobPreferences = JobPreferences(),
    val learnedPreferences: Map<String, String> = emptyMap(),
    val lastLearnedAt: String? = null
)

class CandidateProfileRepository {
    suspend fun load(): ProfileSnapshot {
        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client
        val candidate = client.from("job_candidate_profiles").select {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
        }.decodeList<JsonObject>().firstOrNull()

        val intelligence = client.from("job_intelligence_profiles").select {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
        }.decodeList<JsonObject>().firstOrNull()

        return ProfileSnapshot(
            profile = candidate?.toCandidateProfile() ?: CandidateProfile(),
            explicit = (intelligence?.get("explicit_preferences") as? JsonObject)
                ?.toJobPreferences()
                ?: intelligence?.toJobPreferencesFromColumns()
                ?: JobPreferences(),
            learnedPreferences = intelligence?.toSafeLearnedPreferences().orEmpty(),
            lastLearnedAt = intelligence?.stringValue("last_learning_at")
        )
    }

    suspend fun save(snapshot: ProfileSnapshot) {
        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client
        val profile = snapshot.profile
        client.from("job_candidate_profiles").upsert(
            buildJsonArray {
                add(buildJsonObject {
                put("workspace_id", workspaceId)
                put("user_id", userId)
                put("full_name", profile.fullName.trim())
                put("headline", profile.headline.trim())
                put("professional_summary", profile.summary.trim())
                put("location", profile.location.trim())
                put("skills", profile.skills.toJsonArray())
                put("experience_level", profile.experienceLevel)
                put("years_experience", profile.yearsExperience.toDoubleOrNull())
                put("preferred_job_categories", snapshot.explicit.preferredCategories.toJsonArray())
                put("preferred_countries", snapshot.explicit.preferredCountries.toJsonArray())
                put("preferred_work_arrangements", snapshot.explicit.workArrangements.toJsonArray())
                put("salary_min", snapshot.explicit.salaryMin.toDoubleOrNull())
                put("salary_max", snapshot.explicit.salaryMax.toDoubleOrNull())
                put("salary_currency", snapshot.explicit.salaryCurrency.uppercase().take(3))
                put("availability", profile.availability.trim())
                put("resume_text", profile.resumeText.trim())
                if (profile.avatarStoragePath.isBlank()) put("avatar_storage_path", null as String?)
                else put("avatar_storage_path", profile.avatarStoragePath)
                if (profile.cvPhotoStoragePath.isBlank()) put("cv_photo_storage_path", null as String?)
                else put("cv_photo_storage_path", profile.cvPhotoStoragePath)
                put("updated_at", java.time.Instant.now().toString())
                })
            }
        ) {
            onConflict = "workspace_id,user_id"
        }

        val explicit = snapshot.explicit
        client.from("job_intelligence_profiles").upsert(
            buildJsonArray {
                add(buildJsonObject {
                put("workspace_id", workspaceId)
                put("user_id", userId)
                put("explicit_preferences", explicit.toJson())
                put("preferred_categories", explicit.preferredCategories.toJsonArray())
                put("excluded_categories", explicit.excludedCategories.toJsonArray())
                put("preferred_countries", explicit.preferredCountries.toJsonArray())
                put("preferred_work_arrangements", explicit.workArrangements.toJsonArray())
                put("salary_min", explicit.salaryMin.toDoubleOrNull())
                put("salary_max", explicit.salaryMax.toDoubleOrNull())
                put("salary_currency", explicit.salaryCurrency.uppercase().take(3))
                put("preferred_experience_level", explicit.experienceLevel)
                put("updated_at", java.time.Instant.now().toString())
                })
            }
        ) {
            onConflict = "workspace_id,user_id"
        }
    }

    suspend fun resetLearnedPreferences() {
        val (workspaceId, userId) = currentMembership()
        SupabaseClientProvider.client.from("job_intelligence_profiles").update({
            set("learned_preferences", buildJsonObject {})
            set("last_learning_at", null as String?)
            set("updated_at", java.time.Instant.now().toString())
        }) {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
        }
    }

    private suspend fun currentMembership(): Pair<String, String> {
        val rows = SupabaseClientProvider.client.from("workspace_members")
            .select().decodeList<JsonObject>()
        if (rows.isEmpty()) {
            throw IllegalStateException("No workspace membership is available for this account.")
        }
        if (rows.size != 1) {
            throw IllegalStateException("More than one workspace membership was returned for this individual account.")
        }
        val row = rows.single()
        val workspaceId = row.stringValue("workspace_id")
        val userId = row.stringValue("user_id")
        if (workspaceId.isBlank() || userId.isBlank()) {
            throw IllegalStateException("Your workspace membership could not be verified.")
        }
        return workspaceId to userId
    }
}

private fun JsonObject.toCandidateProfile() = CandidateProfile(
    fullName = stringValue("full_name"),
    headline = stringValue("headline"),
    summary = stringValue("professional_summary"),
    location = stringValue("location"),
    skills = listValue("skills"),
    experienceLevel = stringValue("experience_level").ifBlank { "unspecified" },
    yearsExperience = stringValue("years_experience"),
    preferredCategories = listValue("preferred_job_categories"),
    preferredCountries = listValue("preferred_countries"),
    workArrangements = listValue("preferred_work_arrangements"),
    salaryMin = stringValue("salary_min"),
    salaryMax = stringValue("salary_max"),
    salaryCurrency = stringValue("salary_currency").ifBlank { "USD" },
    availability = stringValue("availability"),
    resumeText = stringValue("resume_text"),
    avatarStoragePath = stringValue("avatar_storage_path"),
    cvPhotoStoragePath = stringValue("cv_photo_storage_path")
)

private fun JsonObject.toJobPreferences() = JobPreferences(
    preferredCategories = listValue("preferredCategories"),
    excludedCategories = listValue("excludedCategories"),
    preferredCountries = listValue("preferredCountries"),
    workArrangements = listValue("workArrangements"),
    salaryMin = stringValue("salaryMin"),
    salaryMax = stringValue("salaryMax"),
    salaryCurrency = stringValue("salaryCurrency").ifBlank { "USD" },
    experienceLevel = stringValue("experienceLevel").ifBlank { "unspecified" }
)

private fun JsonObject.toJobPreferencesFromColumns() = JobPreferences(
    preferredCategories = listValue("preferred_categories"),
    excludedCategories = listValue("excluded_categories"),
    preferredCountries = listValue("preferred_countries"),
    workArrangements = listValue("preferred_work_arrangements"),
    salaryMin = stringValue("salary_min"),
    salaryMax = stringValue("salary_max"),
    salaryCurrency = stringValue("salary_currency").ifBlank { "USD" },
    experienceLevel = stringValue("preferred_experience_level").ifBlank { "unspecified" }
)

private fun JobPreferences.toJson() = buildJsonObject {
    put("preferredCategories", preferredCategories.toJsonArray())
    put("excludedCategories", excludedCategories.toJsonArray())
    put("preferredCountries", preferredCountries.toJsonArray())
    put("workArrangements", workArrangements.toJsonArray())
    put("salaryMin", salaryMin)
    put("salaryMax", salaryMax)
    put("salaryCurrency", salaryCurrency)
    put("experienceLevel", experienceLevel)
}

private fun List<String>.toJsonArray(): JsonArray =
    buildJsonArray { this@toJsonArray.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }

private fun JsonObject.stringValue(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

private fun JsonObject.listValue(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()

private fun JsonObject.objectValue(key: String): JsonObject? = this[key] as? JsonObject


internal fun JsonObject.toSafeLearnedPreferences(): Map<String, String> =
    (this["learned_preferences"] as? JsonObject)
        ?.mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.contentOrNull?.let { key to it }
        }
        ?.toMap()
        .orEmpty()
