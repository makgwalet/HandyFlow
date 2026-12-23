// Cold-chain (server patch 0984). Pure helpers; the server checks everything again.

export type ColdResult = "OK" | "UNCHECKED" | "LOW" | "HIGH"

export const COLD_RESULT: Record<ColdResult, { label: string; bg: string; fg: string }> = {
  OK: { label: "In range", bg: "var(--hf-success-soft)", fg: "var(--hf-success-text-strong)" },
  UNCHECKED: { label: "No limits", bg: "var(--hf-surface-muted)", fg: "var(--hf-text-muted)" },
  LOW: { label: "Too cold", bg: "var(--hf-danger-soft)", fg: "var(--hf-danger-text)" },
  HIGH: { label: "Too warm", bg: "var(--hf-danger-soft)", fg: "var(--hf-danger-text)" },
}

export const isExcursion = (r: ColdResult) => r === "LOW" || r === "HIGH"

/** "-18,5" or "-18.5" → -18.5; blank or not a number → null. */
export function parseTemp(s: string): number | null {
  const t = s.trim().replace(",", ".")
  if (!/^-?\d+(\.\d+)?$/.test(t)) return null
  return Number(t)
}

function tempProblem(s: string, what: string): string | null {
  const n = parseTemp(s)
  if (n === null) return `${what} must be a number.`
  if (n < -80 || n > 60) return `${what} must be between -80 and 60 degrees.`
  if (Math.abs(Math.round(n * 10) / 10 - n) > 1e-9) return `${what} can have at most one decimal.`
  return null
}

export function readingProblem(locationId: string, temp: string): string | null {
  if (!locationId) return "Choose a location."
  return tempProblem(temp, "The temperature")
}

/** Either limit may be left blank, not both; the lowest must be below the highest. */
export function limitsProblem(locationId: string, min: string, max: string): string | null {
  if (!locationId) return "Choose a location."
  if (!min.trim() && !max.trim()) return "Give a lowest limit, a highest limit, or both."
  if (min.trim()) { const p = tempProblem(min, "The lowest limit"); if (p) return p }
  if (max.trim()) { const p = tempProblem(max, "The highest limit"); if (p) return p }
  if (min.trim() && max.trim() && parseTemp(min)! >= parseTemp(max)!) return "The lowest limit must be below the highest."
  return null
}

export const fmtTemp = (n: number) => `${n.toLocaleString("en-ZA", { minimumFractionDigits: 1, maximumFractionDigits: 1 })} °C`

/** "2,0 to 8,0 °C", "at least -25,0 °C", "at most 8,0 °C", "no limits". */
export function limitsText(min: number | null, max: number | null): string {
  if (min != null && max != null) return `${fmtTemp(min)} to ${fmtTemp(max)}`
  if (min != null) return `at least ${fmtTemp(min)}`
  if (max != null) return `at most ${fmtTemp(max)}`
  return "no limits"
}

/** A datetime-local value ("2026-12-23T14:30") to an ISO time, or undefined when blank (the server then uses now). */
export function readAtIso(local: string): string | undefined {
  const d = new Date(local)
  return Number.isNaN(d.getTime()) ? undefined : d.toISOString()
}
