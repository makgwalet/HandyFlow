import type { Totals } from './cart'

export interface PriceCartResponse { subtotal: number | string; discount: number | string; vat: number | string; total: number | string; vatLabel?: string | null }

/** The server's answer when there is one, otherwise the till's own figures. Never a mix of the two. */
export function chooseTotals(local: Totals, server: PriceCartResponse | null | undefined): Totals & { fromServer: boolean } {
  if (!server) return { ...local, fromServer: false }
  return { subtotal: Number(server.subtotal), discount: Number(server.discount), vat: Number(server.vat), total: Number(server.total), fromServer: true }
}
