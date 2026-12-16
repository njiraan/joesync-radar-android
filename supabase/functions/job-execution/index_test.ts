import { arrangement, buildInput, collectionCompletionStatus, isRemoteListing, resolveCountryRuns, shouldSettleApifyCost } from "./index.ts";

Deno.test("category-only job plans populate required free-text actor keywords", () => {
  const actor = {
    apify_actor_id: "example/glassdoor-jobs",
    max_items_per_run: 25,
    input_config: {},
    input_schema: {
      fields: {
        keywords: { type: "string", required: true },
        maxItems: { type: "integer", min: 1, max: 50 },
        titles: { type: "array" },
      },
      fieldMapping: {
        keywordsField: "keywords",
        maxItemsField: "maxItems",
      },
    },
  };
  const result = buildInput(actor, {
    job_categories: ["Virtual Assistant", "Data Entry"],
    countries: ["US"],
  });

  if (result.missing.length !== 0) {
    throw new Error("Expected no missing required fields; got: " + result.missing.join(", "));
  }
  if (result.input.keywords !== "Virtual Assistant OR Data Entry") {
    throw new Error("Expected categories to be used as the required keyword fallback.");
  }
  if (result.input.maxItems !== 25) {
    throw new Error("Expected the actor item cap to remain bounded at 25.");
  }
});

Deno.test("explicit search keywords take precedence over category fallback", () => {
  const actor = {
    apify_actor_id: "example/glassdoor-jobs",
    max_items_per_run: 25,
    input_config: {},
    input_schema: {
      fields: {
        keywords: { type: "string", required: true },
        titles: { type: "array" },
      },
      fieldMapping: { keywordsField: "keywords" },
    },
  };
  const result = buildInput(actor, {
    keywords: ["remote virtual assistant"],
    job_categories: ["Data Entry"],
  });

  if (result.input.keywords !== "remote virtual assistant") {
    throw new Error("Explicit keywords must take precedence over category fallback.");
  }
});

Deno.test("country-filtered actors are blocked when no target country is provided", () => {
  const actor = {
    apify_actor_id: "valig/indeed-jobs-scraper",
    supported_countries: ["US", "GB", "DE", "FR", "NL"],
    input_schema: { fieldMapping: { countriesField: "country" } },
  };
  const plan = resolveCountryRuns(actor, []);
  if (!plan.countryFilter || !plan.missingTargetCountries || plan.countries.length !== 0) {
    throw new Error("Country-filtered actor must not fall back to its actor default country.");
  }
});

Deno.test("country-filtered actors only receive supported target countries", () => {
  const actor = {
    apify_actor_id: "valig/indeed-jobs-scraper",
    supported_countries: ["US", "GB", "DE", "FR", "NL"],
    input_schema: { fieldMapping: { countriesField: "country" } },
  };
  const plan = resolveCountryRuns(actor, ["US", "NG", "GB"]);
  if (plan.countries.join(",") !== "US,GB") throw new Error("Unsupported target countries must be excluded.");
  if (plan.unsupportedTargetCountries) throw new Error("Supported subset should remain runnable.");
});

Deno.test("Nigeria eligibility actor is not incorrectly treated as target-country filtered", () => {
  const actor = {
    apify_actor_id: "panix/remote-jobs-scraper",
    supported_countries: ["NG"],
    input_schema: { fieldMapping: { countriesField: "applyFrom" } },
  };
  const plan = resolveCountryRuns(actor, []);
  if (plan.countryFilter || plan.countries.length) throw new Error("PANIX uses Nigeria applicant eligibility, not target-country runs.");
});

Deno.test("remote-only discovery accepts explicit remote work", () => {
  if (!isRemoteListing({ isRemote: true })) throw new Error("Explicit remote flag should be accepted.");
  if (!isRemoteListing({ workArrangement: "Fully Remote" })) throw new Error("Explicit remote arrangement should be accepted.");
});

Deno.test("remote-only discovery recognizes remote location labels", () => {
  if (arrangement({ location: "Remote, United States" }) !== "remote") {
    throw new Error("Remote location labels should be recognized.");
  }
});

Deno.test("remote-only discovery rejects hybrid, onsite, and unknown arrangements", () => {
  for (const item of [
    { workArrangement: "Hybrid remote" },
    { workArrangement: "On-site" },
    { location: "New York, NY" },
    {},
  ]) {
    if (isRemoteListing(item)) throw new Error("Non-remote or ambiguous listing must not be saved.");
  }
});

Deno.test("Glassdoor, Indeed, and LinkedIn inputs enforce explicit remote-only filters", () => {
  const glassdoor = buildInput({
    apify_actor_id: "valig/glassdoor-jobs-scraper",
    input_config: {},
    input_schema: { fields: { location: { type: "string" }, remoteWorkType: { type: "boolean" } } },
  }, { countries: ["US"] }, "US");
  if (glassdoor.input.location !== "Remote, United States" || glassdoor.input.remoteWorkType !== true) {
    throw new Error("Glassdoor must scope a remote-only search to the requested country.");
  }

  const indeed = buildInput({
    apify_actor_id: "valig/indeed-jobs-scraper",
    input_config: { location: "United States" },
    input_schema: { fields: { location: { type: "string" } } },
  }, { countries: ["US"] }, "US");
  if (indeed.input.location !== "Remote") throw new Error("Indeed must use its explicit Remote location filter.");

  const linkedIn = buildInput({
    apify_actor_id: "bebity/linkedin-jobs-scraper",
    input_config: {},
    input_schema: { fields: { workTypes: { type: "string_array" } } },
  }, { countries: ["US"] }, "US");
  if (!Array.isArray(linkedIn.input.workTypes) || linkedIn.input.workTypes.join(",") !== "Remote") {
    throw new Error("LinkedIn must explicitly request remote work types.");
  }
});

Deno.test("Glassdoor country runs scope the remote location by country", () => {
  const actor = {
    apify_actor_id: "valig/glassdoor-jobs-scraper",
    supported_countries: ["US", "GB", "DE", "FR", "NL"],
    input_config: { location: "Remote" },
    input_schema: {
      countryFormat: "country_name",
      fields: { location: { type: "string" } },
      fieldMapping: {},
    },
  };
  const countryPlan = resolveCountryRuns(actor, ["US", "GB"]);
  if (!countryPlan.countryFilter || countryPlan.countries.join(",") !== "US,GB") {
    throw new Error("Glassdoor should create one bounded run per supported target country.");
  }
  const usInput = buildInput(actor, { keywords: ["virtual assistant"], countries: ["US"] }, "US");
  const gbInput = buildInput(actor, { keywords: ["virtual assistant"], countries: ["GB"] }, "GB");
  if (usInput.input.location !== "Remote, United States" || gbInput.input.location !== "Remote, United Kingdom") {
    throw new Error("Glassdoor location input should include the requested country.");
  }
});

Deno.test("Indeed and LinkedIn preserve their actor-specific country formats", () => {
  const indeed = buildInput({
    apify_actor_id: "valig/indeed-jobs-scraper",
    input_config: {},
    input_schema: {
      countryFormat: "iso2",
      fields: { country: { type: "string" } },
      fieldMapping: { countriesField: "country" },
    },
  }, { keywords: ["remote support"], countries: ["GB"] }, "GB");
  if (indeed.input.country !== "uk") throw new Error("Indeed expects its lowercase UK country enum.");

  const linkedIn = buildInput({
    apify_actor_id: "bebity/linkedin-jobs-scraper",
    input_config: {},
    input_schema: {
      countryFormat: "country_name",
      fields: { locations: { type: "string_array" } },
      fieldMapping: { countriesField: "locations" },
    },
  }, { keywords: ["backend developer"], countries: ["US"] }, "US");
  if (!Array.isArray(linkedIn.input.locations) || linkedIn.input.locations[0] !== "United States") {
    throw new Error("LinkedIn should receive a country-name location array.");
  }
});


Deno.test("execution source inputs enforce excluded categories and keyword phrases", () => {
  const actor = {
    apify_actor_id: "example/remote-jobs",
    input_config: {},
    input_schema: {
      fields: { keywords: { type: "string", required: true } },
      fieldMapping: { keywordsField: "keywords" },
    },
  };
  const result = buildInput(actor, {
    keywords: ["remote virtual assistant", "commission-only sales roles", "data entry"],
    job_categories: ["Virtual Assistant", "Commission-only sales"],
    excluded_categories: ["commission-only sales"],
  });
  if (result.input.keywords !== "remote virtual assistant OR data entry") {
    throw new Error("Execution must not pass excluded phrases into actor keyword input.");
  }
});


Deno.test("uncommon engineering and CAD careers pass through without a category allowlist", () => {
  const actor = {
    apify_actor_id: "example/global-remote-jobs",
    input_config: {},
    input_schema: {
      fields: {
        keywords: { type: "string", required: true },
        titles: { type: "array" },
      },
      fieldMapping: { keywordsField: "keywords" },
    },
  };
  const plan = {
    job_categories: ["Instrumentation & Control Engineer", "CAD Designer (SolidWorks)"],
    keywords: ["PLC/SCADA", "SolidWorks", "AutoCAD Electrical"],
  };
  const result = buildInput(actor, plan);

  if (result.missing.length) throw new Error("User-specified engineering careers should satisfy required actor inputs.");
  if (result.input.keywords !== "PLC/SCADA OR SolidWorks OR AutoCAD Electrical") {
    throw new Error("Technical keywords must be preserved exactly for discovery.");
  }
  if (!Array.isArray(result.input.titles) ||
      result.input.titles.join("|") !== "Instrumentation & Control Engineer|CAD Designer (SolidWorks)") {
    throw new Error("Uncommon job titles must be passed to actor title fields without rewriting.");
  }
});

Deno.test("arbitrary user career categories become search terms when no explicit keywords exist", () => {
  const actor = {
    apify_actor_id: "example/remote-jobs",
    input_config: {},
    input_schema: {
      fields: { keywords: { type: "string", required: true } },
      fieldMapping: { keywordsField: "keywords" },
    },
  };
  const categories = ["Renewable Energy Technician", "Medical Records Specialist", "Supply Chain Analyst"];
  const result = buildInput(actor, { job_categories: categories });

  if (result.input.keywords !== categories.join(" OR ")) {
    throw new Error("The execution layer must use arbitrary user-provided career categories as keyword fallback.");
  }
  if (result.missing.length) throw new Error("Category-only search plans must remain executable when actor keywords are required.");
});


Deno.test("dataset collection remains retryable when listing persistence fails", () => {
  if (collectionCompletionStatus(false) !== "succeeded") {
    throw new Error("A run must remain succeeded and retryable when listing persistence fails.");
  }
});

Deno.test("dataset collection is complete after successful listing persistence", () => {
  if (collectionCompletionStatus(true) !== "collected") {
    throw new Error("A run should be marked collected only after persistence succeeds.");
  }
});


Deno.test("Apify cost is not settled while a run is still active", () => {
  if (shouldSettleApifyCost("RUNNING", "2026-12-15T10:00:00.000Z", Date.parse("2026-12-15T10:01:00.000Z"))) {
    throw new Error("Active runs must not settle a provisional cost.");
  }
});

Deno.test("Apify cost waits for a second terminal observation after ten seconds", () => {
  const observed = "2026-12-15T10:00:00.000Z";
  if (shouldSettleApifyCost("SUCCEEDED", null, Date.parse("2026-12-15T10:01:00.000Z"))) {
    throw new Error("A first terminal observation is required.");
  }
  if (shouldSettleApifyCost("SUCCEEDED", observed, Date.parse("2026-12-15T10:00:09.999Z"))) {
    throw new Error("Preliminary terminal cost must not be settled before ten seconds.");
  }
  if (!shouldSettleApifyCost("SUCCEEDED", observed, Date.parse("2026-12-15T10:00:10.000Z"))) {
    throw new Error("Stable terminal cost should be eligible after ten seconds.");
  }
});

Deno.test("failed Apify runs also require stable terminal cost settlement", () => {
  if (!shouldSettleApifyCost("FAILED", "2026-12-15T10:00:00.000Z", Date.parse("2026-12-15T10:00:10.000Z"))) {
    throw new Error("Failed runs can still incur costs and must settle their final usage.");
  }
  if (shouldSettleApifyCost("TIMING-OUT", "2026-12-15T10:00:00.000Z", Date.parse("2026-12-15T10:01:00.000Z"))) {
    throw new Error("TIMING-OUT is transitional, not terminal.");
  }
});
