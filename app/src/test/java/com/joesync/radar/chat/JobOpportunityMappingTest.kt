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
              "id": "listing-uuid-123",\n              "workspace_id": "workspace-1",\n              "user_id": "user-1",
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
              "id": "listing-2",\n              "workspace_id": "workspace-1",\n              "user_id": "user-1",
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
}
