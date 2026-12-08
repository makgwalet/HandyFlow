// src/pages/fleet/odometerSync.logic.ts
//
// Tracker odometer sync on the Tracking set-up screen (GET and PUT /api/v1/fleet/telematics/odometer-sync). When it is on, a vehicle's
// odometer is raised to its tracker's reading, never lowered, and never by more than the jump limit in one go.

export interface OdometerMismatch { vehicleId: string; registration: string; vehicleKm: number; trackerKm: number; outcome: string; message: string }
export interface OdometerSync { enabled: boolean; maxJumpKm: number; mismatches: OdometerMismatch[] }
export interface OdometerSyncForm { enabled: boolean; maxJumpKm: string }

export const MIN_JUMP = 50, MAX_JUMP = 20000

export const isOdometerSync = (x: unknown): x is OdometerSync => {
  const s = x as Partial<OdometerSync> | null | undefined
  return !!s && typeof s.enabled === "boolean" && typeof s.maxJumpKm === "number"
}

export const toForm = (s: OdometerSync): OdometerSyncForm => ({ enabled: s.enabled, maxJumpKm: String(s.maxJumpKm) })

export function problem(f: OdometerSyncForm): string | null {
  const v = Number(f.maxJumpKm)
  if (f.maxJumpKm.trim() === "" || !Number.isInteger(v)) return "Enter the jump limit as a whole number of km."
  if (v < MIN_JUMP || v > MAX_JUMP) return `The jump limit must be between ${MIN_JUMP} and ${MAX_JUMP} km.`
  return null
}

export const body = (f: OdometerSyncForm) => ({ enabled: f.enabled, maxJumpKm: Number(f.maxJumpKm) })

export const changed = (f: OdometerSyncForm, s: OdometerSync) => f.enabled !== s.enabled || Number(f.maxJumpKm) !== s.maxJumpKm

export const OUTCOME_LABEL: Record<string, string> = { TOO_FAR: "Tracker too far ahead", BEHIND: "Tracker behind" }
