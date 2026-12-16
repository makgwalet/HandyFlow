// How a sale was paid, one line per tender. Shown on the receipt only when the business keeps payment records
// and this sale has some (older sales have none, so nothing is shown for them).

export interface PaymentRow {
  id: string
  direction: "SALE" | "REFUND"
  method: string
  amount: number
  amountTendered: number | null
  change: number
  providerRef: string | null
  status: "CONFIRMED" | "FAILED" | "REVERSED"
}

const money = (n: number) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

export default function PosPaymentsList({ rows }: { rows: PaymentRow[] }) {
  if (!rows || rows.length === 0) return null
  return (
    <div aria-label="Payments" style={{ borderTop: "1px dashed var(--hf-border-strong)", paddingTop: 8, marginTop: 8 }}>
      {rows.map((p) => (
        <div key={p.id} style={{ display: "flex", justifyContent: "space-between", opacity: p.status === "REVERSED" ? 0.55 : 1 }}>
          <span>
            {p.direction === "REFUND" ? "Refunded to " : "Paid by "}{p.method}
            {p.providerRef ? ` (${p.providerRef})` : ""}
            {p.status === "REVERSED" ? " — reversed" : ""}
            {p.status === "FAILED" ? " — failed" : ""}
          </span>
          <span>{p.direction === "REFUND" ? "-" : ""}{money(p.amount)}</span>
        </div>
      ))}
    </div>
  )
}
