// src/pages/fleet/tripSuggestions.logic.ts
//
// Trips worked out from tracker data (GET /api/v1/fleet/trip-suggestions, POST .../{id}/confirm and /dismiss, GET and PUT .../settings).
// A suggestion is not in the logbook until it is confirmed as Business, Private or Commute.

export interface TripSuggestion {
  id: string; vehicleId: string; registration: string | null; driverId: string | null; driverName: string | null
  startAt: string; endAt: string; startOdometer: number; endOdometer: number; distanceKm: number; status: string
}
export interface SuggestionSettings { enabled: boolean; pending: number }
export interface ConfirmForm { tripType: string; purpose: string }

export const TRIP_TYPES = [{ value: "BUSINESS", label: "Business" }, { value: "PRIVATE", label: "Private" }, { value: "COMMUTE", label: "Commute" }]

export const isSuggestion = (x: unknown): x is TripSuggestion => {
  const s = x as Partial<TripSuggestion> | null | undefined
  return !!s && typeof s.id === "string" && typeof s.startAt === "string" && typeof s.distanceKm === "number"
}
export const isSettings = (x: unknown): x is SuggestionSettings => {
  const s = x as Partial<SuggestionSettings> | null | undefined
  return !!s && typeof s.enabled === "boolean"
}

export const emptyConfirm = (): ConfirmForm => ({ tripType: "", purpose: "" })

/** Why the trip cannot be confirmed yet, or null. Business trips need a purpose; so do the others (the logbook asks for one). */
export function confirmProblem(f: ConfirmForm): string | null {
  if (!f.tripType) return "Choose Business, Private or Commute."
  if (!f.purpose.trim()) return "Say what the trip was for."
  if (f.purpose.trim().length > 300) return "Keep the purpose under 300 characters."
  return null
}

export const confirmBody = (f: ConfirmForm) => ({ tripType: f.tripType, purpose: f.purpose.trim() })

export function durationLabel(startAt: string, endAt: string): string {
  const mins = Math.max(0, Math.round((new Date(endAt).getTime() - new Date(startAt).getTime()) / 60000))
  const h = Math.floor(mins / 60), m = mins % 60
  return h > 0 ? `${h} h ${m} min` : `${m} min`
}
