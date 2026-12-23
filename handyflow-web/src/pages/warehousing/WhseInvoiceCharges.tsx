// src/pages/warehousing/WhseInvoiceCharges.tsx
//
// The activity charges behind an invoice's handling fee ("why is this on my invoice"). Read only.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { card, ErrorLine, Modal } from "./whseUi"
import { ChargeLine, type ChargeRow } from "./WhseActivityBillingTab"

export default function WhseInvoiceCharges({ invoiceId, invoiceNumber, onClose }: { invoiceId: string; invoiceNumber: string; onClose: () => void }) {
  const q = useQuery<ChargeRow[]>({
    queryKey: ["whse-invoice-charges", invoiceId],
    queryFn: async () => (await apiClient.get(`/api/v1/warehousing/billing-invoices/${invoiceId}/activity-charges`)).data,
  })
  const rows = q.data ?? []
  const total = Math.round(rows.reduce((s, r) => s + Math.round(r.amount * 100), 0)) / 100
  return (
    <Modal title={`Charges on ${invoiceNumber}`} onClose={onClose} width={640}>
      {q.isLoading && <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>}
      {q.isError && <ErrorLine error={q.error} fallback="Couldn't load the charges." />}
      {q.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No activity charges are on this invoice.</p>}
      {rows.length > 0 && (
        <>
          <div style={{ ...card, overflow: "hidden" }}>{rows.map((c, i) => <ChargeLine key={c.id} c={c} first={i === 0} />)}</div>
          <p style={{ fontSize: 12.5, margin: "8px 0 0", textAlign: "right" }}>Total <strong>{new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(total)}</strong></p>
        </>
      )}
    </Modal>
  )
}
