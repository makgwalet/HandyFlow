// src/pages/quotes-public/PublicQuotePage.tsx  (route: /q/:token, no login)
//
// What a client sees when they open the link in a quote email: the quote, a PDF to keep, and a way to accept
// (by typing their name) or decline (with an optional reason). The token in the link is the only credential.
import { useState } from "react"
import { useParams } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import axios from "axios"
import { CheckCircle, Download, XCircle } from "lucide-react"
import { fmtDate, fmtR } from "../invoicing/billing.logic"
import {
  MAX_NAME, MAX_REASON, bannerText, cleanName, failureMessage, nameError, quoteState, reasonError, showsVat, type PublicQuote,
} from "./publicQuote.logic"

// A client with no session: not the staff apiClient, whose interceptors redirect to login on 401/403.
const BASE = import.meta.env.VITE_API_URL || "http://localhost:8080"
const publicApi = axios.create({ baseURL: BASE, headers: { "Content-Type": "application/json" } })

const ink = "var(--hf-text-primary)"
const muted = "var(--hf-text-secondary)"
const card = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 24 } as const
const input = { width: "100%", padding: "10px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 15, boxSizing: "border-box", background: "var(--hf-surface)", color: ink } as const
const button = (primary: boolean) => ({
  display: "inline-flex", alignItems: "center", gap: 8, padding: "10px 18px", borderRadius: 8, fontSize: 14, fontWeight: 600, cursor: "pointer",
  border: primary ? "none" : "1px solid var(--hf-border)", background: primary ? "var(--hf-brand, #0F5E9C)" : "var(--hf-surface)", color: primary ? "#fff" : ink,
}) as const
const BANNER_BG = { ok: "#E6F4EA", warn: "#FFF4E0", bad: "#FDECEA", info: "#EAF1FB" } as const

export function PublicQuotePage() {
  const { token } = useParams<{ token: string }>()
  const qc = useQueryClient()
  const key = ["public-quote", token]
  const [name, setName] = useState("")
  const [declining, setDeclining] = useState(false)
  const [reason, setReason] = useState("")
  const [error, setError] = useState("")

  const { data: quote, isLoading, isError, error: loadError } = useQuery<PublicQuote>({
    queryKey: key, enabled: !!token, retry: false,
    queryFn: async () => { const r = await publicApi.get(`/api/v1/portal/quotes/${token}`); return r.data?.data ?? r.data },
  })

  const done = (data: PublicQuote) => { setError(""); qc.setQueryData(key, data) }
  const accept = useMutation({
    mutationFn: async () => { const r = await publicApi.post(`/api/v1/portal/quotes/${token}/accept`, { name: cleanName(name) }); return (r.data?.data ?? r.data) as PublicQuote },
    onSuccess: done, onError: e => setError(failureMessage(e)),
  })
  const decline = useMutation({
    mutationFn: async () => { const r = await publicApi.post(`/api/v1/portal/quotes/${token}/reject`, { reason: reason.trim() || null }); return (r.data?.data ?? r.data) as PublicQuote },
    onSuccess: done, onError: e => setError(failureMessage(e)),
  })

  const shell = (children: React.ReactNode) => (
    <div data-theme="light" style={{ minHeight: "100vh", background: "var(--hf-bg, #F5F6F8)", padding: "32px 16px" }}>
      <div style={{ maxWidth: 760, margin: "0 auto", display: "grid", gap: 16 }}>{children}</div>
    </div>
  )

  if (isLoading) return shell(<div style={{ ...card, textAlign: "center", color: muted }}>Loading your quote…</div>)
  if (isError || !quote) {
    return shell(<div style={{ ...card, textAlign: "center" }}><h1 style={{ fontSize: 20, margin: "0 0 8px", color: ink }}>We couldn't open this quote</h1><p style={{ margin: 0, color: muted }}>{failureMessage(loadError)}</p></div>)
  }

  const state = quoteState(quote)
  const banner = bannerText(quote)
  const vat = showsVat(quote)
  const nameProblem = nameError(name)
  const reasonProblem = reasonError(reason)
  const busy = accept.isPending || decline.isPending

  return shell(<>
    <div style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 16, flexWrap: "wrap" }}>
        <div>
          <div style={{ fontSize: 13, color: muted }}>Quote from</div>
          <h1 style={{ fontSize: 24, margin: "2px 0 0", color: ink }}>{quote.companyName}</h1>
        </div>
        <div style={{ textAlign: "right" }}>
          <div style={{ fontSize: 13, color: muted }}>Quote</div>
          <div style={{ fontSize: 18, fontWeight: 700, color: ink }}>{quote.quoteNumber}</div>
          {quote.expiresAt && <div style={{ fontSize: 13, color: muted }}>Valid until {fmtDate(quote.expiresAt)}</div>}
        </div>
      </div>
      {quote.clientName && <p style={{ margin: "16px 0 0", color: ink }}>Prepared for <strong>{quote.clientName}</strong></p>}
      {quote.title && <p style={{ margin: "4px 0 0", color: muted }}>{quote.title}</p>}
    </div>

    {banner && <div role="status" style={{ background: BANNER_BG[banner.tone], borderRadius: 10, padding: "12px 16px", color: ink, fontSize: 14 }}>{banner.text}</div>}

    <div style={{ ...card, padding: 0, overflowX: "auto" }}>
      <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
        <thead>
          <tr style={{ textAlign: "left", color: muted, fontSize: 12, textTransform: "uppercase" }}>
            <th style={{ padding: "14px 16px" }}>Description</th><th style={{ padding: "14px 8px", textAlign: "right" }}>Qty</th>
            <th style={{ padding: "14px 8px", textAlign: "right" }}>Unit price</th><th style={{ padding: "14px 16px", textAlign: "right" }}>Amount</th>
          </tr>
        </thead>
        <tbody>
          {quote.lineItems.map((l, i) => (
            <tr key={i} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
              <td style={{ padding: "12px 16px", color: ink }}>{l.description}</td>
              <td style={{ padding: "12px 8px", textAlign: "right", color: muted, whiteSpace: "nowrap" }}>{l.quantity}{l.unit ? ` ${l.unit}` : ""}</td>
              <td style={{ padding: "12px 8px", textAlign: "right", color: muted, whiteSpace: "nowrap" }}>{fmtR(l.unitPrice)}</td>
              <td style={{ padding: "12px 16px", textAlign: "right", color: ink, whiteSpace: "nowrap" }}>{fmtR(l.lineTotal)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div style={{ borderTop: "1px solid var(--hf-border)", padding: "12px 16px", display: "grid", gap: 4, justifyContent: "end" }}>
        <div style={{ display: "flex", justifyContent: "space-between", gap: 32, color: muted }}><span>{vat ? "Subtotal (excl. VAT)" : "Subtotal"}</span><span>{fmtR(quote.subtotal)}</span></div>
        {vat && <div style={{ display: "flex", justifyContent: "space-between", gap: 32, color: muted }}><span>VAT</span><span>{fmtR(quote.vatTotal)}</span></div>}
        <div style={{ display: "flex", justifyContent: "space-between", gap: 32, fontWeight: 700, fontSize: 18, color: ink }}><span>Total</span><span>{fmtR(quote.total)}</span></div>
      </div>
    </div>

    {quote.notes && <div style={card}><div style={{ fontSize: 12, color: muted, textTransform: "uppercase", marginBottom: 6 }}>Notes</div><p style={{ margin: 0, color: ink, whiteSpace: "pre-wrap" }}>{quote.notes}</p></div>}

    {state === "open" && (
      <div style={card}>
        {!declining ? (<>
          <h2 style={{ fontSize: 16, margin: "0 0 4px", color: ink }}>Accept this quote</h2>
          <p style={{ margin: "0 0 12px", color: muted, fontSize: 14 }}>Type your full name to accept. {quote.companyName} will be told straight away.</p>
          <label htmlFor="accept-name" style={{ fontSize: 13, color: muted }}>Your full name</label>
          <input id="accept-name" style={input} value={name} maxLength={MAX_NAME + 20} autoComplete="name" onChange={e => setName(e.target.value)} />
          {error && <p role="alert" style={{ color: "#B42318", fontSize: 14 }}>{error}</p>}
          <div style={{ display: "flex", gap: 12, marginTop: 16, flexWrap: "wrap" }}>
            <button style={{ ...button(true), opacity: nameProblem || busy ? 0.5 : 1 }} disabled={!!nameProblem || busy} onClick={() => accept.mutate()}><CheckCircle size={16} />Accept quote</button>
            <button style={button(false)} disabled={busy} onClick={() => { setDeclining(true); setError("") }}><XCircle size={16} />Decline</button>
          </div>
        </>) : (<>
          <h2 style={{ fontSize: 16, margin: "0 0 4px", color: ink }}>Decline this quote</h2>
          <label htmlFor="decline-reason" style={{ fontSize: 13, color: muted }}>Reason (optional)</label>
          <textarea id="decline-reason" rows={3} style={input} value={reason} onChange={e => setReason(e.target.value)} />
          <div style={{ fontSize: 12, color: reasonProblem ? "#B42318" : muted }}>{reasonProblem ?? `${reason.trim().length}/${MAX_REASON}`}</div>
          {error && <p role="alert" style={{ color: "#B42318", fontSize: 14 }}>{error}</p>}
          <div style={{ display: "flex", gap: 12, marginTop: 16, flexWrap: "wrap" }}>
            <button style={{ ...button(true), opacity: reasonProblem || busy ? 0.5 : 1 }} disabled={!!reasonProblem || busy} onClick={() => decline.mutate()}>Decline quote</button>
            <button style={button(false)} disabled={busy} onClick={() => { setDeclining(false); setError("") }}>Back</button>
          </div>
        </>)}
      </div>
    )}

    <div style={{ display: "flex", justifyContent: "space-between", gap: 16, flexWrap: "wrap", fontSize: 13, color: muted }}>
      <a href={`${BASE}/api/v1/portal/quotes/${token}/pdf`} target="_blank" rel="noopener noreferrer" style={{ color: "inherit", display: "inline-flex", gap: 6, alignItems: "center" }}><Download size={14} />Download PDF</a>
      <span>{[quote.contactEmail, quote.contactPhone].filter(Boolean).join(" · ")}</span>
    </div>
  </>)
}
