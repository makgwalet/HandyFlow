// Job cards: what the screen offers, by the card's status and the person's rights. The server decides (and answers 403/404/409);
// this only keeps the screen from offering buttons that would fail. Mirrors AgJobCardRules on the server.
export type JobCardStatus = "OPEN" | "ASSIGNED" | "IN_PROGRESS" | "SUBMITTED" | "APPROVED" | "CANCELLED"

export const JOB_STATUSES: readonly JobCardStatus[] = ["OPEN", "ASSIGNED", "IN_PROGRESS", "SUBMITTED", "APPROVED", "CANCELLED"]
export const TASK_TYPES = ["GENERAL", "FEEDING", "SPRAYING", "IRRIGATION", "PLANTING", "HARVEST", "FENCING", "MAINTENANCE", "CLEANING", "OTHER"] as const
export const PRIORITIES = ["LOW", "NORMAL", "HIGH"] as const

export interface JobCardItem { id: string; position: number; text: string; done: boolean; doneAt: string | null; doneByName: string | null }
export interface JobCardTime { id: string; workerId: string | null; workerName: string | null; workDate: string; hours: number; note: string | null }
export interface JobCard {
  id: string; farmId: string; title: string; instructions: string | null; taskType: string; priority: string; status: JobCardStatus
  dueDate: string | null; overdue: boolean; productionAreaId: string | null; groupId: string | null; cropCycleId: string | null
  assignedTo: string | null; assignedToName: string | null; assignedAt: string | null; startedAt: string | null; submittedAt: string | null
  completionNote: string | null; approvedAt: string | null; approvedByName: string | null; returnedAt: string | null; returnReason: string | null
  cancelledAt: string | null; cancelReason: string | null; itemsTotal: number; itemsDone: number; hoursTotal: number
  items: JobCardItem[]; time: JobCardTime[]; createdByName: string | null; createdAt: string; updatedAt: string
}

export const EXECUTE = "AGRICULTURE_TASK_EXECUTE"
export const MANAGE = "AGRICULTURE_TASK_MANAGE"

export interface Rights { manage: boolean; execute: boolean }
export const rightsOf = (permissions: readonly string[] | null | undefined): Rights => ({
  manage: !!permissions?.includes(MANAGE), execute: !!permissions?.includes(EXECUTE),
})
/** The Job cards section is for people who hold either right. */
export const canOpenJobCards = (r: Rights) => r.manage || r.execute

export type JobAction = "edit" | "assign" | "addStep" | "start" | "tick" | "addHours" | "addPhoto" | "submit" | "approve" | "sendBack" | "cancel"

const WORKING: readonly JobCardStatus[] = ["ASSIGNED", "IN_PROGRESS"]
const isWorking = (s: JobCardStatus) => WORKING.includes(s)

/**
 * The actions to offer on a card. A worker works only a card given to them; a supervisor may work any card on a worker's behalf.
 * Approve and send back are for a supervisor on a handed-in card, and the person who did the work is not offered approve.
 */
export function jobActions(card: Pick<JobCard, "status" | "assignedTo">, r: Rights, userId: string | null | undefined): JobAction[] {
  const mine = !!userId && card.assignedTo === userId
  const canWork = (r.execute && mine) || r.manage
  const out: JobAction[] = []
  const s = card.status
  if (r.manage && (s === "OPEN" || isWorking(s))) out.push("edit", "assign", "addStep")
  if (canWork && s === "ASSIGNED") out.push("start")
  if (canWork && isWorking(s)) out.push("tick", "addHours", "submit")
  if (canWork && (s === "OPEN" || isWorking(s) || s === "SUBMITTED")) out.push("addPhoto")
  if (r.manage && s === "SUBMITTED") { if (!mine) out.push("approve"); out.push("sendBack") }
  if (r.manage && (s === "OPEN" || isWorking(s) || s === "SUBMITTED")) out.push("cancel")
  return out
}

export const STATUS_LABEL: Record<JobCardStatus, string> = {
  OPEN: "Not given out", ASSIGNED: "Given out", IN_PROGRESS: "In progress", SUBMITTED: "Handed in", APPROVED: "Approved", CANCELLED: "Cancelled",
}
export const statusLabel = (s: string) => STATUS_LABEL[s as JobCardStatus] ?? s

export const typeLabel = (t: string) => t.charAt(0) + t.slice(1).toLowerCase()

export const progressText = (c: Pick<JobCard, "itemsTotal" | "itemsDone">) => (c.itemsTotal === 0 ? "No steps" : `${c.itemsDone} of ${c.itemsTotal} steps`)

export const hoursText = (h: number) => `${(Math.round(h * 100) / 100).toString()} h`

/** Why a new card cannot be saved yet, or null. */
export function newCardProblem(f: { title: string; instructions: string }): string | null {
  if (!f.title.trim()) return "Give the job a title."
  if (f.title.trim().length > 200) return "The title can be at most 200 characters."
  if (f.instructions.trim().length > 2000) return "The instructions can be at most 2000 characters."
  return null
}

/** Why hours cannot be added yet, or null. `today` is YYYY-MM-DD. */
export function hoursProblem(hours: string, workDate: string, today: string): string | null {
  const h = Number(hours)
  if (!hours.trim() || Number.isNaN(h)) return "Enter the hours worked."
  if (Math.round(h * 100) / 100 <= 0) return "Hours must be more than zero."
  if (h > 24) return "One entry cannot be more than 24 hours."
  if (!workDate) return "Pick the day worked."
  if (workDate > today) return "The day worked cannot be in the future."
  return null
}

/** A reason is needed to send a card back or cancel it. */
export const reasonProblem = (reason: string) => (reason.trim() ? (reason.trim().length > 500 ? "At most 500 characters." : null) : "Please give a reason.")

/** Handed-in cards first for a supervisor, then overdue, then by due date; cards with no due date last. */
export function sortCards<T extends Pick<JobCard, "status" | "overdue" | "dueDate" | "title">>(cards: readonly T[]): T[] {
  const rank = (c: T) => (c.status === "SUBMITTED" ? 0 : c.overdue ? 1 : c.status === "APPROVED" || c.status === "CANCELLED" ? 3 : 2)
  return [...cards].sort((a, b) =>
    rank(a) - rank(b) || (a.dueDate ?? "9999-12-31").localeCompare(b.dueDate ?? "9999-12-31") || a.title.localeCompare(b.title))
}
