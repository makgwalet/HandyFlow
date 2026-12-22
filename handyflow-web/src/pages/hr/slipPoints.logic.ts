// src/pages/hr/slipPoints.logic.ts
//
// The points from a pay run's last calculation that are about one person, shown on that person's row in the run's payslip list.
export interface PersonPointsRow { employeeId: string; points: string[] }
export const slipPointsUrl = (runId: string) => `/api/v1/hr/pay-runs/${encodeURIComponent(runId)}/warnings/by-person`

/** employee id -> that person's points. Anything that is not a list of text points is ignored, so a bad answer shows nothing rather than failing. */
export function pointsByPerson(rows: unknown): Map<string, string[]> {
  const out = new Map<string, string[]>()
  if (!Array.isArray(rows)) return out
  for (const r of rows as PersonPointsRow[]) {
    if (!r || typeof r.employeeId !== "string" || !Array.isArray(r.points)) continue
    const pts = r.points.filter((p): p is string => typeof p === "string" && p.trim() !== "")
    if (pts.length > 0) out.set(r.employeeId, pts)
  }
  return out
}
export const slipPointsHeading = (n: number) => n === 1 ? "1 point to check" : `${n} points to check`
