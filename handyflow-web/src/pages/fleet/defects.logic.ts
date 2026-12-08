// Rules for the Defects screen: what blocks a vehicle, which moves are offered, and what a note must say.
export interface Defect {
  id: string; vehicleId: string; registration: string | null; source: string; title: string; description: string | null
  severity: string; status: string; createdAt: string; resolvedAt: string | null; resolutionNote: string | null
}

export const SEVERITY_LABEL: Record<string, string> = { CRITICAL: "Safety", HIGH: "High", MEDIUM: "Medium", LOW: "Low" }
export const STATUS_LABEL: Record<string, string> = { OPEN: "Open", IN_PROGRESS: "In progress", RESOLVED: "Resolved", DISMISSED: "Dismissed" }
export const DEFECT_STATUSES = ["OPEN", "IN_PROGRESS", "RESOLVED", "DISMISSED"]

/** Same rule as the server: an open or in-progress safety defect keeps the vehicle off trips. */
export const blocksVehicle = (d: Pick<Defect, "severity" | "status">) => d.severity === "CRITICAL" && (d.status === "OPEN" || d.status === "IN_PROGRESS")

/** The moves the server allows from each status. */
export const NEXT_STATUSES: Record<string, string[]> = {
  OPEN: ["IN_PROGRESS", "RESOLVED", "DISMISSED"],
  IN_PROGRESS: ["OPEN", "RESOLVED", "DISMISSED"],
  RESOLVED: ["OPEN"],
  DISMISSED: ["OPEN"],
}

/** Resolving and dismissing need a note, because that is the record that the vehicle was checked before it went back on the road. */
export const needsNote = (target: string) => target === "RESOLVED" || target === "DISMISSED"
export const noteProblem = (target: string, note: string): string | null => {
  if (!needsNote(target)) return null
  if (note.trim().length < 5) return target === "DISMISSED"
    ? "Say who confirmed this does not affect safe operation (at least 5 characters)."
    : "Say what was done to fix it (at least 5 characters)."
  return null
}

/** Safety defects first, then the rest by severity, newest first within each. */
const RANK: Record<string, number> = { CRITICAL: 0, HIGH: 1, MEDIUM: 2, LOW: 3 }
export const sortDefects = (rows: Defect[]): Defect[] =>
  [...rows].sort((a, b) => (RANK[a.severity] ?? 9) - (RANK[b.severity] ?? 9) || b.createdAt.localeCompare(a.createdAt))

export const newDefectBody = (f: { vehicleId: string; title: string; description: string; severity: string }) => ({
  vehicleId: f.vehicleId, title: f.title.trim(), description: f.description.trim() || null, severity: f.severity,
})
export const newDefectProblem = (f: { vehicleId: string; title: string }): string | null =>
  !f.vehicleId ? "Choose the vehicle." : f.title.trim().length < 3 ? "Say what is wrong." : null

/** The request that turns a defect into a repair work order (the server copies the title and sets the priority from the severity). */
export const workOrderFromDefect = (d: Pick<Defect, "vehicleId" | "id" | "severity">) => ({
  vehicleId: d.vehicleId, issueId: d.id, type: "REPAIR",
  vehicleOffRoadFrom: d.severity === "CRITICAL" ? new Date().toISOString() : null,
})
