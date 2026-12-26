// src/navigation/moduleRules.ts
//
// Which modules the tenant has, as plain rules (module seam step 1). Mirrors
// platform billing/ModuleRules.java; keep the two lists the same.
//  - ALWAYS_ON: shared platform services, plus AP, Projects and Auditor
//    (decision M5: platform services). Accountant was one until patch 1025.
//  - FREE_CORE: Customers/CRM, Catalogue, Invoicing, free with any paid module
//    (decision M1). The API refuses with 402 if the subscription has lapsed,
//    so the web shows them always, as it already did for CRM and Catalogue.
//  - anything else: on when GET /api/v1/billing/modules/mine lists it as accessible.

export const ALWAYS_ON: readonly string[] = [
  'approvals', 'capture', 'notifications', 'audit-trail', 'documents', 'evidence', 'secure-access',
  'webhooks', 'bank-accounts',
  'ap', 'projects', 'auditor',
]

export const FREE_CORE: readonly string[] = ['crm', 'customers', 'catalogue', 'invoicing']

export interface TenantModule { moduleKey: string; accessible: boolean }

export function normaliseModuleKey(key: string | null | undefined): string | null {
  const k = (key ?? '').trim().toLowerCase()
  return k === '' ? null : k
}

/** True when the tenant has the module, given the /modules/mine rows. */
export function isModuleOn(key: string | null | undefined, rows: readonly TenantModule[]): boolean {
  const k = normaliseModuleKey(key)
  if (k === null) return false
  if (ALWAYS_ON.includes(k) || FREE_CORE.includes(k)) return true
  return rows.some(r => r.accessible && normaliseModuleKey(r.moduleKey) === k)
}
