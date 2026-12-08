// Fines and AARTO notices: the words, the form rules and the request bodies. Mirrors the server's checks so a mistake is caught before sending.
export const FINE_STATUSES = ["OPEN", "REPRESENTATION", "NOMINATED", "PAID", "CANCELLED"] as const
export const STATUS_LABEL: Record<string, string> = { OPEN: "Open", REPRESENTATION: "Representation lodged", NOMINATED: "Nominated to driver", PAID: "Paid", CANCELLED: "Cancelled" }
export const STAGE_LABEL: Record<string, string> = { INFRINGEMENT_NOTICE: "Infringement notice", COURTESY_LETTER: "Courtesy letter", ENFORCEMENT_ORDER: "Enforcement order" }
export const SOURCE_LABEL: Record<string, string> = { TRIP: "from the trip log", MANUAL: "chosen by you", NOMINATED: "nominated", NONE: "not known" }

export interface FineForm {
  vehicleId: string; driverId: string; noticeNumber: string; authority: string; aarto: boolean; offence: string; offenceAt: string
  location: string; penalty: string; discounted: string; servedOn: string; notes: string
}
export const emptyFine = (): FineForm => ({ vehicleId: "", driverId: "", noticeNumber: "", authority: "", aarto: true, offence: "", offenceAt: "", location: "", penalty: "", discounted: "", servedOn: "", notes: "" })

const blank = (v: string) => v.trim() === ""
const todayIso = () => new Date().toISOString().slice(0, 10)

/** The first thing wrong with a new fine, or null. `today` is yyyy-mm-dd (a parameter so tests need no clock). */
export function fineProblem(f: FineForm, today: string = todayIso()): string | null {
  if (!f.vehicleId) return "Choose the vehicle."
  if (blank(f.noticeNumber)) return "Enter the notice number."
  if (blank(f.offence)) return "Enter what the offence was."
  if (!f.offenceAt) return "Enter when the offence happened."
  const pen = Number(f.penalty)
  if (blank(f.penalty) || !Number.isFinite(pen) || pen <= 0) return "Enter the fine amount."
  if (!blank(f.discounted)) {
    const d = Number(f.discounted)
    if (!Number.isFinite(d) || d < 0) return "The discounted amount must be zero or more."
    if (d > pen) return "The discounted amount cannot be more than the fine."
  }
  if (!f.servedOn) return "Enter the date the notice was served on, or received by, the company."
  if (f.servedOn > today) return "The notice cannot have been served in the future."
  if (f.servedOn < f.offenceAt.slice(0, 10)) return "The notice cannot be served before the offence."
  return null
}

export const fineBody = (f: FineForm) => ({
  vehicleId: f.vehicleId, driverId: f.driverId || null, noticeNumber: f.noticeNumber.trim(), authority: blank(f.authority) ? null : f.authority.trim(), aarto: f.aarto,
  offence: f.offence.trim(), offenceAt: new Date(f.offenceAt).toISOString(), location: blank(f.location) ? null : f.location.trim(),
  penaltyAmount: Number(f.penalty), discountedAmount: blank(f.discounted) ? null : Number(f.discounted), servedOn: f.servedOn, notes: blank(f.notes) ? null : f.notes.trim(),
})

/** "Last day today", "5 days left to nominate or pay at the discount", "Passed 3 days ago". */
export function deadlineText(f: { dueBy: string | null; daysLeft: number | null; stage: string }): string {
  if (f.dueBy === null || f.daysLeft === null) return f.stage === "ENFORCEMENT_ORDER" ? "No time left to nominate or pay at a discount" : ""
  if (f.daysLeft === 0) return "Last day today"
  if (f.daysLeft > 0) return `${f.daysLeft} ${f.daysLeft === 1 ? "day" : "days"} left`
  return `Passed ${-f.daysLeft} ${f.daysLeft === -1 ? "day" : "days"} ago`
}
export const urgencyTone = (u: string): "bad" | "warn" | "ok" | "none" => (u === "PASSED" || u === "LAST_DAY" ? "bad" : u === "SOON" ? "warn" : u === "OK" ? "ok" : "none")

export const rand = (v: number | null | undefined) => (v === null || v === undefined ? "—" : `R ${v.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`)

/** Which actions the screen offers, from the server's list of allowed next statuses and the fine itself. */
export function actionsFor(f: { status: string; aarto: boolean; stage: string; nextStatuses: string[]; driverId: string | null }) {
  const live = f.status === "OPEN" || f.status === "REPRESENTATION"
  return {
    nominate: f.aarto && f.nextStatuses.includes("NOMINATED"),
    representation: f.nextStatuses.includes("REPRESENTATION"),
    reopen: f.status === "NOMINATED" || f.status === "REPRESENTATION",
    pay: f.nextStatuses.includes("PAID"),
    cancel: f.nextStatuses.includes("CANCELLED"),
    setDriver: live,
    stage: f.aarto && live && f.stage !== "ENFORCEMENT_ORDER",
    recovery: f.driverId !== null && f.status !== "CANCELLED" && f.status !== "NOMINATED",
  }
}
export const nextStages = (stage: string): string[] => (stage === "INFRINGEMENT_NOTICE" ? ["COURTESY_LETTER", "ENFORCEMENT_ORDER"] : stage === "COURTESY_LETTER" ? ["ENFORCEMENT_ORDER"] : [])
