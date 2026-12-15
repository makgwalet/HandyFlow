// src/pages/bookings/BookingMoney.tsx
//
// The money part of the booking drawer: link a customer, then raise a DRAFT invoice from a finished booking (or a no-show fee invoice).
// Nothing is issued here: the draft is reviewed and issued in Invoicing.
import { useState } from "react"
import { useMutation, useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { useBookingsAccess } from "./access"
import { failureText, feeValue, invoiceDone, moneyState } from "./money.logic"

interface Props {
  booking: { id: string; status: string; customerId?: string | null; invoiceId?: string | null; price?: number | null; clientName?: string }
  onChanged: () => void
}

const btn = (primary = false) => ({ padding: "7px 12px", borderRadius: 8, fontSize: 12, cursor: "pointer", border: primary ? "none" : "1px solid var(--hf-border)", background: primary ? "var(--hf-primary)" : "var(--hf-surface-muted)", color: primary ? "var(--hf-text-on-solid)" : "var(--hf-text-secondary)" }) as const

export default function BookingMoney({ booking, onChanged }: Props) {
  const { canBook } = useBookingsAccess()
  const canInvoice = usePermissions(["INVOICE_CREATE"])
  const [search, setSearch] = useState("")
  const [fee, setFee] = useState("")
  const [msg, setMsg] = useState(""); const [err, setErr] = useState("")
  const state = moneyState(booking)

  const found = useQuery<any[]>({
    queryKey: ["bookings-money-customer-search", search], enabled: state === "needsCustomer" && search.trim().length >= 2,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/crm/customers?search=${encodeURIComponent(search.trim())}&size=5`); return (r.data?.data?.content ?? r.data?.data ?? []) as any[] },
  })
  const link = useMutation({
    mutationFn: async (customerId: string) => apiClient.put(`/api/v1/bookings/${booking.id}/customer`, { customerId }),
    onSuccess: () => { setErr(""); setSearch(""); onChanged() },
    onError: e => setErr(failureText(e, "Could not link the customer. Please try again.")),
  })
  const invoice = useMutation({
    mutationFn: async () => {
      let body: any = {}
      if (state === "needsFee") { const f = feeValue(fee); if ("error" in f) throw new Error(f.error); body = { noShowFee: f.value } }
      return (await apiClient.post(`/api/v1/bookings/${booking.id}/invoice`, body)).data?.data
    },
    onSuccess: (d: any) => { setErr(""); setMsg(invoiceDone(d.invoiceNumber)); onChanged() },
    onError: (e: any) => setErr(e?.response ? failureText(e, "Could not create the invoice. Please try again.") : (e?.message ?? "Could not create the invoice.")),
  })

  if (state === "hidden" || !canBook) return null
  const box = { marginTop: 14, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10, fontSize: 13, color: "var(--hf-text)" } as const

  return (
    <div style={box}>
      {state === "invoiced" && <div>{msg || "A draft invoice has been raised for this booking. Find it in Invoicing."}</div>}
      {state === "noPrice" && <div style={{ color: "var(--hf-text-faint)" }}>This booking has no price, so there is nothing to invoice.</div>}
      {state === "needsCustomer" && (
        <div>
          <div style={{ marginBottom: 6 }}>To invoice this booking, link it to a customer.</div>
          <input value={search} onChange={e => setSearch(e.target.value)} placeholder={`Search customers${booking.clientName ? ` (e.g. ${booking.clientName.split(" ")[0]})` : ""}`}
            style={{ width: "100%", padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", background: "var(--hf-surface)", color: "var(--hf-text)" }} />
          {(found.data ?? []).map((c: any) => (
            <div key={c.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "6px 0", borderTop: "1px solid var(--hf-border)" }}>
              <span>{c.name}{c.email ? <span style={{ color: "var(--hf-text-faint)" }}> · {c.email}</span> : null}</span>
              <button type="button" style={btn()} disabled={link.isPending} onClick={() => link.mutate(c.id)}>Link</button>
            </div>
          ))}
          {search.trim().length >= 2 && !found.isFetching && (found.data ?? []).length === 0 && <div style={{ color: "var(--hf-text-faint)", marginTop: 6 }}>No customer found. Add them in CRM first.</div>}
        </div>
      )}
      {(state === "ready" || state === "needsFee") && (
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          {state === "needsFee" && (
            <>
              <span>No-show fee (R)</span>
              <input value={fee} onChange={e => { setFee(e.target.value); setErr("") }} inputMode="decimal" style={{ width: 100, padding: "6px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)" }} />
            </>
          )}
          {state === "ready" && <span>Raise a draft invoice for this booking.</span>}
          {canInvoice
            ? <button type="button" style={btn(true)} disabled={invoice.isPending} onClick={() => invoice.mutate()}>{invoice.isPending ? "Creating…" : "Create draft invoice"}</button>
            : <span style={{ color: "var(--hf-text-faint)" }}>You need permission to create invoices.</span>}
        </div>
      )}
      {err && <div role="alert" style={{ marginTop: 8, color: "var(--hf-danger-text)" }}>{err}</div>}
    </div>
  )
}
