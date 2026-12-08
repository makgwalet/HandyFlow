// Per-vehicle fuel warning settings. A blank expected figure means "use this vehicle's own rolling average"; a blank tolerance means the 20% default.
export const DEFAULT_TOLERANCE = 20
export interface FuelSettings { expectedLitresPer100Km: number | null; tolerancePercent: number; usingDefaultTolerance: boolean }
export interface FuelSettingsForm { expected: string; tolerance: string }

export const fuelSettingsFormOf = (s: FuelSettings): FuelSettingsForm => ({
  expected: s.expectedLitresPer100Km == null ? "" : String(s.expectedLitresPer100Km),
  tolerance: s.usingDefaultTolerance !== false ? "" : String(s.tolerancePercent),
})

export function fuelSettingsProblem(f: FuelSettingsForm): string | null {
  if (f.expected.trim() !== "") {
    const e = Number(f.expected)
    if (!Number.isFinite(e) || e <= 0 || e > 200) return "Expected consumption must be above 0 and up to 200 litres per 100 km."
  }
  if (f.tolerance.trim() !== "") {
    const t = Number(f.tolerance)
    if (!Number.isInteger(t) || t < 5 || t > 100) return "Tolerance must be a whole number from 5 to 100 percent."
  }
  return null
}

export const fuelSettingsBody = (f: FuelSettingsForm) => ({
  expectedLitresPer100Km: f.expected.trim() === "" ? null : Number(f.expected),
  tolerancePercent: f.tolerance.trim() === "" ? null : Number(f.tolerance),
})

/** One plain sentence on what the vehicle is measured against today. */
export const fuelSettingsSummary = (s: FuelSettings): string =>
  `${s.expectedLitresPer100Km == null ? "Measured against this vehicle's own average" : `Measured against ${s.expectedLitresPer100Km} L/100 km`}, flagged when ${s.tolerancePercent}% over${s.usingDefaultTolerance !== false ? " (default)" : ""}.`
