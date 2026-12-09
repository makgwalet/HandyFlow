// Pure helpers for the agency allocation screen. The proposal itself is worked out on the server.
export interface AllocRow { accountId: string; debtorName: string; accountReference: string | null; balance: number; collectorId: string | null; collectorName: string | null }
export interface CollectorLoad { id: string; name: string; openAccounts: number; openBalance: number; eligible: boolean }
export interface AllocPreview { rows: AllocRow[]; collectors: CollectorLoad[]; unassigned: number; truncated: boolean; problem: string | null }

/** How many of the proposed accounts each collector would receive, in the order of the collector list. */
export function incoming(p: AllocPreview): { id: string; name: string; before: number; add: number; after: number }[] {
  return p.collectors.filter(c => c.eligible).map(c => {
    const add = p.rows.filter(r => r.collectorId === c.id).length
    return { id: c.id, name: c.name, before: c.openAccounts, add, after: c.openAccounts + add }
  })
}

export function summarySentence(p: AllocPreview | undefined): string {
  if (!p) return ""
  if (p.problem) return p.problem
  if (p.unassigned === 0) return "Every open account already has a collector."
  const proposed = p.rows.filter(r => r.collectorId).length
  return `${p.unassigned} account${p.unassigned === 1 ? " has" : "s have"} no collector. ${proposed} ${proposed === 1 ? "is" : "are"} proposed below${p.truncated ? " (the largest first; apply again for the rest)" : ""}.`
}

export const excludedNames = (p: AllocPreview) => p.collectors.filter(c => !c.eligible).map(c => c.name)
