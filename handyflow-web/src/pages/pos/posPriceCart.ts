// T3: the till shows the server's totals for the cart. The browser's own sums are kept only as a fallback while the answer is on its way.

export interface PriceCartLine { catalogueItemId?: string | null; itemName: string; qty: number; unitPrice: number; discountPct: number; taxClass?: string }
export interface CartTotals { subtotal: number; discount: number; vat: number; total: number }
export interface PriceCartResponse { subtotal: number | string; discount: number | string; vat: number | string; total: number | string; vatLabel?: string | null }

/** The request body: just the lines, in the shape the sale uses. */
export function priceCartBody(cart: PriceCartLine[], saleDiscountPct = 0) {
  return {
    items: cart.map((c) => {
      const custom = !!c.catalogueItemId && c.catalogueItemId.startsWith("custom:")   // typed at the till: no catalogue id
      return { catalogueItemId: custom ? null : c.catalogueItemId || null, itemName: c.itemName, qty: c.qty, unitPrice: c.unitPrice, discountPct: c.discountPct, ...(custom ? { taxClass: c.taxClass || "STANDARD" } : {}) }
    }),
    ...(saleDiscountPct > 0 ? { transactionDiscountPct: saleDiscountPct } : {}),
  }
}

/** The server's answer when there is one, otherwise the local figures. Never mixes the two. */
export function chooseTotals(local: CartTotals, server: PriceCartResponse | null | undefined): CartTotals & { fromServer: boolean } {
  if (!server) return { ...local, fromServer: false }
  return { subtotal: Number(server.subtotal), discount: Number(server.discount), vat: Number(server.vat), total: Number(server.total), fromServer: true }
}

/** The label above the VAT figure: the server's, or plain "VAT" when it is not known (never a made-up rate). */
export function vatLabelFor(server: Pick<PriceCartResponse, "vatLabel"> | null | undefined): string {
  return server?.vatLabel || "VAT"
}
