import { resolveQualificationOutcome } from "./qualification-status.ts";

Deno.test("high candidate fit never clears a suspicious listing", () => {
  const outcome = resolveQualificationOutcome(99, "suspicious", "eligible");
  if (outcome !== "needs_review") {
    throw new Error("A high candidate-fit score must not make a suspicious listing qualified.");
  }
});

Deno.test("confirmed scam evidence cannot be overridden by candidate fit", () => {
  const outcome = resolveQualificationOutcome(100, "confirmed_scam", "eligible");
  if (outcome !== "needs_review") {
    throw new Error("Confirmed scam evidence must never be classified as qualified.");
  }
});

Deno.test("location ineligibility takes precedence over high candidate fit", () => {
  const outcome = resolveQualificationOutcome(98, "likely_legitimate", "ineligible");
  if (outcome !== "not_a_match") {
    throw new Error("An ineligible location must prevent qualification.");
  }
});

Deno.test("unclear location requires review even when fit and legitimacy are high", () => {
  const outcome = resolveQualificationOutcome(95, "likely_legitimate", "unclear");
  if (outcome !== "needs_review") {
    throw new Error("Unclear location must require human review.");
  }
});

Deno.test("only strong fit with likely legitimacy and eligible location qualifies", () => {
  const outcome = resolveQualificationOutcome(80, "likely_legitimate", "eligible");
  if (outcome !== "qualified") {
    throw new Error("Strong fit and legitimacy with eligible location should qualify.");
  }
});

Deno.test("weak fit does not qualify a legitimate listing", () => {
  const outcome = resolveQualificationOutcome(30, "likely_legitimate", "eligible");
  if (outcome !== "not_a_match") {
    throw new Error("Weak candidate fit should be marked not a match.");
  }
});
