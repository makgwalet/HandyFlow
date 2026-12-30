// src/navigation/modules.ts
//
// Where each module lives in the web: its route, and nothing else. The name, icon, colour and description come from the
// server (moduleCatalogue.ts); the sidebar, the switcher, the dashboard, sign-up and Billing all read them there.
import { ChartColumn, CreditCard, FileText, Settings, ShieldAlert } from 'lucide-react'
import type { ElementType } from 'react'
import { useTenantModules } from '../hooks/useModule'
import { FREE_CORE } from './moduleRules'
import { moduleIcon, moduleTone, readable, useModuleCatalogue, type Tone } from './moduleCatalogue'

export interface ModuleRoute {
  route: string
  /**
   * Extra path prefixes this module owns when they live outside its own route. Invoicing's
   * Recurring tab is at /recurring, so without this no sidebar item is highlighted there.
   */
  aliases?: string[]
}

export interface ModuleNavItem extends ModuleRoute {
  key: string
  icon: ElementType
  label: string
  /** One line of use, for the tiles on the dashboard. */
  summary?: string | null
  tone?: Tone
  /** Shown only to users holding this permission (workspace items; the API enforces it too). */
  permission?: string
}

/** True when `pathname` is `route` or anything beneath it. */
export const routeMatches = (pathname: string, route: string) =>
  pathname === route || pathname.startsWith(route + '/')

/** True when the path is inside the item's route or any of its aliases. */
export const isNavItemActive = (pathname: string, item: Pick<ModuleNavItem, 'route' | 'aliases'>) =>
  [item.route, ...(item.aliases ?? [])].some(r => routeMatches(pathname, r))

/** Every module with a page. scripts/check-navigation.mjs checks that each has a row in the catalogue, and each row a page. */
export const MODULE_ROUTES: Record<string, ModuleRoute> = {
  crm:          { route: '/customers' },
  invoicing:    { route: '/invoices',    aliases: ['/recurring'] },
  catalogue:    { route: '/catalogue' },
  security:     { route: '/security' },
  fuel:         { route: '/fuel' },
  facilities:   { route: '/facilities' },
  facilitiesmanagement: { route: '/facilitiesmanagement' },
  earthmoving:  { route: '/earthmoving' },
  property:     { route: '/property' },
  fleet:        { route: '/fleet' },
  hr:           { route: '/hr' },
  accounting:   { route: '/accounting' },
  bookings:     { route: '/bookings' },
  clinic:       { route: '/clinic' },
  events:       { route: '/events' },
  contracting:  { route: '/contracts' },
  expenses:     { route: '/expenses' },
  creative:     { route: '/creative' },
  desk:         { route: '/desk' },
  tasks:        { route: '/tasks' },
  marketing:    { route: '/marketing' },
  recruiter:    { route: '/recruiter' },
  pos:          { route: '/pos' },
  supply_chain: { route: '/supply-chain' },
  ap:           { route: '/ap' },
  accountant:   { route: '/accountant' },
  bookkeeping:  { route: '/bookkeeping' },
  legalpractice: { route: '/legal-practice' },
  insurance:    { route: '/insurance' },
  insurancebrokerage: { route: '/insurance-brokerage' },
  'internal-audit': { route: '/internal-audit' },
  agriculture:  { route: '/agriculture' },
  // Present on the dashboard but missing here until now, so they were absent
  // from the sidebar and the Ctrl+K switcher.
  collectionsagency:  { route: '/collections-agency' },
  warehousing:        { route: '/warehousing' },
  legalcompliance:    { route: '/legalcompliance' },
  compliancetender:   { route: '/compliancetender' },
  complianceservices: { route: '/complianceservices' },
  debtcollection:     { route: '/debtcollection' },
  projects:           { route: '/projects' },
  // Active catalogue modules that were on neither the dashboard nor the sidebar.
  training:           { route: '/training' },
  trainingprovider:   { route: '/training-provider' },
  // Routed in App.tsx and enforced by the backend (requireModule) but never registered here, so a
  // subscribed tenant could not reach them from the sidebar or Ctrl+K.
  bookingagency:      { route: '/booking-agency' },
  payrollbureau:      { route: '/payroll-bureau' },
  recruitmentagency:  { route: '/recruitment-agency' },
  externalaudit:      { route: '/external-audit' },
  auditpractice:      { route: '/auditor-practice' },
}

/** Always reachable regardless of subscription. */
export const WORKSPACE_NAV: Omit<ModuleNavItem, 'key'>[] = [
  { icon: FileText,   label: 'Quotes',   route: '/quotes'   },
  // The lists behind the figures, as files. Everybody has the page; what is on it follows from their rights.
  { icon: ChartColumn, label: 'Reports',  route: '/reports', aliases: ['/measures'] },
  { icon: CreditCard, label: 'Billing',  route: '/billing', permission: 'BILLING_READ' },
  { icon: Settings,   label: 'Settings', route: '/settings' },
  // A cross-module "needs attention" board, open to any signed-in user (the API only requires
  // authentication). It is not a subscribed module, so it lives here, not in MODULE_ROUTES.
  { icon: ShieldAlert, label: 'Control Exceptions', route: '/control-exceptions' },
  // Steps done by the only person who could (the sole-user rule); the API needs AUDIT_ADMIN.
  { icon: ShieldAlert, label: 'Sole-approver report', route: '/self-approvals', permission: 'AUDIT_ADMIN' },
]

/** Those that this person may open. */
export const workspaceFor = (permissions: string[] | undefined) => WORKSPACE_NAV.filter(w => !w.permission || (permissions ?? []).includes(w.permission))

/**
 * Core modules every tenant has, even if the billing API omits them: the free
 * core from moduleRules (decision M1 adds Invoicing, audit F9).
 */
const CORE_ALWAYS = FREE_CORE

/** What GET /billing/modules/mine says about a module besides its key: it also has the name of a module that is no longer sold. */
interface NamedModule { moduleKey: string; accessible: boolean; shortName?: string; summary?: string | null; icon?: string | null; colour?: string | null }

/**
 * Modules the tenant can open right now, core modules first. A module without a page is left out.
 * Empty until the names are known, so that no made-up name shows first; when the first try fails, the key stands in
 * until a later one works.
 */
export function useSubscribedModules(): { modules: ModuleNavItem[]; isLoading: boolean } {
  const { rows, isLoading } = useTenantModules()
  const { data: catalogue, isLoading: namesLoading, failureCount } = useModuleCatalogue()
  if (namesLoading && failureCount === 0) return { modules: [], isLoading: true }
  const accessible = (rows as NamedModule[]).filter(m => m.accessible)
  const keys = [...CORE_ALWAYS, ...accessible.map(m => m.moduleKey)].filter((k, i, arr) => MODULE_ROUTES[k] && arr.indexOf(k) === i)
  const modules = keys.map(key => {
    const about = catalogue?.find(c => c.key === key) ?? accessible.find(m => m.moduleKey === key)
    return { key, ...MODULE_ROUTES[key], label: about?.shortName ?? readable(key), summary: about?.summary, icon: moduleIcon(about?.icon), tone: moduleTone(about?.colour) }
  })
  return { modules, isLoading }
}

/** The module whose route the given path is inside, if any. */
export function activeModuleFor(pathname: string, modules: ModuleNavItem[]): ModuleNavItem | undefined {
  return modules.find(m => isNavItemActive(pathname, m))
}
