// Same rules as the server's OdometerCorrectionRules, so the form can say what is wrong before it is sent.
export const MIN_REASON = 10
export const MAX_KM = 5_000_000

export interface OdometerCorrection { id: string; previousOdometer: number; correctedOdometer: number; reason: string; correctedAt: string }

export function correctionProblem(current: number, value: string, reason: string): string | null {
  if (value.trim() === "") return "Enter the correct odometer reading."
  const n = Number(value)
  if (!Number.isInteger(n)) return "Use a whole number of kilometres."
  if (n < 0) return "The odometer cannot be negative."
  if (n > MAX_KM) return `That reading is beyond ${MAX_KM.toLocaleString("en-ZA")} km. Check it.`
  if (n === current) return "That is already the recorded reading."
  if (reason.trim().length < MIN_REASON) return `Say why it is being corrected (at least ${MIN_REASON} characters), for example the typo or the cluster replacement.`
  return null
}
export const correctionBody = (value: string, reason: string) => ({ odometer: Number(value), reason: reason.trim() })
