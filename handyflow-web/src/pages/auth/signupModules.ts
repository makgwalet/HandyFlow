// src/pages/auth/signupModules.ts — which modules the sign-up page offers. Prices, and whether a module is still sold, come from the server
// (GET /api/v1/billing/modules). Never put a price here: that is how the page came to show old ones (C8).

export interface CatalogueEntry { key: string; name: string; description: string; monthlyPrice: number | string; trialDays?: number }

export interface SignupModule { moduleKey: string; name: string; description: string; category: 'Core' | 'Industry' | 'Business'; monthlyPrice: number }

export const CORE_MODULES: SignupModule[] = [
  { moduleKey: 'crm',       name: 'CRM',       description: 'Customers & contacts', category: 'Core', monthlyPrice: 0 },
  { moduleKey: 'invoicing', name: 'Invoicing', description: 'Quotes & invoices',    category: 'Core', monthlyPrice: 0 },
  { moduleKey: 'catalogue', name: 'Catalogue', description: 'Products & services',  category: 'Core', monthlyPrice: 0 },
]
export const CORE_KEYS = CORE_MODULES.map(m => m.moduleKey)

const OFFERED: Omit<SignupModule, 'monthlyPrice'>[] = [
  { moduleKey: 'security',    name: 'Security',     description: 'Guards, sites & QR patrols',  category: 'Industry' },
  { moduleKey: 'fuel',        name: 'Fuel',         description: 'Tanks, dispatch & deliveries', category: 'Industry' },
  { moduleKey: 'earthmoving', name: 'Earthmoving',  description: 'Assets & operators',          category: 'Industry' },
  { moduleKey: 'property',    name: 'Property',     description: 'Units, leases & rent',        category: 'Industry' },
  { moduleKey: 'fleet',       name: 'Fleet',        description: 'Vehicles & trips',            category: 'Industry' },
  { moduleKey: 'clinic',      name: 'Clinic',       description: 'Patients & consultations',    category: 'Industry' },
  { moduleKey: 'hr',          name: 'HR & Payroll', description: 'Employees & pay runs',        category: 'Business' },
  { moduleKey: 'accounting',  name: 'Accounting',   description: 'Chart of accounts & reports', category: 'Business' },
  { moduleKey: 'bookings',    name: 'Bookings',     description: 'Appointments & scheduling',   category: 'Business' },
  { moduleKey: 'events',      name: 'Events',       description: 'Ticketing & QR check-in',     category: 'Business' },
  { moduleKey: 'expenses',    name: 'Expenses',     description: 'Staff expense claims',        category: 'Business' },
  { moduleKey: 'contracting', name: 'Contracting',  description: 'Contracts & OTP signing',     category: 'Business' },
]

/** Core modules plus the offered ones the server still sells, each with the server's price. */
export function signupModules(catalogue: CatalogueEntry[] | undefined): SignupModule[] {
  const priced = OFFERED.flatMap(m => {
    const entry = catalogue?.find(c => c.key === m.moduleKey)
    return entry ? [{ ...m, monthlyPrice: Number(entry.monthlyPrice) }] : []
  })
  return [...CORE_MODULES, ...priced]
}

/** "30-day " in front of a noun, or nothing while the length is not known. */
export function trialPrefix(catalogue: CatalogueEntry[] | undefined): string {
  const days = catalogue?.[0]?.trialDays
  return days ? `${days}-day ` : ''
}

export const priceLabel = (price: number) => price > 0 ? `R ${price.toLocaleString('en-ZA')}/mo after trial` : 'Price to be confirmed'
