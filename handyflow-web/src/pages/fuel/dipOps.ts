// src/pages/fuel/dipOps.ts
//
// Fuel audit E3: the dip form is blind. The operator types what they measured; the book level and the variance
// are shown only after the reading is saved. (It used to be pre-filled with the book figure, so a click on Save
// produced "zero variance" for ever, and the book level was printed above the field while typing.)

export interface DipResult {
  actualLitres: number
  calculatedLitres: number | null
  /** actual - book. Negative means fuel is missing. */
  varianceLitres: number | null
  negativeVariance: boolean
}

/** Null when the reading can be saved, otherwise the message to show. */
export function validateDipLitres(text: string, capacityLitres?: number | null): string | null {
  const t = text.trim().replace(",", ".")
  if (!t) return "Enter the litres you measured."
  const n = Number(t)
  if (!Number.isFinite(n) || n < 0) return "Litres must be a number, zero or more."
  if (capacityLitres != null && n > capacityLitres) {
    return `That is more than the tank's ${fmt(capacityLitres)} capacity. Check the reading.`
  }
  return null
}

export function dipBody(litresText: string, readAtIso: string, readBy: string, notes: string) {
  return {
    actualLitres: Number(litresText.trim().replace(",", ".")),
    readAt: readAtIso,
    readBy: readBy.trim() || null,
    notes: notes.trim() || null,
  }
}

/** Reads the saved reading the server sends back. Missing numbers become null, never NaN. */
export function toDipResult(r: any): DipResult {
  const num = (v: unknown) => (v === null || v === undefined || v === "" || !Number.isFinite(Number(v)) ? null : Number(v))
  const variance = num(r?.varianceLitres)
  return {
    actualLitres: Number(r?.actualLitres ?? 0),
    calculatedLitres: num(r?.calculatedLitres),
    varianceLitres: variance,
    negativeVariance: r?.negativeVariance === true || (variance !== null && variance < 0),
  }
}

/** What to tell the operator once the reading is saved. */
export function dipOutcome(d: DipResult): { book: string; measured: string; difference: string; tone: "ok" | "short" | "over" } {
  const measured = `${fmt(d.actualLitres)} L`
  const book = d.calculatedLitres === null ? "not available" : `${fmt(d.calculatedLitres)} L`
  if (d.varianceLitres === null) return { book, measured, difference: "No book level to compare with.", tone: "ok" }
  const v = d.varianceLitres
  if (v < 0) return { book, measured, difference: `Short by ${fmt(Math.abs(v))} L: less fuel than the book says. Investigate.`, tone: "short" }
  if (v > 0) return { book, measured, difference: `Over by ${fmt(v)} L: more fuel than the book says.`, tone: "over" }
  return { book, measured, difference: "Matches the book level.", tone: "ok" }
}

function fmt(n: number): string {
  return n.toLocaleString("en-ZA", { maximumFractionDigits: 1 })
}
