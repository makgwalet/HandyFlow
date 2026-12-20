// PDF of a sale or refund from the till (POS-4): a till slip, receipt, tax invoice or credit note, chosen by the server from the
// business's VAT status and the amount. A tax invoice over R5 000 needs the buyer's name and address, typed here and not stored.

import { useState } from "react"
import { apiClient } from "../../api/client"

export const FULL_INVOICE_OVER = 5000

export default function PosDocumentButtons({ transactionId, total, vatRegistered }: { transactionId: string; total: number; vatRegistered?: boolean }) {
  const needsBuyer = vatRegistered !== false && Math.abs(total) > FULL_INVOICE_OVER
  const [name, setName] = useState("")
  const [address, setAddress] = useState("")
  const [vat, setVat] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [mailOpen, setMailOpen] = useState(false)
  const [to, setTo] = useState("")
  const [sent, setSent] = useState<string | null>(null)

  const download = async (format: "A4" | "SLIP") => {
    setBusy(true); setError(null)
    try {
      const params: Record<string, string> = { format }
      if (name.trim()) params.buyerName = name.trim()
      if (address.trim()) params.buyerAddress = address.trim()
      if (vat.trim()) params.buyerVat = vat.trim()
      const res = await apiClient.get(`/api/v1/pos/transactions/${transactionId}/pdf`, { params, responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" }))
      window.open(url, "_blank", "noopener")
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch (e) {
      setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "The PDF could not be made.")
    } finally { setBusy(false) }
  }

  const email = async () => {
    setBusy(true); setError(null); setSent(null)
    try {
      await apiClient.post(`/api/v1/pos/transactions/${transactionId}/pdf/email`, {
        to: to.trim(), format: "A4", buyerName: name.trim() || null, buyerAddress: address.trim() || null, buyerVat: vat.trim() || null,
      })
      setSent(`Sent to ${to.trim()}`); setTo(""); setMailOpen(false)
    } catch (e) {
      setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "The email could not be sent.")
    } finally { setBusy(false) }
  }

  return (
    <div style={{ marginTop: 10, fontSize: 12 }}>
      {needsBuyer && (
        <div style={{ display: "grid", gap: 4, marginBottom: 6 }}>
          <div style={{ opacity: 0.7 }}>Over R5 000 a tax invoice must show the buyer.</div>
          <input aria-label="Buyer name" placeholder="Buyer name" value={name} onChange={(e) => setName(e.target.value)} />
          <input aria-label="Buyer address" placeholder="Buyer address" value={address} onChange={(e) => setAddress(e.target.value)} />
          <input aria-label="Buyer VAT number" placeholder="Buyer VAT number (if registered)" value={vat} onChange={(e) => setVat(e.target.value)} />
        </div>
      )}
      <div style={{ display: "flex", gap: 8 }}>
        <button type="button" disabled={busy} onClick={() => download("A4")}>PDF (A4)</button>
        <button type="button" disabled={busy} onClick={() => download("SLIP")}>PDF (slip)</button>
        <button type="button" disabled={busy} onClick={() => setMailOpen((o) => !o)}>Email…</button>
      </div>
      {mailOpen && (
        <div style={{ display: "flex", gap: 6, marginTop: 6 }}>
          <input aria-label="Email address" type="email" placeholder="Customer's email address" value={to} maxLength={254}
            onChange={(e) => setTo(e.target.value)} style={{ flex: 1 }} />
          <button type="button" disabled={busy || !/^[^@\s,;<>"]+@[^@\s,;<>"]+\.[^@\s,;<>"]+$/.test(to.trim())} onClick={email}>Send</button>
        </div>
      )}
      {sent && <div role="status" style={{ color: "#2e7d32", marginTop: 4 }}>{sent}</div>}
      {error && <div role="alert" style={{ color: "#b00020", marginTop: 4 }}>{error}</div>}
    </div>
  )
}
