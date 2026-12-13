// Who is named on a confidential contract, as the screen edits it.
export interface ConfidentialityView { confidential: boolean; creator: string | null; named: string[]; canChange: boolean }

/** Adds or removes one person from the named list, never listing the creator (who always has access) twice. */
export function toggleNamed(named: string[], userId: string, creator: string | null): string[] {
  if (userId === creator) return named
  return named.includes(userId) ? named.filter(x => x !== userId) : [...named, userId]
}

/** What the card says about who can open the contract. */
export function accessSummary(v: ConfidentialityView, nameOf: (id: string) => string): string {
  if (!v.confidential) return 'Everyone with access to contracts can open this contract.'
  const people = [v.creator, ...v.named].filter((x): x is string => !!x).map(nameOf)
  const list = people.length ? people.join(', ') : 'no one yet'
  return `Only ${list}, and people who look after confidential contracts, can open this contract.`
}
