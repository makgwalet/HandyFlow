// Pure helpers for the possible-duplicates screen.

export interface DupCase { id: string; caseNumber: string; customerId: string | null; debtorName: string; email: string | null; phone: string | null; status: string; outstanding: number }
export interface DupGroup { cases: DupCase[]; reasons: string[]; strong: boolean; combinedOutstanding: number }
export interface Overview { groups: DupGroup[]; totalGroups: number; truncated: boolean }

const REASON_TEXT: Record<string, string> = { CUSTOMER: "same customer", EMAIL: "same email", PHONE: "same phone number", NAME: "same name" }

/** "Same email, same phone number", in a fixed order so the text does not jump around. */
export function reasonText(reasons: string[]): string {
  const order = ["CUSTOMER", "EMAIL", "PHONE", "NAME"]
  const parts = order.filter(r => reasons.includes(r)).map(r => REASON_TEXT[r])
  if (parts.length === 0) return ""
  const s = parts.join(", ")
  return s.charAt(0).toUpperCase() + s.slice(1)
}

export const strengthLabel = (g: Pick<DupGroup, "strong">) => (g.strong ? "Likely the same debtor" : "Same name only, check before acting")

export function summaryText(o: Overview, shown: number): string {
  if (o.totalGroups === 0) return "No open cases look like duplicates."
  const base = `${o.totalGroups} group${o.totalGroups === 1 ? "" : "s"} of cases may be the same debtor.`
  return o.truncated ? `${base} Showing the first ${shown}.` : base
}
