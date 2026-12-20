// Till slip printing (POS-3a, audit F1). The old Print button called window.print() on the whole app. This builds a
// small, escaped slip and prints only that, in a hidden frame (the same idea the gift-card slip uses).

export interface SlipData {
  tenantName?: string | null
  tenantAddress?: string | null
  tenantVatNumber?: string | null
  transactionNumber?: string | null
  createdAt?: string | null
  cashierName?: string | null
  customerName?: string | null
  items?: { itemName?: string | null; qty?: number | string | null; lineTotal?: number | null }[] | null
  subtotal?: number | null
  discountAmount?: number | null
  vatAmount?: number | null
  paymentMethod?: string | null
  changeGiven?: number | null
  totalAmount?: number | null
}

export function esc(s: unknown): string {
  return String(s ?? "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;")
}

const money = (n: number | null | undefined) => "R" + (Number(n ?? 0)).toFixed(2)

/** A standalone 80 mm slip. Everything typed by a person (item, customer, cashier, business name) is escaped. */
export function slipHtml(d: SlipData): string {
  const row = (l: string, r: string, bold = false) =>
    `<div class="r${bold ? " b" : ""}"><span>${l}</span><span>${r}</span></div>`
  const lines = (d.items ?? []).map((i) => row(`${esc(i.itemName)} &times;${esc(i.qty)}`, money(i.lineTotal))).join("")
  const when = d.createdAt ? esc(new Date(d.createdAt).toLocaleString("en-ZA")) : ""
  return `<!doctype html><html><head><meta charset="utf-8"><title>Receipt ${esc(d.transactionNumber)}</title>
<style>
@page { size: 80mm auto; margin: 4mm }
body { font: 12px/1.5 monospace; width: 72mm; margin: 0 auto; color: #000 }
.c { text-align: center } .r { display: flex; justify-content: space-between } .b { font-weight: 700; font-size: 14px }
hr { border: 0; border-top: 1px dashed #000; margin: 6px 0 }
</style></head><body>
<div class="c b">${esc(d.tenantName)}</div>
${d.tenantAddress ? `<div class="c">${esc(d.tenantAddress)}</div>` : ""}
${d.tenantVatNumber ? `<div class="c">VAT: ${esc(d.tenantVatNumber)}</div>` : ""}
<hr>
<div>No: ${esc(d.transactionNumber)}</div>
<div>Date: ${when}</div>
${d.cashierName ? `<div>Cashier: ${esc(d.cashierName)}</div>` : ""}
${d.customerName ? `<div>Customer: ${esc(d.customerName)}</div>` : ""}
<hr>${lines}<hr>
${row("Subtotal", money(d.subtotal))}
${(d.discountAmount ?? 0) > 0 ? row("Discount", "-" + money(d.discountAmount)) : ""}
${row("VAT", money(d.vatAmount))}
${row("Payment", esc(d.paymentMethod))}
${(d.changeGiven ?? 0) > 0 ? row("Change", money(d.changeGiven)) : ""}
${row("TOTAL", money(d.totalAmount), true)}
</body></html>`
}

/** Print only the slip: write it into a hidden frame, print that frame, remove it. */
export function printSlip(d: SlipData): void {
  const frame = document.createElement("iframe")
  frame.setAttribute("aria-hidden", "true")
  frame.style.cssText = "position:fixed;right:0;bottom:0;width:0;height:0;border:0"
  document.body.appendChild(frame)
  const doc = frame.contentDocument
  const win = frame.contentWindow
  if (!doc || !win) { frame.remove(); return }
  doc.open(); doc.write(slipHtml(d)); doc.close()
  const done = () => { setTimeout(() => frame.remove(), 500) }
  win.addEventListener("afterprint", done)
  setTimeout(() => { win.focus(); win.print() }, 50)
}
