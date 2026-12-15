package com.joesync.radar.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CandidateProfileValidatorTest {
    @Test
    fun acceptsValidProfileAndExplicitPreferences() {
        val snapshot = ProfileSnapshot(
            profile = CandidateProfile(
                experienceLevel = "junior",
                yearsExperience = "2.5",
                salaryMin = "20000",
                salaryMax = "35000",
                salaryCurrency = "NGN"
            ),
            explicit = JobPreferences(
                experienceLevel = "entry_level",
                salaryMin = "15000",
                salaryMax = "30000",
                salaryCurrency = "USD"
            )
        )

        assertNull(CandidateProfileValidator.validate(snapshot))
    }

    @Test
    fun rejectsNonNumericAndNegativeSalaryValues() {
        val invalidValues = listOf("abc", "-1", "NaN", "Infinity")
        invalidValues.forEach { value ->
            val snapshot = ProfileSnapshot(
                profile = CandidateProfile(salaryMin = value)
            )
            assertEquals(
                "Enter valid non-negative profile salary values.",
                CandidateProfileValidator.validate(snapshot)
            )
        }
    }

    @Test
    fun rejectsMaximumSalaryBelowMinimum() {
        val snapshot = ProfileSnapshot(
            explicit = JobPreferences(salaryMin = "50000", salaryMax = "40000")
        )

        assertEquals(
            "Preferred maximum salary must be at least the minimum.",
            CandidateProfileValidator.validate(snapshot)
        )
    }

    @Test
    fun rejectsInvalidYearsOfExperience() {
        listOf("-0.5", "NaN", "many").forEach { value ->
            val snapshot = ProfileSnapshot(
                profile = CandidateProfile(yearsExperience = value)
            )
            assertEquals(
                "Years of experience must be a non-negative number.",
                CandidateProfileValidator.validate(snapshot)
            )
        }
    }

    @Test
    fun rejectsUnsupportedExperienceLevels() {
        val snapshot = ProfileSnapshot(
            profile = CandidateProfile(experienceLevel = "expert")
        )

        assertEquals(
            "Choose a supported experience level.",
            CandidateProfileValidator.validate(snapshot)
        )
    }

    @Test
    fun rejectsMalformedCurrencyCodes() {
        listOf("US", "123", "USDD", "U\$D").forEach { value ->
            val snapshot = ProfileSnapshot(
                explicit = JobPreferences(salaryCurrency = value)
            )
            assertEquals(
                "Use a three-letter currency code, such as USD or NGN.",
                CandidateProfileValidator.validate(snapshot)
            )
        }
    }

    @Test
    fun blankOptionalNumericFieldsAreAllowed() {
        assertNull(CandidateProfileValidator.validate(ProfileSnapshot()))
    }
}
