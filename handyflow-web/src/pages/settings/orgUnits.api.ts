// src/pages/settings/orgUnits.api.ts — the branches, departments, teams and sites of the company, as one tree (server: OrgUnitController).
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

export type UnitType = 'BRANCH' | 'DEPARTMENT' | 'TEAM' | 'SITE'
export interface OrgUnit { id: string; parentId: string | null; entityId: string | null; type: UnitType; name: string; code: string | null; active: boolean; sources: string[]; people: number }
export interface SaveUnit { name: string; type?: UnitType; code: string | null; parentId: string | null; entityId: string | null; active: boolean }

export const UNIT_TYPE: Record<UnitType, string> = { BRANCH: 'Branch', DEPARTMENT: 'Department', TEAM: 'Team', SITE: 'Site' }
export const UNIT_SOURCE: Record<string, string> = { SECURITY_BRANCH: 'Security branch', INVOICE_BRANCH: 'Invoicing branch', ACCOUNTANT_BRANCH: 'Accountant branch', FUEL_DEPOT: 'Fuel depot' }

const PATH = '/api/v1/org-units'
export const orgUnitsKey = ['org-units'] as const
export const useOrgUnits = () => useQuery({ queryKey: orgUnitsKey, queryFn: async () => { const d = (await apiClient.get(PATH)).data; return (Array.isArray(d) ? d : []) as OrgUnit[] } })
export const orgUnitsApi = { create: (u: SaveUnit) => apiClient.post(PATH, u), update: (id: string, u: SaveUnit) => apiClient.put(`${PATH}/${id}`, u) }

/** The tree as lines, each under what it belongs to. A unit whose parent is not in the list stands at the top, so nothing gets lost. */
export function asLines(units: OrgUnit[]): { unit: OrgUnit; depth: number }[] {
  const ids = new Set(units.map(u => u.id)), under = new Map<string, OrgUnit[]>(), out: { unit: OrgUnit; depth: number }[] = []
  for (const u of units) { const p = u.parentId && ids.has(u.parentId) ? u.parentId : ''; under.set(p, [...(under.get(p) ?? []), u]) }
  const add = (parent: string, depth: number) => { for (const unit of under.get(parent) ?? []) { out.push({ unit, depth }); add(unit.id, depth + 1) } }
  add('', 0)
  return out
}

/** The unit and everything under it: where it cannot be moved to. */
export function withBelow(units: OrgUnit[], id: string): Set<string> {
  const out = new Set([id])
  for (let before = 0; before !== out.size;) { before = out.size; for (const u of units) if (u.parentId && out.has(u.parentId)) out.add(u.id) }
  return out
}

/** The chosen places as one text, because a form holds text; '' with `limited` off is the whole company. */
export const packPlaces = (ids: Iterable<string>) => [...ids].sort().join(' ')
export const unpackPlaces = (s: string) => s ? s.split(' ') : []
export const placesWrong = (v: { limited: boolean; places: string }) => v.limited && !v.places && 'Choose at least one branch or site, or the whole company.'
