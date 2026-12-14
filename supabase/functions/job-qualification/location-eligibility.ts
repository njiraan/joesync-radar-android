export type LocationEligibility = "eligible" | "ineligible" | "unclear";

type ListingLocationEvidence = {
  location?: unknown;
  description?: unknown;
  title?: unknown;
  work_arrangement?: unknown;
};

type LocationAssessment = {
  status: LocationEligibility;
  reason: string;
};

const COUNTRY_ALIASES: Record<string, string[]> = {
  nigeria: ["nigeria"],
  ghana: ["ghana"],
  kenya: ["kenya"],
  "south africa": ["south africa"],
  "united states": ["united states", "usa", "u.s.", "us"],
  "united kingdom": ["united kingdom", "uk", "u.k.", "britain"],
  germany: ["germany"],
  france: ["france"],
  netherlands: ["netherlands", "the netherlands", "holland"],
  canada: ["canada"],
  australia: ["australia"],
};

function normalized(value: unknown): string {
  return typeof value === "string" ? value.toLowerCase().replace(/[^a-z0-9]+/g, " ").trim() : "";
}

function hasPhrase(text: string, phrase: string): boolean {
  const escaped = phrase.replace(/[.*+?^${}()|[\]\\]/g, "\\$&").replace(/\\ /g, "\\s+");
  return new RegExp("(^|\\s)" + escaped + "($|\\s)", "i").test(text);
}

function candidateCountry(candidateLocation: string): string | null {
  const location = normalized(candidateLocation);
  for (const [country, aliases] of Object.entries(COUNTRY_ALIASES)) {
    if (aliases.some((alias) => hasPhrase(location, normalized(alias)))) return country;
  }
  return null;
}

/**
 * Conservative location gate. A generic "remote" label is never evidence
 * that an applicant may work from their country.
 */
export function assessLocationEligibility(
  candidateLocation: unknown,
  listing: ListingLocationEvidence,
): LocationAssessment {
  const country = candidateCountry(typeof candidateLocation === "string" ? candidateLocation : "");
  if (!country) {
    return { status: "unclear", reason: "Candidate country is not specified clearly enough to verify location eligibility." };
  }

  const sourceText = normalized([
    listing.title,
    listing.location,
    listing.description,
    listing.work_arrangement,
  ].filter((value) => typeof value === "string").join(" "));
  if (!sourceText) {
    return { status: "unclear", reason: "The listing does not provide enough location information to verify eligibility." };
  }

  const worldwide = [
    "worldwide",
    "anywhere in the world",
    "work from anywhere",
    "global remote",
    "open globally",
    "open to applicants worldwide",
    "open to candidates worldwide",
  ].some((phrase) => sourceText.includes(normalized(phrase)));
  if (worldwide) {
    return { status: "eligible", reason: "The listing explicitly accepts applicants worldwide." };
  }

  const regions: Record<string, string[]> = {
    nigeria: ["africa", "emea"],
    ghana: ["africa", "emea"],
    kenya: ["africa", "emea"],
    "south africa": ["africa", "emea"],
    "united states": ["north america"],
    canada: ["north america"],
    "united kingdom": ["europe", "emea"],
    germany: ["europe", "emea"],
    france: ["europe", "emea"],
    netherlands: ["europe", "emea"],
    australia: ["asia pacific", "apac"],
  };
  const candidateRegions = regions[country] ?? [];
  const positivePhrases = [
    "open to applicants in " + country,
    "open to candidates in " + country,
    "applicants based in " + country,
    "candidates based in " + country,
    "remote from " + country,
    "hiring in " + country,
    "open to " + country + " applicants",
    "open to " + country + " candidates",
    ...candidateRegions.flatMap((region) => [
      "open to applicants in " + region,
      "open to candidates in " + region,
      "applicants based in " + region,
      "candidates based in " + region,
      "remote within " + region,
      "hiring in " + region,
      region + " applicants",
    ]),
  ];
  if (positivePhrases.some((phrase) => sourceText.includes(normalized(phrase)))) {
    return { status: "eligible", reason: "The listing explicitly includes the candidate's country or region." };
  }

  const countries = Object.entries(COUNTRY_ALIASES);
  for (const [restrictedCountry, aliases] of countries) {
    if (restrictedCountry === country) continue;
    const countryPresent = aliases.some((alias) => hasPhrase(sourceText, normalized(alias)));
    if (!countryPresent) continue;
    const restricted = aliases.some((alias) => {
      const name = normalized(alias);
      return [
        "only applicants in " + name,
        "only candidates in " + name,
        "applicants must be based in " + name,
        "candidates must be based in " + name,
        "must be based in " + name,
        "must reside in " + name,
        "residents of " + name + " only",
        name + " residents only",
        "remote within " + name,
        name + " only",
      ].some((phrase) => sourceText.includes(normalized(phrase)));
    });
    if (restricted) {
      return { status: "ineligible", reason: "The listing explicitly restricts applicants to " + restrictedCountry + ", not the candidate's country." };
    }
  }

  return {
    status: "unclear",
    reason: "The listing says or suggests remote work but does not confirm that applicants in " + country + " are eligible.",
  };
}
