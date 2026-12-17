// Who may use which farm: the pure parts of the owner's panel. The server decides; this only builds what is sent and what is shown.
export interface FarmAccess { userId: string; restricted: boolean; farmIds: string[] }
export interface FarmAccessRequest { restricted: boolean; farmIds: string[] }

/** Only an owner (AGRICULTURE_ADMIN) sets farm access; the server asks for the same. */
export function canSetFarmAccess(permissions: readonly string[] | null | undefined): boolean {
  return !!permissions && permissions.includes("AGRICULTURE_ADMIN")
}

/** Adds the farm when it is not there, removes it when it is. Never repeats a farm. */
export function toggleFarm(ids: readonly string[], farmId: string): string[] {
  return ids.includes(farmId) ? ids.filter(i => i !== farmId) : [...ids, farmId]
}

/**
 * What to send. "Every farm" sends no list. "Only these" sends the ticked farms, limited to farms that are still active in the list the
 * screen shows, so a farm that was deactivated since is not sent (the server would refuse it).
 */
export function buildRequest(restricted: boolean, ticked: readonly string[], activeFarmIds: readonly string[]): FarmAccessRequest {
  if (!restricted) return { restricted: false, farmIds: [] }
  return { restricted: true, farmIds: ticked.filter(id => activeFarmIds.includes(id)) }
}

/** True when what is on screen differs from what is saved. */
export function isChanged(saved: FarmAccess | null | undefined, restricted: boolean, ticked: readonly string[]): boolean {
  if (!saved) return false
  if (saved.restricted !== restricted) return true
  if (!restricted) return false
  const a = [...saved.farmIds].sort(), b = [...ticked].sort()
  return a.length !== b.length || a.some((v, i) => v !== b[i])
}

/** One line for the panel: what the user can use now. */
export function describeAccess(access: FarmAccess | null | undefined, farmNames: Readonly<Record<string, string>>): string {
  if (!access || !access.restricted) return "Every farm"
  if (access.farmIds.length === 0) return "No farms"
  return access.farmIds.map(id => farmNames[id] ?? "A farm that is no longer active").join(", ")
}
