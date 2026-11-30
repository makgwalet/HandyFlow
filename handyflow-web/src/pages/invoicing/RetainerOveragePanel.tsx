// src/pages/invoicing/RetainerOveragePanel.tsx
//
// Under a retainer's hours: the hours used beyond the commitment that no invoice covers yet, a button that drafts an invoice for them at
// the retainer's rate, and the overage invoices already made. The draft is reviewed and issued like any other invoice.
import { useState } from "react"
import { Link, useNavigate } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { fmtR } from "./billing.logic"
import { apiMessage } from "./queries"
import { createLabel, hasOverageToShow, hoursText, isOverageView, type OverageView } from "./retainerOverage.logic"
import { Btn, Notice } from "./ui"

export default function RetainerOveragePanel({ invoiceId }: { invoiceId: string }) {
  const qc = useQueryClient()
  const navigate = useNavigate()
  const canCreate = usePermission("INVOICE_CREATE")
  const [err, setErr] = useState("")
  const { data } = useQuery<OverageView | null>({
    queryKey: ["retainer-overage", invoiceId],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/invoices/${invoiceId}/overage`); const b = r.data?.data ?? r.data; return isOverageView(b) ? b : null },
  })
  const make = useMutation({
    mutationFn: async () => { const r = await apiClient.post(`/api/v1/invoicing/invoices/${invoiceId}/overage-invoice`); return (r.data?.data ?? r.data) as { id: string } },
    onSuccess: inv => { setErr(""); qc.invalidateQueries({ queryKey: ["retainer-overage", invoiceId] }); qc.invalidateQueries({ queryKey: ["invoices"] }); navigate(`/invoices/${inv.id}`) },
    onError: e => setErr(apiMessage(e, "The overage invoice could not be drafted.")),
  })
  if (!data || !hasOverageToShow(data)) return null
  const label = createLabel(data)
  return (
    <div style={{ marginTop: 14 }} aria-label="Hours over the retainer">
      {data.unbilled > 0 && (
        <Notice tone={data.problem ? "info" : "warn"}>
          {hoursText(data.unbilled)}h used beyond the commitment {data.billed > 0 ? "and not yet billed" : "and not billed"}
          {data.ratePerHour ? <> — {fmtR(data.amountExVat)} before VAT at {fmtR(data.ratePerHour)}/hr.</> : "."}
          {data.problem ? <> {data.problem}</> : null}
        </Notice>
      )}
      {label && canCreate && (
        <div style={{ marginTop: 10 }}><Btn variant="primary" disabled={make.isPending} onClick={() => make.mutate()}>{make.isPending ? "Drafting..." : label}</Btn></div>
      )}
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginTop: 8 }}>{err}</div>}
      {data.invoices.length > 0 && (
        <div style={{ marginTop: 12, fontSize: 13 }}>
          <div style={{ fontWeight: 700, marginBottom: 4 }}>Overage invoices</div>
          {data.invoices.map(o => (
            <div key={o.invoiceId} style={{ display: "flex", justifyContent: "space-between", gap: 10, padding: "3px 0" }}>
              <span><Link to={`/invoices/${o.invoiceId}`}>{o.invoiceNumber}</Link> · {hoursText(o.hours)}h · {o.status.toLowerCase().replace(/_/g, " ")}</span>
              <span>{fmtR(o.total)}</span>
            </div>))}
        </div>
      )}
    </div>
  )
}
