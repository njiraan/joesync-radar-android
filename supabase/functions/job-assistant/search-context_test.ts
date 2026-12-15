import { buildCandidateJobContext, buildJobSearchContext, normalizeJobSearchPlan, filterExcludedSearchTerms } from "./search-context.ts";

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


Deno.test("search plan fills missing fields from explicit profile preferences", () => {
  const profile = buildCandidateJobContext({}, {
    explicit_preferences: {
      preferredCategories: ["Virtual Assistant", "Data Entry"],
      preferredCountries: ["GB", "DE"],
      workArrangements: ["remote"],
      salaryMin: "20000",
      salaryMax: "35000",
      salaryCurrency: "GBP",
      experienceLevel: "junior",
    },
  });
  const plan = normalizeJobSearchPlan({ job_categories: [], countries: [], work_arrangements: [] }, profile);
  if (plan.job_categories.join(",") !== "Virtual Assistant,Data Entry") throw new Error("Preferred categories should fill an empty plan.");
  if (plan.countries.join(",") !== "GB,DE") throw new Error("Preferred countries should replace generic defaults.");
  if (plan.work_arrangements.join(",") !== "remote") throw new Error("Explicit work arrangements should be applied.");
  if (plan.salary_min !== 20000 || plan.salary_max !== 35000) throw new Error("Salary preferences should fill missing plan bounds.");
  if (plan.salary_currency !== "GBP" || plan.experience_level !== "junior") throw new Error("Currency and experience preferences should be applied.");
});

Deno.test("search plan enforces excluded categories even when the model returns them", () => {
  const profile = buildCandidateJobContext({}, {
    explicit_preferences: {
      preferredCategories: ["Customer Support", "Virtual Assistant"],
      excludedCategories: ["Commission-only sales", "Crypto signals"],
    },
  });
  const plan = normalizeJobSearchPlan({
    job_categories: ["Commission-only sales", "Virtual Assistant"],
    additional_constraints: ["Only remote roles"],
  }, profile);
  if (plan.job_categories.join(",") !== "Virtual Assistant") throw new Error("Excluded categories must be removed from plan categories.");
  if (plan.excluded_categories.join(",") !== "Commission-only sales,Crypto signals") throw new Error("Exclusions must be explicit in the plan.");
  if (!plan.additional_constraints.some((item) => item === "Exclude Commission-only sales roles.")) throw new Error("Exclusion should be preserved as a constraint.");
});

Deno.test("concrete model plan values are retained while exclusions remain enforced", () => {
  const profile = buildCandidateJobContext({}, {
    explicit_preferences: {
      preferredCountries: ["GB"],
      workArrangements: ["remote"],
      experienceLevel: "junior",
    },
  });
  const plan = normalizeJobSearchPlan({
    job_categories: ["Backend Development"],
    countries: ["DE"],
    work_arrangements: ["hybrid"],
    experience_level: "mid_level",
    salary_min: 50000,
    salary_currency: "EUR",
  }, profile);
  if (plan.countries.join(",") !== "DE") throw new Error("Concrete country choice from the current request should be retained.");
  if (plan.work_arrangements.join(",") !== "hybrid") throw new Error("Concrete work arrangement should be retained.");
  if (plan.experience_level !== "mid_level") throw new Error("Concrete experience level should be retained.");
  if (plan.salary_min !== 50000 || plan.salary_currency !== "EUR") throw new Error("Concrete salary choices should be retained.");
});


Deno.test("discovery terms cannot reintroduce an explicitly excluded category", () => {
  const filtered = filterExcludedSearchTerms(
    ["Virtual Assistant", "Commission-only sales", "Data Entry", "commission only sales", "Commission-only sales jobs"],
    ["Commission-only sales"],
  );
  if (filtered.join(",") !== "Virtual Assistant,Data Entry") {
    throw new Error("Exact excluded category variants should be removed from discovery terms.");
  }
});


Deno.test("saved country and work preferences replace generic model defaults", () => {
  const profile = buildCandidateJobContext({}, {
    explicit_preferences: {
      preferredCountries: ["GB", "NL"],
      workArrangements: ["hybrid"],
    },
  });
  const plan = normalizeJobSearchPlan({
    countries: ["US", "GB", "DE", "FR", "NL"],
    work_arrangements: ["remote"],
  }, profile, "Find virtual assistant jobs");
  if (plan.countries.join(",") !== "GB,NL") throw new Error("Saved countries should replace generic defaults.");
  if (plan.work_arrangements.join(",") !== "hybrid") throw new Error("Saved work arrangements should replace generic remote default.");
});

Deno.test("an explicit country or work arrangement in the current request overrides saved defaults", () => {
  const profile = buildCandidateJobContext({}, {
    explicit_preferences: {
      preferredCountries: ["GB"],
      workArrangements: ["hybrid"],
    },
  });
  const plan = normalizeJobSearchPlan({
    countries: ["DE"],
    work_arrangements: ["remote"],
  }, profile, "Find remote roles in Germany");
  if (plan.countries.join(",") !== "DE") throw new Error("Current-request country should be retained.");
  if (plan.work_arrangements.join(",") !== "remote") throw new Error("Current-request remote instruction should override saved hybrid preference.");
});


Deno.test("excluded phrases are filtered when they appear inside a longer keyword", () => {
  const filtered = filterExcludedSearchTerms(
    ["remote virtual assistant", "commission-only sales roles", "data entry support"],
    ["commission-only sales"],
  );
  if (filtered.join(",") !== "remote virtual assistant,data entry support") {
    throw new Error("An excluded phrase must be removed even when surrounded by other keyword text.");
  }
});


Deno.test("search plan preserves user-specified careers outside the default examples", () => {
  const profile = buildCandidateJobContext({}, {});
  const plan = normalizeJobSearchPlan({
    job_categories: ["Instrumentation & Control Engineer", "Renewable Energy Technician", "Medical Records Specialist"],
    keywords: ["PLC/SCADA", "SolidWorks", "AutoCAD Electrical"],
  }, profile);

  if (plan.job_categories.join("|") !==
      "Instrumentation & Control Engineer|Renewable Energy Technician|Medical Records Specialist") {
    throw new Error("The search planner must preserve user-specified careers instead of applying a fixed category allowlist.");
  }
  if (plan.keywords.join("|") !== "PLC/SCADA|SolidWorks|AutoCAD Electrical") {
    throw new Error("The search planner must preserve user-provided technical keywords.");
  }
});

Deno.test("explicit preferences outrank conflicting learned signals during search planning", () => {
  const profile = buildCandidateJobContext({}, {
    explicit_preferences: {
      preferredCategories: ["Virtual Assistant"],
      excludedCategories: ["Commission-only sales"],
      preferredCountries: ["GB"],
    },
    learned_preferences: {
      preferred_role: "Backend Developer",
      preferred_country: "US",
    },
  });
  const plan = normalizeJobSearchPlan({
    job_categories: [],
    countries: ["US", "GB", "DE", "FR", "NL"],
  }, profile);

  if (plan.job_categories.join(",") !== "Virtual Assistant") {
    throw new Error("A learned role signal must not override an explicit preferred category.");
  }
  if (plan.countries.join(",") !== "GB") {
    throw new Error("A learned country signal must not override an explicit country preference.");
  }
  if (plan.excluded_categories.join(",") !== "Commission-only sales") {
    throw new Error("Explicit exclusions must remain authoritative.");
  }
  if (profile.learned_preferences.preferred_role !== "Backend Developer") {
    throw new Error("Learned signals should remain visible as separate context.");
  }
});

Deno.test("learned signals are not silently promoted into explicit search constraints", () => {
  const profile = buildCandidateJobContext({}, {
    learned_preferences: {
      preferred_role: "Backend Developer",
      preferred_country: "US",
    },
  });
  const plan = normalizeJobSearchPlan({ job_categories: [], countries: [] }, profile);

  if (plan.job_categories.length !== 0) {
    throw new Error("A learned role must not become an explicit category without user confirmation.");
  }
  if (plan.countries.join(",") !== "US,GB,DE,FR,NL") {
    throw new Error("Learned country signals must not silently replace the approved default markets.");
  }
});

