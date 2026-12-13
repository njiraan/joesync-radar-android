import { buildInput } from "./index.ts";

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
