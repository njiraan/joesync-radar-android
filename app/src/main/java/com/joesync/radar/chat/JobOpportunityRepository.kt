package com.joesync.radar.chat

import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * Reads and manages persisted opportunities for the active Clerk-authenticated user.
 *
 * Workspace/user identifiers are taken from the listing returned by Supabase, while
 * RLS remains the authority for every read and write. No service-role credentials
 * or privileged server calls are used by this repository.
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

    suspend fun loadSavedOpportunities(): List<SavedJobOpportunity> {
        val client = SupabaseClientProvider.client
        val savedRows = client.from("saved_jobs").select {
            order("last_activity_at", Order.DESCENDING)
            limit(100)
        }.decodeList<JsonObject>()

        return buildList {
            for (savedRow in savedRows) {
                val listingId = savedRow.stringValue("job_listing_id") ?: continue
                val listing = client.from("job_listings").select {
                    filter { eq("id", listingId) }
                    limit(1)
                }.decodeList<JsonObject>().firstOrNull() ?: continue
                mapSavedJobOpportunity(savedRow, listing)?.let(::add)
            }
        }
    }

    suspend fun save(opportunity: JobOpportunity): String {
        requireListingOwnership(opportunity)
        val client = SupabaseClientProvider.client

        val existing = client.from("saved_jobs").select {
            filter {
                eq("workspace_id", opportunity.workspaceId)
                eq("user_id", opportunity.userId)
                eq("job_listing_id", opportunity.id)
            }
            limit(1)
        }.decodeList<JsonObject>().firstOrNull()

        if (existing != null) return existing["id"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("Saved opportunity is missing its identifier.")

        client.from("saved_jobs").insert(buildJsonObject {
            put("workspace_id", opportunity.workspaceId)
            put("user_id", opportunity.userId)
            put("job_listing_id", opportunity.id)
            put("stage", "saved")
            put("last_activity_at", Instant.now().toString())
        })

        val savedId = client.from("saved_jobs").select {
            filter {
                eq("workspace_id", opportunity.workspaceId)
                eq("user_id", opportunity.userId)
                eq("job_listing_id", opportunity.id)
            }
            limit(1)
        }.decodeList<JsonObject>().firstOrNull()?.get("id")?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("Saved opportunity could not be reloaded.")

        client.from("job_feedback_events").insert(buildJsonObject {
            put("workspace_id", opportunity.workspaceId)
            put("user_id", opportunity.userId)
            put("job_listing_id", opportunity.id)
            put("event_type", "saved")
            put("reason_code", "")
            put("feedback_text", "")
            put("feedback_metadata", buildJsonObject { put("source", "android_saved_jobs") })
            put("preference_signal", 0)
        })
        return savedId
    }

    suspend fun reject(opportunity: JobOpportunity, reason: String = "") {
        requireListingOwnership(opportunity)
        SupabaseClientProvider.client.from("job_feedback_events").insert(buildJsonObject {
            put("workspace_id", opportunity.workspaceId)
            put("user_id", opportunity.userId)
            put("job_listing_id", opportunity.id)
            put("event_type", "rejected")
            put("reason_code", "user_rejected")
            put("feedback_text", reason.trim().take(1000))
            put("feedback_metadata", buildJsonObject { put("source", "android_opportunity_feed") })
            put("preference_signal", -1)
        })
    }

    suspend fun updateStage(savedJobId: String, workspaceId: String, userId: String, stage: String) {
        require(savedJobId.isNotBlank()) { "A saved job is required." }
        require(workspaceId.isNotBlank() && userId.isNotBlank()) { "Saved-job ownership is required." }
        require(isValidSavedJobStage(stage)) { "Unsupported application stage." }

        val client = SupabaseClientProvider.client
        val savedRow = client.from("saved_jobs").select {
            filter {
                eq("id", savedJobId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
            limit(1)
        }.decodeList<JsonObject>().firstOrNull()
            ?: throw IllegalArgumentException("Saved opportunity not found in this workspace.")

        val listingId = savedRow["job_listing_id"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("Saved opportunity is missing its listing reference.")
        val now = Instant.now().toString()
        client.from("saved_jobs").update({
            set("stage", stage)
            set("last_activity_at", now)
            set("updated_at", now)
            if (stage == "applied") set("applied_at", now)
            if (stage == "rejected" || stage == "closed") set("closed_at", now)
        }) {
            filter {
                eq("id", savedJobId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
        }

        val eventType = stage.takeIf {
            it in setOf("saved", "applied", "contacted", "response_received", "interview", "offer", "hired", "rejected")
        }
        if (eventType != null) {
            // The saved-job stage is the primary operation. A secondary feedback-event
            // failure must not make the UI report that the already-committed stage failed.
            runCatching {
                client.from("job_feedback_events").insert(buildJsonObject {
                    put("workspace_id", workspaceId)
                    put("user_id", userId)
                    put("saved_job_id", savedJobId)
                    put("job_listing_id", listingId)
                    put("event_type", eventType)
                    put("reason_code", "")
                    put("feedback_text", "")
                    put("feedback_metadata", buildJsonObject {
                        put("source", "android_application_pipeline")
                        put("stage", stage)
                    })
                    put("preference_signal", if (stage == "rejected") -1 else 0)
                })
            }
        }
    }

    private fun requireListingOwnership(opportunity: JobOpportunity) {
        require(opportunity.id.isNotBlank()) { "A persisted opportunity is required." }
        require(opportunity.workspaceId.isNotBlank() && opportunity.userId.isNotBlank()) {
            "The opportunity is missing its workspace ownership."
        }
    }
}

data class SavedJobOpportunity(
    val savedJobId: String,
    val stage: String,
    val notes: String,
    val outcomeNotes: String,
    val opportunity: JobOpportunity
)

internal fun mapSavedJobOpportunity(savedRow: JsonObject, listingRow: JsonObject?): SavedJobOpportunity? {
    val savedJobId = savedRow.stringValue("id")?.takeIf(String::isNotBlank) ?: return null
    val savedListingId = savedRow.stringValue("job_listing_id")?.takeIf(String::isNotBlank) ?: return null
    val savedWorkspaceId = savedRow.stringValue("workspace_id")?.takeIf(String::isNotBlank) ?: return null
    val savedUserId = savedRow.stringValue("user_id")?.takeIf(String::isNotBlank) ?: return null
    val opportunity = listingRow?.toJobOpportunityOrNull() ?: return null
    if (opportunity.id != savedListingId ||
        opportunity.workspaceId != savedWorkspaceId ||
        opportunity.userId != savedUserId
    ) return null

    return SavedJobOpportunity(
        savedJobId = savedJobId,
        stage = savedRow.stringValue("stage") ?: "saved",
        notes = savedRow.stringValue("notes") ?: "",
        outcomeNotes = savedRow.stringValue("outcome_notes") ?: "",
        opportunity = opportunity
    )
}

internal val SAVED_JOB_STAGES = setOf(
    "saved", "ready_to_apply", "applied", "contacted", "response_received",
    "interview", "offer", "hired", "rejected", "closed"
)

internal fun isValidSavedJobStage(stage: String): Boolean = stage in SAVED_JOB_STAGES

data class QualificationEvidence(
    val fitConfidence: Double?,
    val locationEligibility: String?,
    val fitSummary: String?,
    val strengths: List<String>,
    val gaps: List<String>,
    val fitReasons: List<String>,
    val legitimacyConfidence: Double?,
    val legitimacySummary: String?,
    val redFlags: List<String>,
    val positiveSignals: List<String>,
    val limitations: List<String>,
    val overallSummary: String?,
    val model: String?,
    val provider: String?
)

data class JobOpportunity(
    val id: String,
    val workspaceId: String,
    val userId: String,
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
    val qualificationStatus: String,
    val qualificationEvidence: QualificationEvidence?
)

internal fun JsonObject.toJobOpportunityOrNull(): JobOpportunity? {
    val id = stringValue("id")?.takeIf(String::isNotBlank) ?: return null
    val workspaceId = stringValue("workspace_id")?.takeIf(String::isNotBlank) ?: return null
    val userId = stringValue("user_id")?.takeIf(String::isNotBlank) ?: return null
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
        workspaceId = workspaceId,
        userId = userId,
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
        qualificationStatus = stringValue("qualification_status") ?: "pending",
        qualificationEvidence = objectValue("ai_evaluation")?.toQualificationEvidenceOrNull()
    )
}

private fun JsonObject.stringValue(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.stringList(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { item ->
        (item as? kotlinx.serialization.json.JsonPrimitive)
            ?.contentOrNull?.takeIf(String::isNotBlank)
    }.orEmpty()


private fun JsonObject.toQualificationEvidenceOrNull(): QualificationEvidence? {
    val fit = objectValue("candidate_fit")
    val legitimacy = objectValue("listing_legitimacy")
    if (fit == null && legitimacy == null) return null
    return QualificationEvidence(
        fitConfidence = fit?.doubleValue("confidence"),
        locationEligibility = fit?.stringValue("location_eligibility"),
        fitSummary = fit?.stringValue("summary"),
        strengths = fit?.stringList("strengths").orEmpty(),
        gaps = fit?.stringList("gaps").orEmpty(),
        fitReasons = fit?.stringList("reasons").orEmpty(),
        legitimacyConfidence = legitimacy?.doubleValue("confidence"),
        legitimacySummary = legitimacy?.stringValue("summary"),
        redFlags = legitimacy?.stringList("red_flags").orEmpty(),
        positiveSignals = legitimacy?.stringList("positive_signals").orEmpty(),
        limitations = legitimacy?.stringList("limitations").orEmpty()
            .ifEmpty { stringList("limitations") },
        overallSummary = stringValue("overall_summary"),
        model = stringValue("model"),
        provider = stringValue("provider")
    )
}

private fun JsonObject.objectValue(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.doubleValue(key: String): Double? =
    this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()

private fun JsonObject.stringList(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { item ->
        (item as? kotlinx.serialization.json.JsonPrimitive)
            ?.contentOrNull?.takeIf(String::isNotBlank)
    }.orEmpty()
