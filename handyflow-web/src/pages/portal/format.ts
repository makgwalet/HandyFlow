// src/pages/portal/format.ts — amounts, dates and states the way the portals write them.
export const rand = (n: number | null | undefined) => n == null ? '—' : new Intl.NumberFormat('en-ZA', { style: 'currency', currency: 'ZAR' }).format(n)
export const day = (d: string | null | undefined) => d ? new Date(d.length === 10 ? `${d}T00:00:00` : d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'
/** PARTIALLY_RECEIVED becomes "Partially received". */
export const words = (s: string) => { const t = s.replace(/_/g, ' ').toLowerCase(); return t.charAt(0).toUpperCase() + t.slice(1) }
