// Which legal entities and business units a universe item or an engagement covers. The server checks everything; this helps fill the lists in.

export interface Pick { legalEntityId: string; businessUnitId: string | null }
export interface Line { legalEntityId: string; legalName: string; businessUnitId: string | null; businessUnitName: string | null }
export type Mode = "ASSIGNED" | "GROUP_WIDE" | "UNASSIGNED"

export const MODE_LABEL: Record<Mode, string> = { ASSIGNED: "Specific entities", GROUP_WIDE: "Group-wide", UNASSIGNED: "Not assigned yet" }

const same = (a: Pick, b: Pick) => a.legalEntityId === b.legalEntityId && a.businessUnitId === b.businessUnitId
export const has = (picks: Pick[], p: Pick) => picks.some(x => same(x, p))

/** Tick or untick one line. Ticking a whole entity takes away its separate unit lines; ticking a unit takes away the whole-entity line, so the list says one thing. */
export function toggle(picks: Pick[], p: Pick): Pick[] {
  if (has(picks, p)) return picks.filter(x => !same(x, p))
  const rest = picks.filter(x => x.legalEntityId !== p.legalEntityId || (p.businessUnitId !== null && x.businessUnitId !== null) )
  const cleaned = p.businessUnitId === null ? picks.filter(x => x.legalEntityId !== p.legalEntityId) : rest.filter(x => !(x.legalEntityId === p.legalEntityId && x.businessUnitId === null))
  return [...cleaned, p]
}

export const toPicks = (lines: Line[]): Pick[] => lines.map(l => ({ legalEntityId: l.legalEntityId, businessUnitId: l.businessUnitId }))

export function lineText(l: Line): string { return l.businessUnitName ? `${l.legalName} · ${l.businessUnitName}` : `${l.legalName} (whole entity)` }

/** The first thing wrong with what is about to be saved, or null. */
export function problem(mode: Mode, picks: Pick[]): string | null {
  if (mode === "ASSIGNED" && picks.length === 0) return "Tick at least one legal entity, or choose group-wide."
  return null
}

/** The picks to send for a mode: only the specific-entities mode carries any. */
export const picksFor = (mode: Mode, picks: Pick[]): Pick[] => (mode === "ASSIGNED" ? picks : [])

export const sameSet = (a: Pick[], b: Pick[]) => a.length === b.length && a.every(x => has(b, x))
