export const DEFAULT_JOB_TARGET_COUNTRIES = ["US", "GB", "DE", "FR", "NL"];

export function buildJobSearchContext(templates: any[] = []) {
  return {
    applicant_location: "Nigeria",
    default_target_countries: DEFAULT_JOB_TARGET_COUNTRIES,
    default_work_arrangements: ["remote"],
    remote_eligibility_rule: "Remote alone does not establish applicant eligibility. Prefer listings that explicitly accept applicants in Nigeria, Africa, EMEA, or worldwide; mark unclear eligibility for review rather than assuming.",
    query_templates: templates.slice(0, 12).map((row) => ({
      name: String(row.query_name ?? row.name ?? "").slice(0, 120),
      category: String(row.category ?? "").slice(0, 80),
      keywords: Array.isArray(row.keywords) ? row.keywords.slice(0, 12) : [],
      search_phrase: String(row.search_phrase ?? "").slice(0, 700),
      target_countries: Array.isArray(row.target_countries) && row.target_countries.length
        ? row.target_countries.slice(0, 12)
        : DEFAULT_JOB_TARGET_COUNTRIES,
    })),
  };
}
