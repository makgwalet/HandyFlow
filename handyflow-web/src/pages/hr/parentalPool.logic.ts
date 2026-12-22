// src/pages/hr/parentalPool.logic.ts
//
// Parental leave shared between two parents. HR sets the pool of days (no figure is built in) and each parent's share; days reach a balance only when put there.
export interface PoolMember { employeeId: string; employeeName: string; employeeNumber: string | null; allocatedDays: number; appliedDays: number; toPutOnBalance: number }
export interface Pool { id: string; label: string; totalDays: number; allocatedDays: number; leftDays: number; status: "ACTIVE" | "CLOSED"; members: PoolMember[] }
export interface PoolView { pools: Pool[]; note: string }
export interface PoolEvent { action: string; detail: string; reason: string; at: string }

export const POOLS_URL = "/api/v1/hr/parental-pools"
export const canManagePools = (permissions: string[]) => permissions.includes("HR_MANAGE")
export const canPutOnBalance = (permissions: string[]) => permissions.includes("HR_MANAGE") && permissions.includes("LEAVE_ADJUST")

export const reasonProblem = (reason: string) => reason.trim().length < 5 ? "Give a reason, so it can be explained later." : null

export function daysProblem(text: string, max = 365): string | null {
  const t = text.trim()
  if (t === "") return "Enter a number of days."
  const n = Number(t)
  if (!Number.isFinite(n) || n < 0) return "Enter a number of days (0 or more)."
  return n > max ? "That is more than a year of days. Check the figure." : null
}

/** What the server will check first: a label without an ID number, and a pool of at least some days. */
export function createProblem(label: string, total: string, reason: string): string | null {
  if (label.trim() === "") return "Give the pool a label, for example the family's surname."
  if (label.trim().length > 80) return "The label is at most 80 characters."
  if (/\d{13}/.test(label.replace(/[\s-]/g, ""))) return "Leave ID numbers out of the label. Do not put a child's name or ID there either."
  const d = daysProblem(total)
  if (d) return d
  if (Number(total) <= 0) return "Enter the number of days the family may take between them."
  return reasonProblem(reason)
}

export function shareProblem(pool: Pool, employeeId: string, days: string, reason: string): string | null {
  if (!employeeId) return "Choose the employee."
  const d = daysProblem(days)
  if (d) return d
  const mine = pool.members.find(m => m.employeeId === employeeId)
  const others = pool.allocatedDays - (mine?.allocatedDays ?? 0)
  if (!mine && pool.members.length >= 2) return "A pool is shared by at most two people."
  if (Number(days) > pool.totalDays - others) return `Only ${plain(pool.totalDays - others)} days of the pool are left for this person.`
  if (mine && Number(days) < mine.appliedDays) return `${plain(mine.appliedDays)} days are already on this person's balance. Take them off with an adjustment first.`
  return reasonProblem(reason)
}

export const plain = (n: number) => String(Math.round(Number(n) * 100) / 100)
export const poolLine = (p: Pool) => `${plain(p.totalDays)} days · ${plain(p.allocatedDays)} shared out · ${plain(p.leftDays)} left`
