// Compliance calendar: the deadlines a practice tracks for each client. Mirrors the server's rules; the server decides.
export type Frequency = "MONTHLY" | "QUARTERLY" | "ANNUAL" | "ONCE"
export interface CalendarEntry { itemId: string; clientId: string; clientName: string; name: string; frequency: Frequency; dueDate: string; state: "DONE" | "OVERDUE" | "DUE_SOON" | "UPCOMING"; doneAt: string | null }
export interface DeadlineForm { clientId: string; name: string; frequency: Frequency; dueDay: string; anchorMonth: string; dueDate: string }
export const emptyDeadline = (clientId = ""): DeadlineForm => ({ clientId, name: "", frequency: "MONTHLY", dueDay: "", anchorMonth: "", dueDate: "" })

export const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]
export const FREQUENCY_LABEL: Record<Frequency, string> = { MONTHLY: "Every month", QUARTERLY: "Every three months", ANNUAL: "Once a year", ONCE: "One time" }

/** Why the deadline cannot be saved yet; null when it can. */
export function deadlineProblem(f: DeadlineForm): string | null {
  if (!f.clientId) return "Choose a client."
  if (f.name.trim().length < 2) return "Give the deadline a name."
  if (f.frequency === "ONCE") return f.dueDate ? null : "Choose the date it is due."
  const day = Number(f.dueDay)
  if (!Number.isInteger(day) || day < 1 || day > 31) return "The due day must be between 1 and 31."
  if (f.frequency !== "MONTHLY" && !f.anchorMonth) return "Choose the month it falls in."
  return null
}

export function deadlineBody(f: DeadlineForm) {
  const once = f.frequency === "ONCE"
  return {
    name: f.name.trim(), frequency: f.frequency,
    dueDay: once ? null : Number(f.dueDay), anchorMonth: once || f.frequency === "MONTHLY" ? null : Number(f.anchorMonth), dueDate: once ? f.dueDate : null,
  }
}

export const STATE_LABEL: Record<CalendarEntry["state"], string> = { DONE: "Done", OVERDUE: "Overdue", DUE_SOON: "Due soon", UPCOMING: "Upcoming" }

/** Overdue first (oldest first), then due soon, then the rest by date; done ones last unless asked for. */
export function visibleEntries(rows: CalendarEntry[], showDone: boolean, clientId = ""): CalendarEntry[] {
  const rank = { OVERDUE: 0, DUE_SOON: 1, UPCOMING: 2, DONE: 3 }
  return rows.filter(r => (showDone || r.state !== "DONE") && (!clientId || r.clientId === clientId))
    .sort((a, b) => rank[a.state] - rank[b.state] || a.dueDate.localeCompare(b.dueDate) || a.clientName.localeCompare(b.clientName))
}

export const overdueCount = (rows: CalendarEntry[]) => rows.filter(r => r.state === "OVERDUE").length
