import { buildJobSearchContext } from "./job-search-context.ts";

Deno.test("job search context defaults to approved target markets and remote roles", () => {
  const context = buildJobSearchContext([]);
  if (context.applicant_location !== "Nigeria") throw new Error("Applicant location must remain Nigeria.");
  if (context.default_work_arrangements.join(",") !== "remote") throw new Error("Default arrangement must be remote.");
  if (context.default_target_countries.join(",") !== "US,GB,DE,FR,NL") throw new Error("Default target countries are incorrect.");
  if (!context.remote_eligibility_rule.includes("Remote alone does not establish")) throw new Error("Eligibility rule is missing.");
});

Deno.test("approved query templates are reduced to bounded search context", () => {
  const context = buildJobSearchContext([{
    query_name: "Virtual Assistant Jobs",
    category: "Job Opportunities",
    keywords: ["virtual assistant", "admin support"],
    search_phrase: "Remote roles open to Nigeria applicants",
    target_countries: ["US", "GB"],
  }]);
  if (context.query_templates.length !== 1) throw new Error("Expected one saved query template.");
  if (context.query_templates[0].keywords.length !== 2) throw new Error("Expected saved keywords to be retained.");
  if (context.query_templates[0].search_phrase !== "Remote roles open to Nigeria applicants") throw new Error("Expected saved search phrase to be retained.");
});
