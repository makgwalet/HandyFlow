// src/pages/compliancetender/preference.logic.ts
//
// Pure rules for the preference points card. The server (PreferencePointRules) does the scoring and makes the final decision; this only decides whether the
// form is complete enough to ask, and shapes the request.
export const BBBEE_LEVELS: { value: string; label: string }[] = [
  { value: "0", label: "Non-compliant" },
  ...[1, 2, 3, 4, 5, 6, 7, 8].map(n => ({ value: String(n), label: `Level ${n}` })),
]

export interface PreferenceDraft {
  estimatedValue: string; ourPrice: string; lowestPrice: string
  /** "bbbee" scores by B-BBEE level; "goals" takes the points the tender document gives for specific goals. */
  basis: "bbbee" | "goals"; level: string; goalPoints: string
}

export interface PreferenceBody {
  estimatedValue: number; ourPrice: number; lowestPrice: number | null; bbbeeLevel: number | null; preferencePoints: number | null
}

/** Accepts "1 250 000,50" and "1250000.50"; null when it is not a number. */
export function parseAmount(text: string): number | null {
  const t = text.replace(/\s/g, "").replace(",", ".")
  if (t === "" || !/^\d+(\.\d+)?$/.test(t)) return null
  return Number(t)
}

/** What is missing or wrong, in words; null when the form can be sent. */
export function preferenceProblem(d: PreferenceDraft): string | null {
  const value = parseAmount(d.estimatedValue)
  if (value == null || value <= 0) return "Enter the tender value including VAT."
  const price = parseAmount(d.ourPrice)
  if (price == null || price <= 0) return "Enter your price including VAT."
  if (d.lowestPrice.trim() !== "") {
    const low = parseAmount(d.lowestPrice)
    if (low == null || low <= 0) return "The lowest price must be an amount, or left blank."
  }
  if (d.basis === "goals") {
    const g = parseAmount(d.goalPoints)
    if (g == null) return "Enter the points the tender document gives for your specific goals."
  }
  return null
}

export function preferenceBody(d: PreferenceDraft): PreferenceBody {
  return {
    estimatedValue: parseAmount(d.estimatedValue) ?? 0,
    ourPrice: parseAmount(d.ourPrice) ?? 0,
    lowestPrice: d.lowestPrice.trim() === "" ? null : parseAmount(d.lowestPrice),
    bbbeeLevel: d.basis === "bbbee" ? Number(d.level) : null,
    preferencePoints: d.basis === "goals" ? parseAmount(d.goalPoints) : null,
  }
}

export const fmtPoints = (n: number): string => n.toFixed(2)
