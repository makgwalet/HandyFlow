// Wording for who looks after a client, and for the adviser-access switch. The server decides who may see what; this is only text.

export interface Person { id: string; name: string }

/** The adviser's name for a client row, "No adviser" when none is set, or a short note when the name cannot be looked up. */
export function adviserLabel(adviserId: string | null | undefined, people: Person[]): string {
  if (!adviserId) return "No adviser"
  return people.find(p => p.id === adviserId)?.name ?? "Another user"
}

/** What adviser access does once switched on, with the number of clients that no one looks after yet. */
export function adviserScopeNote(on: boolean, unassigned: number): string {
  if (!on) return "Everyone with access to this module sees every client."
  const base = "Admins see every client. Everyone else sees only the clients they look after, and their policies and invoices."
  if (unassigned <= 0) return base
  return `${base} ${unassigned} ${unassigned === 1 ? "client has" : "clients have"} no adviser yet, so only admins can see ${unassigned === 1 ? "it" : "them"}.`
}
