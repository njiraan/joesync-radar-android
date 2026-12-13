package com.joesync.radar.chat

import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads persisted opportunities for one search session.
 *
 * The active Clerk session is supplied by SupabaseClientProvider; row ownership
 * is enforced by the existing Supabase RLS policies, not by client-supplied IDs.
 */
class JobOpportunityRepository {
    suspend fun loadForSearchSession(searchSessionId: String): List<JobOpportunity> {
        require(searchSessionId.isNotBlank()) { "A search session is required." }

        return SupabaseClientProvider.client
            .from("job_listings")
            .select {
                filter { eq("search_session_id", searchSessionId) }
                order("discovered_at", Order.DESCENDING)
                limit(100)
            }
            .decodeList<JsonObject>()
            .mapNotNull(JsonObject::toJobOpportunityOrNull)
    }
}

data class JobOpportunity(
    val id: String,
    val title: String,
    val company: String,
    val sourcePlatform: String,
    val sourceUrl: String,
    val location: String?,
    val countryCode: String?,
    val workArrangement: String?,
    val employmentType: String?,
    val experienceLevel: String?,
    val salary: String?,
    val description: String?,
    val legitimacyStatus: String,
    val legitimacyReasons: List<String>,
    val candidateMatchScore: Double?,
    val matchReasons: List<String>,
    val qualificationStatus: String
)

internal fun JsonObject.toJobOpportunityOrNull(): JobOpportunity? {
    val id = stringValue("id")?.takeIf(String::isNotBlank) ?: return null
    val title = stringValue("title")?.takeIf(String::isNotBlank) ?: return null
    val company = stringValue("company_name")?.takeIf(String::isNotBlank) ?: return null
    val sourceUrl = stringValue("source_url")?.takeIf(String::isNotBlank) ?: return null

    val salaryMin = stringValue("salary_min")
    val salaryMax = stringValue("salary_max")
    val currency = stringValue("salary_currency")
    val salary = listOfNotNull(
        salaryMin?.takeIf(String::isNotBlank),
        salaryMax?.takeIf(String::isNotBlank)
    ).takeIf { it.isNotEmpty() }?.joinToString("–")
        ?.let { amount -> listOfNotNull(currency?.takeIf(String::isNotBlank), amount).joinToString(" ") }

    return JobOpportunity(
        id = id,
        title = title,
        company = company,
        sourcePlatform = stringValue("source_platform") ?: "Unknown source",
        sourceUrl = sourceUrl,
        location = stringValue("location")?.takeIf(String::isNotBlank),
        countryCode = stringValue("country_code")?.takeIf(String::isNotBlank),
        workArrangement = stringValue("work_arrangement")?.takeIf(String::isNotBlank),
        employmentType = stringValue("employment_type")?.takeIf(String::isNotBlank),
        experienceLevel = stringValue("experience_level")?.takeIf(String::isNotBlank),
        salary = salary,
        description = stringValue("description")?.takeIf(String::isNotBlank),
        legitimacyStatus = stringValue("legitimacy_status") ?: "unassessed",
        legitimacyReasons = stringList("legitimacy_reasons"),
        candidateMatchScore = stringValue("candidate_match_score")?.toDoubleOrNull(),
        matchReasons = stringList("match_reasons"),
        qualificationStatus = stringValue("qualification_status") ?: "pending"
    )
}

private fun JsonObject.stringValue(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.stringList(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { item ->
        (item as? kotlinx.serialization.json.JsonPrimitive)
            ?.contentOrNull?.takeIf(String::isNotBlank)
    }.orEmpty()
