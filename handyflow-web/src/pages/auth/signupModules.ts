// src/pages/auth/signupModules.ts — which modules the sign-up page offers. Names, texts, prices and whether a module is still sold all come from the server
// (GET /api/v1/billing/modules). Never put one here: that is how the page came to show old prices (C8).
import type { CatalogueModule } from '../../navigation/moduleCatalogue'

/** The free modules first, then the ones the server offers at sign-up. */
export const signupModules = (catalogue: CatalogueModule[] | undefined): CatalogueModule[] => {
  const offered = (catalogue ?? []).filter(m => m.atSignup && m.kind !== 'SERVICE')
  return [...offered.filter(isFree), ...offered.filter(m => !isFree(m))]
}

export const isFree = (m: Pick<CatalogueModule, 'kind'>) => m.kind === 'CORE'

/** "Customers, Catalogue and Invoices" */
export function names(modules: CatalogueModule[]): string {
  const n = modules.map(m => m.shortName)
  return n.length < 2 ? n.join('') : `${n.slice(0, -1).join(', ')} and ${n[n.length - 1]}`
}

/** "30-day " in front of a noun, or nothing while the length is not known. */
export function trialPrefix(catalogue: CatalogueModule[] | undefined): string {
  const days = catalogue?.[0]?.trialDays
  return days ? `${days}-day ` : ''
}

export const priceLabel = (price: number | string) => Number(price) > 0 ? `R ${Number(price).toLocaleString('en-ZA')}/mo excl. VAT after trial` : 'Price to be confirmed'
