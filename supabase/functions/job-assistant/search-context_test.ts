import { buildCandidateJobContext, buildJobSearchContext } from "./search-context.ts";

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

Deno.test("approved job templates inherit the default target countries when unassigned", () => {
  const context = buildJobSearchContext([{ query_name: "Backend Development Jobs", target_countries: [] }]);
  const countries = context.query_templates[0]?.target_countries ?? [];
  if (countries.join(",") !== "US,GB,DE,FR,NL") {
    throw new Error("Unassigned approved templates should inherit the default target countries.");
  }
});

Deno.test("explicit template target countries override defaults", () => {
  const context = buildJobSearchContext([{ query_name: "Regional Jobs", target_countries: ["DE", "FR"] }]);
  const countries = context.query_templates[0]?.target_countries ?? [];
  if (countries.join(",") !== "DE,FR") {
    throw new Error("Explicit template countries must be preserved.");
  }
});

Deno.test("candidate profile and explicit preferences are passed as bounded assistant context", () => {
  const context = buildCandidateJobContext(
    {
      full_name: "Jonathan",
      headline: "Automation and operations assistant",
      professional_summary: "Builds reliable workflows.",
      location: "Nigeria",
      skills: ["n8n", "Data entry", "Virtual assistance"],
      years_experience: 2,
      resume_text: "This field is intentionally not part of the assistant context.",
    },
    {
      explicit_preferences: {
        preferredCategories: ["Virtual Assistant", "Data Entry"],
        preferredCountries: ["GB", "DE"],
        workArrangements: ["remote"],
        experienceLevel: "junior",
      },
      preferred_categories: ["Conflicting legacy category"],
      learned_preferences: { preferred_role: "automation assistant", confidence: 0.8 },
    },
  );

  if (context.candidate.full_name !== "Jonathan") throw new Error("Candidate identity should be included.");
  if (context.candidate.skills.join(",") !== "n8n,Data entry,Virtual assistance") throw new Error("Candidate skills should be included.");
  if (context.explicit_preferences.preferredCategories.join(",") !== "Virtual Assistant,Data Entry") {
    throw new Error("Explicit preference document must take precedence over legacy columns.");
  }
  if (context.explicit_preferences.preferredCountries.join(",") !== "GB,DE") throw new Error("Explicit countries should be preserved.");
  if (context.learned_preferences.preferred_role !== "automation assistant") throw new Error("Learned preferences should remain separately available.");
  if ("resume_text" in context.candidate) throw new Error("Full résumé text must not be copied into the assistant prompt.");
});

Deno.test("structured preference columns provide fallback when explicit JSON is absent", () => {
  const context = buildCandidateJobContext({}, {
    preferred_categories: ["Customer Support"],
    excluded_categories: ["Commission-only sales"],
    preferred_countries: ["US"],
    preferred_work_arrangements: ["remote"],
    salary_min: 25000,
    salary_currency: "usd",
    preferred_experience_level: "entry_level",
  });

  if (context.explicit_preferences.preferredCategories[0] !== "Customer Support") throw new Error("Structured category fallback failed.");
  if (context.explicit_preferences.excludedCategories[0] !== "Commission-only sales") throw new Error("Structured exclusion fallback failed.");
  if (context.explicit_preferences.salaryMin !== "25000") throw new Error("Numeric salary fallback failed.");
  if (context.explicit_preferences.salaryCurrency !== "USD") throw new Error("Currency normalization failed.");
  if (context.explicit_preferences.experienceLevel !== "entry_level") throw new Error("Experience fallback failed.");
});

Deno.test("candidate context bounds profile text, arrays and learned preference values", () => {
  const context = buildCandidateJobContext(
    { professional_summary: "x".repeat(2000), skills: Array.from({ length: 50 }, (_, i) => "skill-" + i) },
    { learned_preferences: { role: "y".repeat(400), nested: { unsafe: true } } },
  );

  if (context.candidate.professional_summary.length !== 1600) throw new Error("Candidate summary was not bounded.");
  if (context.candidate.skills.length !== 40) throw new Error("Candidate skill list was not bounded.");
  if (context.learned_preferences.role.length !== 300) throw new Error("Learned preference text was not bounded.");
  if ("nested" in context.learned_preferences) throw new Error("Non-primitive learned preference values should be omitted.");
});
