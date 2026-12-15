export type QualificationLegitimacyStatus =
  | "likely_legitimate"
  | "needs_review"
  | "suspicious"
  | "confirmed_scam";

export type QualificationLocationStatus = "eligible" | "ineligible" | "unclear";
export type QualificationOutcome = "qualified" | "needs_review" | "not_a_match";

/**
 * Candidate fit never overrides listing risk or a failed location gate.
 * This deterministic decision is applied after the AI evidence is parsed.
 */
export function resolveQualificationOutcome(
  fitScore: number,
  legitimacy: QualificationLegitimacyStatus,
  location: QualificationLocationStatus,
): QualificationOutcome {
  if (legitimacy === "suspicious" || legitimacy === "confirmed_scam") return "needs_review";
  if (location === "ineligible") return "not_a_match";
  if (location === "unclear") return "needs_review";
  if (fitScore < 45) return "not_a_match";
  if (fitScore >= 70 && legitimacy === "likely_legitimate") return "qualified";
  return "needs_review";
}
