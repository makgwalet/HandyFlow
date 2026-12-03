/** Label for a branch: "Johannesburg (JHB)" when it has a code. */
export function branchLabel(b: { name: string; code?: string | null }): string {
  return b.code ? `${b.name} (${b.code})` : b.name
}

/** Whether a client passes the branch filter: "" all, "none" no branch, otherwise a branch id. */
export function passesBranchFilter(filter: string, clientBranchId: string | undefined): boolean {
  if (!filter) return true
  if (filter === "none") return !clientBranchId
  return clientBranchId === filter
}
