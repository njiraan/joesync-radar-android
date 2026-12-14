import { assessLocationEligibility } from "./location-eligibility.ts";

Deno.test("worldwide remote listing accepts a candidate in Nigeria", () => {
  const result = assessLocationEligibility("Lagos, Nigeria", {
    title: "Remote Customer Support Associate",
    description: "We are open to applicants worldwide. Work from anywhere.",
    work_arrangement: "remote",
  });
  if (result.status !== "eligible") throw new Error("Worldwide listing should be eligible.");
});

Deno.test("Africa or EMEA eligibility includes Nigeria", () => {
  const africa = assessLocationEligibility("Nigeria", {
    description: "Remote role. Open to candidates in Africa.",
  });
  const emea = assessLocationEligibility("Nigeria", {
    description: "Applicants based in EMEA are welcome.",
  });
  if (africa.status !== "eligible" || emea.status !== "eligible") {
    throw new Error("Explicit Africa/EMEA eligibility should include Nigeria.");
  }
});

Deno.test("a generic remote label does not imply worldwide eligibility", () => {
  const result = assessLocationEligibility("Nigeria", {
    title: "Remote Virtual Assistant",
    location: "Remote",
    work_arrangement: "remote",
    description: "Flexible remote position. Competitive salary.",
  });
  if (result.status !== "unclear") throw new Error("Generic remote listing must remain unclear.");
});

Deno.test("explicit US-only restriction excludes a candidate in Nigeria", () => {
  const result = assessLocationEligibility("Nigeria", {
    title: "Remote Operations Assistant — US only",
    description: "Applicants must be based in the United States.",
    work_arrangement: "remote",
  });
  if (result.status !== "ineligible") throw new Error("US-only restriction should exclude Nigeria.");
});

Deno.test("explicit Nigeria applicant eligibility is accepted", () => {
  const result = assessLocationEligibility("Lagos, Nigeria", {
    description: "We welcome candidates based in Nigeria for this remote role.",
  });
  if (result.status !== "eligible") throw new Error("Explicit Nigeria eligibility should be accepted.");
});

Deno.test("missing candidate country remains unclear", () => {
  const result = assessLocationEligibility("", {
    description: "Remote role open worldwide.",
  });
  if (result.status !== "unclear") throw new Error("Missing candidate country should remain unclear.");
});

Deno.test("work authorization language alone does not invent an eligibility decision", () => {
  const result = assessLocationEligibility("Nigeria", {
    description: "Applicants must be authorized to work in the United States.",
  });
  if (result.status !== "unclear") throw new Error("Authorization-only language needs human review.");
});
