// A4: where the invoice for one sale on account stands, read from Invoicing when asked. Nothing is stored here.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { statusSummary, type AccountInvoiceStatus } from "./posAccountInvoices.logic"

export function PosSaleInvoice({ saleId, money }: { saleId: string; money: (n: number) => string }) {
  const can = usePermission("POS_MANAGE")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [line, setLine] = useState<string | null>(null)
  if (!can) return null
  async function check() {
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get(`/api/v1/pos/transactions/${saleId}/invoice`)
      setLine(statusSummary((r.data?.data ?? r.data) as AccountInvoiceStatus, money))
    } catch (e) {
      setLine(null)
      setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not read the invoice.")
    } finally { setBusy(false) }
  }
  return (
    <div style={{ fontSize: 12, marginRight: 'auto' }}>
      <button type="button" onClick={check} disabled={busy}>{busy ? "Reading…" : "Invoice status"}</button>
      {line && <span role="status" style={{ marginLeft: 8 }}>{line}</span>}
      {error && <span role="alert" style={{ marginLeft: 8, color: "#b91c1c" }}>{error}</span>}
    </div>
  )
}
