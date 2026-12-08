// src/pages/fleet/fleetPlan.logic.ts
//
// The plan card on the Fleet dashboard (GET /api/v1/fleet/plan): active vehicles against the plan's cap, trailers and implements counted
// apart, and a line when the count is near or at the cap. Nothing here refuses anything; the server decides that.

export interface FleetPlan {
  tier: string; mode: string; poweredVehicles: number; poweredCap: number | null; trailers: number; implementsInService: number
  nonPoweredAssets: number; level: "OK" | "NOTICE" | "WARNING" | "AT_LIMIT" | "UNLIMITED"; message: string | null; telematicsAddOn: boolean; features: string[]
}

/** True when the answer has the shape the card needs; anything else (an older server, a test stub) shows no card. */
export const isFleetPlan = (x: unknown): x is FleetPlan => {
  const p = x as Partial<FleetPlan> | null | undefined
  return !!p && typeof p.tier === "string" && typeof p.poweredVehicles === "number" && typeof p.level === "string"
}

/** Share of the cap in use, 0 to 100; null when the plan has no cap. */
export function usedPercent(p: FleetPlan): number | null {
  if (p.poweredCap == null || p.poweredCap <= 0) return null
  return Math.min(100, Math.round((p.poweredVehicles / p.poweredCap) * 100))
}

export const TONE: Record<FleetPlan["level"], "ok" | "info" | "warn" | "bad"> = { OK: "ok", UNLIMITED: "ok", NOTICE: "info", WARNING: "warn", AT_LIMIT: "bad" }

/** "12 of 15 vehicles" or "12 vehicles" when there is no cap. */
export const vehicleLine = (p: FleetPlan): string =>
  p.poweredCap == null ? `${p.poweredVehicles} ${p.poweredVehicles === 1 ? "vehicle" : "vehicles"}` : `${p.poweredVehicles} of ${p.poweredCap} vehicles`

/** "3 trailers, 2 implements" or null when there are none. */
export function nonPoweredLine(p: FleetPlan): string | null {
  const parts: string[] = []
  if (p.trailers > 0) parts.push(`${p.trailers} ${p.trailers === 1 ? "trailer" : "trailers"}`)
  if (p.implementsInService > 0) parts.push(`${p.implementsInService} ${p.implementsInService === 1 ? "implement" : "implements"}`)
  return parts.length > 0 ? parts.join(", ") : null
}

/** Whether the card is worth showing: a tenant on no plan with no caps has nothing to tell. */
export const worthShowing = (p: FleetPlan): boolean => p.tier !== "None" || p.level !== "UNLIMITED" || p.nonPoweredAssets > 0
