// src/navigation/access.ts
//
// What GET /api/v1/me/access says the company may open now. The server decides and checks
// every request again; this only chooses which page to show.
import { MODULE_REGISTRY, isNavItemActive } from './modules'

export type AccountAccess = 'FULL' | 'READ_ONLY' | 'EXPORT_ONLY' | 'NONE'

export interface ModuleAccess {
  key: string
  /** False when the server would refuse this module today. True for a module that is only reported. */
  open: boolean
  readOnly: boolean
}

export interface MyAccess {
  state: string
  stateUntil?: string | null
  accountAccess: AccountAccess
  stagesOn: boolean
  modules: ModuleAccess[]
}

/** The module a page belongs to, or null for pages every company has (dashboard, billing, settings). */
export function moduleOfPath(pathname: string): string | null {
  return Object.entries(MODULE_REGISTRY).find(([, item]) => isNavItemActive(pathname, item))?.[0]
    ?? (pathname === '/quotes' || pathname.startsWith('/quotes/') ? 'invoicing' : null)
}

/**
 * The module that keeps this page closed, or null when it may be shown. A module the server
 * does not mention, or an answer that has not arrived, shows the page: the API still refuses.
 */
export function closedModule(pathname: string, access: MyAccess | undefined): string | null {
  const key = moduleOfPath(pathname)
  if (key === null || !access) return null
  return access.modules.find(m => m.key === key)?.open === false ? key : null
}
