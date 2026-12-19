// Wording and checks for leads and the pipeline. The server decides; this saves a round trip.
// A lead holds contact details and a short note only. Winning one creates a client from its name and contact details: no policy, no invoice.

export const LEAD_TYPES = [["INDIVIDUAL", "Individual"], ["COMMERCIAL", "Business"]] as const
export const LEAD_STATUS = [["OPEN", "Open"], ["WON", "Won"], ["LOST", "Lost"]] as const
export const STATUS_TONE: Record<string, "info" | "success" | "danger"> = { OPEN: "info", WON: "success", LOST: "danger" }

export function statusLabel(code: string): string {
  return LEAD_STATUS.find(([c]) => c === code)?.[1] ?? code
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export interface LeadForm { name: string; leadType: string; contactName: string; email: string; phone: string; source: string; interest: string; expectedPremium: string; notes: string }
export const emptyLead: LeadForm = { name: "", leadType: "INDIVIDUAL", contactName: "", email: "", phone: "", source: "", interest: "", expectedPremium: "", notes: "" }

/** The same checks the server makes. */
export function leadProblem(f: LeadForm): string | null {
  if (!f.name.trim()) return "Enter the name of the person or business"
  if (f.name.trim().length > 200) return "The name is too long"
  if (!LEAD_TYPES.some(([c]) => c === f.leadType)) return "Choose whether this is an individual or a business"
  const e = f.email.trim()
  if (e && (e.length > 200 || e.includes(" ") || e.indexOf("@") < 1 || e.indexOf("@") !== e.lastIndexOf("@") || e.indexOf(".", e.indexOf("@")) < 0)) return "Enter a valid email address"
  const p = f.phone.trim()
  if (p && (p.length > 30 || !/^[0-9+()\- ]+$/.test(p))) return "Enter a valid phone number"
  if (f.source.trim().length > 40) return "The source is too long"
  if (f.interest.trim().length > 200) return "What they are interested in is too long"
  if (f.notes.length > 1000) return "The notes are too long"
  if (looksLikeIdNumber(f.name) || looksLikeIdNumber(f.interest) || looksLikeIdNumber(f.notes)) return "Do not put identity numbers on a lead"
  if (f.expectedPremium.trim()) {
    const n = Number(f.expectedPremium)
    if (!Number.isFinite(n) || n < 0 || n > 1_000_000_000) return "Enter a premium of zero or more"
  }
  return null
}

export function leadRequest(f: LeadForm) {
  const t = (s: string) => s.trim() || null
  return {
    name: f.name.trim(), leadType: f.leadType, contactName: t(f.contactName), email: t(f.email), phone: t(f.phone), source: t(f.source),
    interest: t(f.interest), expectedPremium: f.expectedPremium.trim() ? Number(f.expectedPremium) : null, notes: t(f.notes),
  }
}

export function lostProblem(reason: string): string | null {
  const r = reason.trim()
  if (r.length < 3) return "Say why in a few words"
  if (r.length > 500) return "The reason is too long"
  if (looksLikeIdNumber(r)) return "Do not put identity numbers in a reason"
  return null
}

/** The line above the list. */
export function pipelineLine(rows: { status: string; expectedPremium: number | null }[]): string {
  const open = rows.filter(r => r.status === "OPEN")
  if (open.length === 0) return "No open leads."
  const total = open.reduce((s, r) => s + (r.expectedPremium ?? 0), 0)
  const n = `${open.length} open lead${open.length === 1 ? "" : "s"}`
  return total > 0 ? `${n}, about R ${total.toLocaleString("en-ZA", { maximumFractionDigits: 0 })} in expected premium.` : `${n}.`
}
