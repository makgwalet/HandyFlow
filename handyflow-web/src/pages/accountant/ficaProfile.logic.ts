// FICA risk profile helpers. The screen records facts and shows what needs a person's judgement. It never sets a rating.
export const PEP_LABEL: Record<string, string> = {
  UNKNOWN: "Not checked yet", NOT_PEP: "Not a PEP", DOMESTIC_PEP: "Domestic PEP", FOREIGN_PEP: "Foreign PEP", FAMILY_OR_ASSOCIATE: "Family member or close associate of a PEP",
}
export const METHOD_LABEL: Record<string, string> = {
  CLIENT_DECLARATION: "Client declaration", PUBLIC_SOURCES: "Public sources", SCREENING_SERVICE: "Screening service", OTHER: "Other",
}
export const OVERALL_TEXT: Record<string, string> = {
  OK: "Nothing needs attention", INCOMPLETE: "Incomplete: some facts are not recorded", REVIEW: "Needs an individual assessment", HIGH: "High risk flag: senior approval needed",
}
export const OVERALL_COLOUR: Record<string, string> = { OK: "var(--hf-success-text)", INCOMPLETE: "var(--hf-text-muted)", REVIEW: "var(--hf-warning-text)", HIGH: "var(--hf-danger-text)" }

/** What is wrong with a PEP check before it is sent; blank when fine. Mirrors the server. */
export function personDraftProblem(status: string, method: string, checkedOn: string, note: string, today: string): string {
  if (!status) return "Choose a PEP status."
  if (status === "UNKNOWN") return ""
  if (!method) return "Say how this was checked."
  if (!checkedOn) return "Give the date it was checked."
  if (checkedOn > today) return "The check date cannot be in the future."
  if (status !== "NOT_PEP" && !note.trim()) return "Add a note on the position held or the relationship."
  return ""
}

/** "ZA", "za " -> "ZA"; anything else is returned empty so the field shows as invalid. */
export function normaliseCountry(s: string): string {
  const t = (s ?? "").trim().toUpperCase()
  return /^[A-Z]{2}$/.test(t) ? t : ""
}

export function accountableText(v: boolean | null | undefined): string {
  return v === true ? "Confirmed: the practice is an accountable institution" : v === false ? "Confirmed: the practice is not an accountable institution" : "Not yet confirmed whether the practice is an accountable institution"
}
