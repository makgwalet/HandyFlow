// Wording and checks for renewals, the yearly increase and the billing run. The server decides everything; this keeps a person
// from sending a number it will refuse and words what came back.

/** The text typed for the yearly increase: blank means none. */
export function escalationProblem(text: string): string | null {
  const t = text.trim()
  if (t === "") return null
  const n = Number(t.replace(",", "."))
  if (!Number.isFinite(n)) return "Type the increase as a number, for example 7.5"
  if (n < 0) return "The yearly increase cannot be less than zero"
  if (n > 100) return "The yearly increase cannot be more than 100%"
  return null
}

export function toPercent(text: string): number {
  const t = text.trim()
  return t === "" ? 0 : Number(t.replace(",", "."))
}

export interface RaiseProblem { eventId: string; client: string | null; agreement: string | null; message: string }
export interface RaiseResult { raised: number; failed: number; problems: RaiseProblem[] }
export interface RunResult { agreements: number; renewed: number; billsMade: number; failed: number }

const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`

export function raiseSummary(r: RaiseResult): string {
  if (r.raised === 0 && r.failed === 0) return "Nothing was due."
  const done = r.raised > 0 ? `${plural(r.raised, "draft invoice was", "draft invoices were")} raised. Review and issue them in Invoicing.` : "No invoices were raised."
  return r.failed > 0 ? `${done} ${plural(r.failed, "bill needs", "bills need")} attention.` : done
}

export function runSummary(r: RunResult): string {
  const parts = [`${plural(r.agreements, "active agreement", "active agreements")} checked`, `${plural(r.renewed, "renewed", "renewed")}`, `${plural(r.billsMade, "new bill", "new bills")} made`]
  if (r.failed > 0) parts.push(`${r.failed} could not be done`)
  return parts.join(", ") + "."
}

/** One line about renewals on an agreement, or null when it is not set to renew and never has. */
export function renewalLine(autoRenew: boolean, renewals: number, lastRenewedOn: string | null, escalationPercent: number): string | null {
  if (!autoRenew && renewals === 0) return null
  const increase = escalationPercent > 0 ? `${escalationPercent}% added at each renewal` : "no increase at renewal"
  const done = renewals > 0 ? `Renewed ${plural(renewals, "time", "times")}${lastRenewedOn ? `, last on ${lastRenewedOn}` : ""}` : "Not renewed yet"
  return `${done}; ${increase}`
}
