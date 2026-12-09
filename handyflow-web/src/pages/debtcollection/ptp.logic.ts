// Pure helpers for the promise-to-pay panel.

export const STATUS_LABEL: Record<string, string> = {
  PROPOSED: "Proposed (not yet confirmed)", ACTIVE: "Active", KEPT: "Kept", PARTIALLY_KEPT: "Partly kept", BROKEN: "Broken", CANCELLED: "Cancelled",
}
export const FREQUENCY_LABEL: Record<string, string> = { ONE_OFF: "One-off", WEEKLY: "Weekly", FORTNIGHTLY: "Every two weeks", MONTHLY: "Monthly" }
export const SOURCE_LABEL: Record<string, string> = {
  PHONE_CALL: "Phone call", EMAIL: "Email", SMS: "SMS", WHATSAPP: "WhatsApp", LETTER: "Letter", IN_PERSON: "In person", OTHER: "Other",
}

export const isOpenPtp = (status: string) => status === "PROPOSED" || status === "ACTIVE"

export interface PtpForm { amount: string; dueDate: string; frequency: string; additional: string; source: string; graceDays: string }

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`

/** Why the promise cannot be saved yet, or null. Mirrors the server's limits (grace 0–30, extra promises 0–60). */
export function ptpFormProblem(f: PtpForm, today: Date = new Date()): string | null {
  if (!(Number(f.amount) > 0)) return "Enter the amount promised (more than zero)."
  if (!f.dueDate) return "Pick the date the debtor promised to pay."
  if (f.dueDate < iso(today)) return "The promised date cannot be in the past."
  if (!f.source) return "Say how the promise was made."
  const g = Number(f.graceDays)
  if (f.graceDays !== "" && !(Number.isInteger(g) && g >= 0 && g <= 30)) return "Grace days must be a whole number from 0 to 30."
  if (f.frequency !== "ONE_OFF") {
    const n = Number(f.additional)
    if (f.additional !== "" && !(Number.isInteger(n) && n >= 0 && n <= 60)) return "Further promises must be a whole number from 0 to 60."
  }
  return null
}

export function receiptProblem(amount: string): string | null {
  return Number(amount) > 0 ? null : "Enter the amount received (more than zero)."
}

export const cancelProblem = (reason: string) => reason.trim() ? null : "Give a reason for cancelling."
