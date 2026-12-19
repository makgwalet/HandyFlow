// Wording for branches. The server decides who may see what; this is only text and small helpers.

export interface IdPair { id: string; branchLabelId: string | null }

/** What branch access does once switched on, with the number of clients that are in no branch yet. */
export function branchScopeNote(on: boolean, clientsWithoutBranch: number): string {
  if (!on) return "Everyone with access to this module sees every client, whichever branch they are in."
  const base = "Admins and anyone given the 'see all clients' permission see every client. Everyone else sees only the clients in their own branch. A person with no branch sees no clients."
  if (clientsWithoutBranch <= 0) return base
  return `${base} ${clientsWithoutBranch} ${clientsWithoutBranch === 1 ? "client is" : "clients are"} in no branch yet, so only admins and see-all holders can see ${clientsWithoutBranch === 1 ? "it" : "them"}.`
}

/** The branch's name for a row, "No branch" when none is set, or a short note when the branch was retired. */
export function branchName(branchId: string | null | undefined, branches: { id: string; name: string }[]): string {
  if (!branchId) return "No branch"
  return branches.find(b => b.id === branchId)?.name ?? "Retired branch"
}

/** Turns the server's [{key, branchLabelId}] rows into a lookup. */
export function branchMap(rows: { clientId?: string; userId?: string; branchLabelId: string | null }[]): Record<string, string | null> {
  const out: Record<string, string | null> = {}
  for (const r of rows) out[(r.clientId ?? r.userId) as string] = r.branchLabelId
  return out
}

/** A request body: an empty choice means "take them out of their branch". */
export function branchRequest(choice: string) {
  return { branchLabelId: choice === "" ? null : choice }
}
