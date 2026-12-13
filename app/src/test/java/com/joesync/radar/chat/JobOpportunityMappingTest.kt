package com.joesync.radar.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JobOpportunityMappingTest {
    @Test
    fun mapsPersistedListingAndPreservesDatabaseId() {
        val row = Json.parseToJsonElement(
            """
            {
              "id": "listing-uuid-123",
              "workspace_id": "workspace-1",
              "user_id": "user-1",
              "title": "Remote Operations Assistant",
              "company_name": "Example Co",
              "source_platform": "Indeed",
              "source_url": "https://example.com/job/123",
              "location": "Remote",
              "country_code": "US",
              "work_arrangement": "remote",
              "employment_type": "contract",
              "experience_level": "entry",
              "salary_min": 18,
              "salary_max": 22,
              "salary_currency": "USD",
              "description": "Support daily operations.",
              "legitimacy_status": "unassessed",
              "legitimacy_reasons": ["Source URL preserved"],
              "candidate_match_score": null,
              "match_reasons": [],
              "qualification_status": "pending"
            }
            """.trimIndent()
        ).jsonObject

        val opportunity = row.toJobOpportunityOrNull()

        assertEquals("listing-uuid-123", opportunity?.id)
        assertEquals("Remote Operations Assistant", opportunity?.title)
        assertEquals("Example Co", opportunity?.company)
        assertEquals("Indeed", opportunity?.sourcePlatform)
        assertEquals("https://example.com/job/123", opportunity?.sourceUrl)
        assertEquals("USD 18–22", opportunity?.salary)
        assertEquals("pending", opportunity?.qualificationStatus)
    }

    @Test
    fun missingOptionalFieldsRemainNullOrUnknown() {
        val row = Json.parseToJsonElement(
            """
            {
              "id": "listing-2",
              "workspace_id": "workspace-1",
              "user_id": "user-1",
              "title": "Data Entry Clerk",
              "company_name": "Example Ltd",
              "source_url": "https://example.com/job/2"
            }
            """.trimIndent()
        ).jsonObject

        val opportunity = row.toJobOpportunityOrNull()

        assertEquals("Unknown source", opportunity?.sourcePlatform)
        assertEquals("unassessed", opportunity?.legitimacyStatus)
        assertEquals("pending", opportunity?.qualificationStatus)
        assertNull(opportunity?.location)
        assertNull(opportunity?.candidateMatchScore)
        assertEquals(emptyList<String>(), opportunity?.matchReasons)
    }

    @Test
    fun rejectsRowsWithoutStableListingIdentityOrOwnershipOrRequiredFields() {
        val row = Json.parseToJsonElement(
            """{"title":"Missing identity","company_name":"Example","source_url":"https://example.com"}"""
        ).jsonObject

        assertNull(row.toJobOpportunityOrNull())
    }

    @Test
    fun savedOpportunityMappingRequiresMatchingListingAndTenantOwnership() {
        val savedRow = Json.parseToJsonElement(
            """{"id":"saved-1","workspace_id":"workspace-1","user_id":"user-1","job_listing_id":"listing-1","stage":"interview","notes":"Follow up next week","outcome_notes":""}"""
        ).jsonObject
        val listingRow = Json.parseToJsonElement(
            """{"id":"listing-1","workspace_id":"workspace-1","user_id":"user-1","title":"Operations Assistant","company_name":"Example Co","source_url":"https://example.com/job/1"}"""
        ).jsonObject

        val saved = mapSavedJobOpportunity(savedRow, listingRow)

        assertEquals("saved-1", saved?.savedJobId)
        assertEquals("interview", saved?.stage)
        assertEquals("Follow up next week", saved?.notes)
        assertEquals("listing-1", saved?.opportunity?.id)

        val foreignListing = Json.parseToJsonElement(
            """{"id":"listing-1","workspace_id":"another-workspace","user_id":"another-user","title":"Operations Assistant","company_name":"Example Co","source_url":"https://example.com/job/1"}"""
        ).jsonObject
        assertNull(mapSavedJobOpportunity(savedRow, foreignListing))
    }
}
