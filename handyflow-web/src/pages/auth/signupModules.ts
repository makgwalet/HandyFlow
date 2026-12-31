// src/pages/auth/signupModules.ts — which modules the sign-up page offers. Names, texts, prices and whether a module is still sold all come from the server
// (GET /api/v1/billing/modules). Never put one here: that is how the page came to show old prices (C8).
import type { CatalogueModule } from '../../navigation/moduleCatalogue'

export const soldModules = (catalogue: CatalogueModule[]) => catalogue.filter(m => m.kind === 'SOLD')

/** The suggested ones in the server's order, and the others as they came. A suggestion that is not sold any more is left out. */
export function sortForBusiness(sold: CatalogueModule[], suggested: string[]) {
  return { fits: suggested.flatMap(k => sold.filter(m => m.key === k)), others: sold.filter(m => !suggested.includes(m.key)) }
}

/** "Customers, Catalogue and Invoices" */
export function coreNames(catalogue: CatalogueModule[] | undefined): string {
  const n = (catalogue ?? []).filter(m => m.kind === 'CORE').map(m => m.shortName)
  return n.length === 0 ? 'The basics' : n.length === 1 ? n[0] : `${n.slice(0, -1).join(', ')} and ${n[n.length - 1]}`
}

export const priceLabel = (price: number | string, free = false) => free ? 'Free' : Number(price) > 0 ? `R ${Number(price).toLocaleString('en-ZA')} a month excl. VAT after the trial` : 'Price to be confirmed'

export const sizeLabel = (band: string) => band === '1' ? 'Only me' : band.endsWith('+') ? `More than ${band.slice(0, -1)}` : band.replace('-', '–')

export const emailLooksRight = (s: string) => /^[^@\s]+@[^@\s]+\.[^@\s.]{2,}$/.test(s.trim())
