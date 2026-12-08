// Wording for the staffing check: planned allocations compared with the people assigned to each engagement.

export interface Person { userId: string; name: string }
export interface StaffingRow { entryId: string; area: string; engagementId: string; engagementName: string; engagementStatus: string; plannedNotAssigned: Person[]; assignedNotPlanned: Person[]; matches: boolean }
export interface StaffingView { year: number; rows: StaffingRow[]; differing: number; entriesWithoutEngagement: number; entriesWithoutAllocations: number }

export const names = (p: Person[]) => p.map(x => x.name).join(", ")

/** One line per engagement that differs, or null when it matches. */
export const gapText = (r: StaffingRow): string | null => {
  const parts: string[] = []
  if (r.plannedNotAssigned.length) parts.push(`Allocated days but not assigned: ${names(r.plannedNotAssigned)}`)
  if (r.assignedNotPlanned.length) parts.push(`Assigned but given no days in the plan: ${names(r.assignedNotPlanned)}`)
  return parts.length ? parts.join(". ") + "." : null
}

export const summaryText = (v: StaffingView): string => {
  const compared = v.rows.length
  if (compared === 0) return "No engagement raised from this plan has allocations to compare yet."
  const head = v.differing === 0 ? `All ${compared} engagement${compared === 1 ? "" : "s"} match the plan.` : `${v.differing} of ${compared} engagement${compared === 1 ? "" : "s"} differ from the plan.`
  const notes: string[] = []
  if (v.entriesWithoutEngagement > 0) notes.push(`${v.entriesWithoutEngagement} plan ${v.entriesWithoutEngagement === 1 ? "entry has" : "entries have"} no engagement yet`)
  if (v.entriesWithoutAllocations > 0) notes.push(`${v.entriesWithoutAllocations} ${v.entriesWithoutAllocations === 1 ? "engagement has" : "engagements have"} no allocations to compare`)
  return notes.length ? `${head} ${notes.join("; ")}.` : head
}

/** Engagements that differ come first, then by area. */
export const orderRows = (rows: StaffingRow[]): StaffingRow[] =>
  [...rows].sort((a, b) => Number(a.matches) - Number(b.matches) || a.area.localeCompare(b.area) || a.engagementName.localeCompare(b.engagementName))
