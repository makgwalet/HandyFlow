// SC-4: why an invoice did or did not match its order and receipt, and a button to run the match again
// (for example after the missing goods receipt has been posted).
import { useQuery } from "@tanstack/react-query"
import { useState } from "react"
import { apiClient } from "../../api/client"
import { exceptionLabel, canRematch, splitExceptions, type MatchException } from "./scmMatch"

const fmt = (n: number | null | undefined) => (n == null ? "—" : Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 }))
const msg = (e: unknown, f: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || f

export default function InvoiceMatchPanel({ invoiceId, status, onRematched }: {
  invoiceId: string; status: string; onRematched: (inv: unknown) => void
}) {
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState("")
  const q = useQuery<MatchException[]>({
    queryKey: ["scm-invoice-exceptions", invoiceId],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/supply-chain/supplier-invoices/${invoiceId}/match-exceptions`); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
    staleTime: 15_000,
  })
  const { open, resolved } = splitExceptions(q.data ?? [])

  const rematch = async () => {
    setErr(""); setBusy(true)
    try {
      const r = await apiClient.post(`/api/v1/supply-chain/supplier-invoices/${invoiceId}/rematch`, {})
      onRematched(r.data?.data ?? r.data)
      await q.refetch()
    } catch (e) { setErr(msg(e, "The match could not be run again.")) } finally { setBusy(false) }
  }

  if (q.isLoading) return null
  if (open.length === 0 && resolved.length === 0 && !canRematch(status)) return null
  return (
    <div style={{ marginBottom: 14, border: "1px solid var(--hf-border)", borderRadius: 9, padding: "10px 14px" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 6 }}>
        <div style={{ fontSize: 12, fontWeight: 700 }}>Match problems</div>
        {canRematch(status) && <button type="button" onClick={() => void rematch()} disabled={busy}>{busy ? "Matching…" : "Match again"}</button>}
      </div>
      {err && <div role="alert" style={{ color: "var(--hf-danger, #b00020)", fontSize: 12 }}>{err}</div>}
      {open.length === 0 && <div style={{ fontSize: 12, opacity: 0.7 }}>Nothing open.</div>}
      {open.map((x) => (
        <div key={x.id} style={{ fontSize: 12, marginBottom: 4 }}>
          <strong>{exceptionLabel(x.type)}</strong>: {x.message}
          {x.expectedValue != null && x.actualValue != null && <span style={{ opacity: 0.7 }}> (expected {fmt(x.expectedValue)}, invoice {fmt(x.actualValue)})</span>}
        </div>
      ))}
      {resolved.length > 0 && <div style={{ fontSize: 11, opacity: 0.6, marginTop: 6 }}>{resolved.length} earlier problem{resolved.length === 1 ? "" : "s"} resolved</div>}
    </div>
  )
}
