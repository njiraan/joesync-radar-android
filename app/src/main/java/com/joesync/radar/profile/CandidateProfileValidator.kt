package com.joesync.radar.profile

/**
 * Pure validation for candidate details and explicit job preferences.
 * Kept independent from Android and Supabase so every rule is unit-testable.
 */
object CandidateProfileValidator {
    private val experienceLevels = setOf(
        "entry_level", "junior", "mid_level", "senior", "executive", "unspecified"
    )

    fun validate(snapshot: ProfileSnapshot): String? {
        val profile = snapshot.profile
        val preferences = snapshot.explicit
        val profileSalaryMin = parseNonNegative(profile.salaryMin)
        val profileSalaryMax = parseNonNegative(profile.salaryMax)
        val preferenceSalaryMin = parseNonNegative(preferences.salaryMin)
        val preferenceSalaryMax = parseNonNegative(preferences.salaryMax)
        val yearsExperience = parseNonNegative(profile.yearsExperience)

        return when {
            profile.salaryMin.isNotBlank() && profileSalaryMin == null ||
                profile.salaryMax.isNotBlank() && profileSalaryMax == null ->
                "Enter valid non-negative profile salary values."
            profileSalaryMin != null && profileSalaryMax != null && profileSalaryMax < profileSalaryMin ->
                "Profile maximum salary must be at least the minimum."
            preferences.salaryMin.isNotBlank() && preferenceSalaryMin == null ||
                preferences.salaryMax.isNotBlank() && preferenceSalaryMax == null ->
                "Enter valid non-negative preference salary values."
            preferenceSalaryMin != null && preferenceSalaryMax != null && preferenceSalaryMax < preferenceSalaryMin ->
                "Preferred maximum salary must be at least the minimum."
            profile.yearsExperience.isNotBlank() && yearsExperience == null ->
                "Years of experience must be a non-negative number."
            profile.experienceLevel !in experienceLevels ->
                "Choose a supported experience level."
            preferences.experienceLevel !in experienceLevels ->
                "Choose a supported preferred experience level."
            !isCurrencyCode(profile.salaryCurrency) || !isCurrencyCode(preferences.salaryCurrency) ->
                "Use a three-letter currency code, such as USD or NGN."
            else -> null
        }
    }

    private fun parseNonNegative(value: String): Double? {
        if (value.isBlank()) return null
        val parsed = value.trim().toDoubleOrNull() ?: return null
        return parsed.takeIf { it.isFinite() && it >= 0.0 }
    }

    private fun isCurrencyCode(value: String): Boolean =
        value.trim().matches(Regex("[A-Za-z]{3}"))
}
