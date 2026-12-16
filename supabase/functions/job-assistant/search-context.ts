export const DEFAULT_JOB_TARGET_COUNTRIES = ["US", "GB", "DE", "FR", "NL"];

type Row = Record<string, unknown>;

function record(value: unknown): Row {
  return value && typeof value === "object" && !Array.isArray(value) ? value as Row : {};
}

function boundedText(value: unknown, max = 500): string {
  return typeof value === "string" || typeof value === "number"
    ? String(value).trim().slice(0, max)
    : "";
}

function boundedList(value: unknown, maxItems = 20): string[] {
  if (!Array.isArray(value)) return [];
  return value
    .filter((item): item is string => typeof item === "string")
    .map((item) => item.trim().slice(0, 120))
    .filter(Boolean)
    .slice(0, maxItems);
}

export function buildJobSearchContext(templates: Row[] = []) {
  return {
    applicant_location: "Nigeria",
    default_target_countries: DEFAULT_JOB_TARGET_COUNTRIES,
    default_work_arrangements: ["remote"],
    remote_eligibility_rule: "Remote alone does not establish applicant eligibility. Prefer listings that explicitly accept applicants in Nigeria, Africa, EMEA, or worldwide; mark unclear eligibility for review rather than assuming.",
    query_templates: templates.slice(0, 12).map((row) => ({
      name: boundedText(row.query_name ?? row.name, 120),
      category: boundedText(row.category, 80),
      keywords: boundedList(row.keywords, 12),
      search_phrase: boundedText(row.search_phrase, 700),
      target_countries: boundedList(row.target_countries, 12).length
        ? boundedList(row.target_countries, 12)
        : DEFAULT_JOB_TARGET_COUNTRIES,
    })),
  };
}

/**
 * Produces a bounded, stable profile payload for the assistant prompt.
 * Explicit preferences are resolved independently from learned preferences:
 * the JSON preference document wins, with structured columns as a fallback.
 */
export function buildCandidateJobContext(
  candidateInput: unknown = {},
  intelligenceInput: unknown = {},
  templates: Row[] = [],
) {
  const candidateRow = record(candidateInput);
  const intelligence = record(intelligenceInput);
  const explicitDocument = record(intelligence.explicit_preferences);
  const explicitValue = (camelKey: string, columnKey: string) =>
    explicitDocument[camelKey] ?? intelligence[columnKey];

  const explicitPreferences = {
    preferredCategories: boundedList(explicitValue("preferredCategories", "preferred_categories")),
    excludedCategories: boundedList(explicitValue("excludedCategories", "excluded_categories")),
    preferredCountries: boundedList(explicitValue("preferredCountries", "preferred_countries")),
    workArrangements: boundedList(explicitValue("workArrangements", "preferred_work_arrangements")),
    salaryMin: boundedText(explicitValue("salaryMin", "salary_min"), 40),
    salaryMax: boundedText(explicitValue("salaryMax", "salary_max"), 40),
    salaryCurrency: boundedText(explicitValue("salaryCurrency", "salary_currency"), 3).toUpperCase(),
    experienceLevel: boundedText(explicitValue("experienceLevel", "preferred_experience_level"), 40) || "unspecified",
  };

  const learnedRow = record(intelligence.learned_preferences);
  const learnedPreferences = Object.fromEntries(
    Object.entries(learnedRow)
      .slice(0, 20)
      .filter(([, value]) => ["string", "number", "boolean"].includes(typeof value))
      .map(([key, value]) => [key.slice(0, 80), boundedText(value, 300)]),
  );

  return {
    candidate: {
      full_name: boundedText(candidateRow.full_name, 160),
      headline: boundedText(candidateRow.headline, 240),
      professional_summary: boundedText(candidateRow.professional_summary, 1600),
      location: boundedText(candidateRow.location, 160),
      skills: boundedList(candidateRow.skills, 40),
      experience_level: boundedText(candidateRow.experience_level, 40),
      years_experience: boundedText(candidateRow.years_experience, 20),
      availability: boundedText(candidateRow.availability, 160),
    },
    explicit_preferences: explicitPreferences,
    learned_preferences: learnedPreferences,
    job_preferences: explicitPreferences,
    job_search_context: buildJobSearchContext(templates),
  };
}


function stringList(value: unknown): string[] {
  return Array.isArray(value)
    ? value.filter((item): item is string => typeof item === "string").map((item) => item.trim()).filter(Boolean)
    : [];
}

function normalizedKey(value: string): string {
  return value.toLocaleLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
}

/**
 * Apply explicit profile defaults and hard exclusions after model generation.
 * Model-supplied values remain intact when the user has supplied a concrete
 * instruction in the current turn; this layer fills omissions and enforces
 * saved exclusions independently of model compliance.
 */
export function normalizeJobSearchPlan(
  planInput: unknown,
  profile: ReturnType<typeof buildCandidateJobContext>,
  currentRequest = "",
) {
  const plan = record(planInput);
  const preferences = profile.explicit_preferences;
  const categories = stringList(plan.job_categories);
  const excluded = preferences.excludedCategories;
  const excludedKeys = new Set(excluded.map(normalizedKey));
  const allowedCategories = categories.filter((category) => !excludedKeys.has(normalizedKey(category)));
  const preferredCategories = preferences.preferredCategories.filter((category) => !excludedKeys.has(normalizedKey(category)));
  const constraints = stringList(plan.additional_constraints);
  for (const category of excluded) {
    const note = "Exclude " + category + " roles.";
    if (!constraints.some((item) => normalizedKey(item) === normalizedKey(note))) constraints.push(note);
  }

  const countries = stringList(plan.countries);
  const arrangements = stringList(plan.work_arrangements);
  const normalizedRequest = normalizedKey(currentRequest);
  const requestNamesCountry = (code: string) => {
    const name = new Intl.DisplayNames(["en"], { type: "region" }).of(code.toUpperCase()) ?? code;
    const aliases: Record<string, string[]> = {
      US: ["usa", "america", "united states"],
      GB: ["uk", "britain", "united kingdom"],
      NL: ["holland", "netherlands"],
    };
    return [name, ...(aliases[code.toUpperCase()] ?? [])]
      .some((name) => normalizedRequest.includes(normalizedKey(name)));
  };
  const requestNamesWorkArrangement = /\b(remote|hybrid|on[ -]?site|onsite|work from home|work remotely)\b/i.test(currentRequest);
  const requestedArrangement = /\bhybrid\b/i.test(currentRequest) ? ["hybrid"]
    : /\b(on[ -]?site|onsite)\b/i.test(currentRequest) ? ["onsite"]
    : /\b(remote|work from home|work remotely)\b/i.test(currentRequest) ? ["remote"] : [];
  const hasCountryPreference = preferences.preferredCountries.length > 0;
  const modelUsedGenericCountries = countries.length === DEFAULT_JOB_TARGET_COUNTRIES.length &&
    countries.every((country, index) => country.toUpperCase() === DEFAULT_JOB_TARGET_COUNTRIES[index]);
  const explicitlyRequestedPreferredCountry = preferences.preferredCountries.some(requestNamesCountry);
  const resolvedCountries = hasCountryPreference && !explicitlyRequestedPreferredCountry &&
    (!countries.length || modelUsedGenericCountries)
    ? preferences.preferredCountries
    : countries.length ? countries : DEFAULT_JOB_TARGET_COUNTRIES;
  const resolvedArrangements = requestedArrangement.length
    ? requestedArrangement
    : preferences.workArrangements.length && (!arrangements.length ||
      (arrangements.length === 1 && arrangements[0].toLowerCase() === "remote" &&
       !preferences.workArrangements.some((value) => value.toLowerCase() === "remote") &&
       !requestNamesWorkArrangement))
      ? preferences.workArrangements
      : arrangements.length ? arrangements : ["remote"];
  const salaryMin = plan.salary_min === null || plan.salary_min === undefined || plan.salary_min === ""
    ? (preferences.salaryMin ? Number(preferences.salaryMin) : null) : plan.salary_min;
  const salaryMax = plan.salary_max === null || plan.salary_max === undefined || plan.salary_max === ""
    ? (preferences.salaryMax ? Number(preferences.salaryMax) : null) : plan.salary_max;
  const modelExperience = boundedText(plan.experience_level, 40);
  const experienceLevel = !modelExperience || modelExperience === "unspecified"
    ? (preferences.experienceLevel !== "unspecified" ? preferences.experienceLevel : "")
    : modelExperience;
  const salaryCurrency = boundedText(plan.salary_currency, 3).toUpperCase() || preferences.salaryCurrency;

  return {
    ...plan,
    job_categories: allowedCategories.length ? allowedCategories : (categories.length ? [] : preferredCategories),
    excluded_categories: excluded,
    keywords: filterExcludedSearchTerms(stringList(plan.keywords), excluded).slice(0, 30),
    countries: resolvedCountries,
    work_arrangements: resolvedArrangements,
    employment_types: stringList(plan.employment_types).slice(0, 12),
    experience_level: experienceLevel,
    salary_min: salaryMin,
    salary_max: salaryMax,
    salary_currency: salaryCurrency,
    additional_constraints: constraints.slice(0, 30),
  };
}

/** Remove terms that contain a saved hard-exclusion phrase after normalization. */
export function filterExcludedSearchTerms(values: string[], excluded: string[]): string[] {
  const blocked = excluded.map(normalizedKey).filter(Boolean);
  return values.filter((value) => {
    const key = normalizedKey(value);
    const padded = " " + key + " ";
    return !blocked.some((term) => padded.includes(" " + term + " "));
  });
}
