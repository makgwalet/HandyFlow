// Supplier portal: see the RFQs you were invited to, quote, revise, withdraw or decline.
import { useState } from "react"
import { Link, useParams } from "react-router-dom"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { supplierPortalApiClient as api } from "../../api/supplierPortal.client"
import { ChevronRight } from "lucide-react"
import { portalError } from "../../api/portalClient"
import { EmptyState } from "../../components/ui/EmptyState"
import { ErrorState } from "../../components/ui/ErrorState"
import { Skeleton } from "../../components/ui/Skeleton"
import { PortalFrame } from "../portal/PortalFrame"
import { quoteProblem, quoteBody, quoteTotals, type QuoteForm } from "../supply-chain/scmOps"
import { quoteStatusText } from "../supply-chain/scmLimits"
import { fmtR, fmtDate } from "../supply-chain/scm.shared"

const input: React.CSSProperties = { width: "100%", padding: "10px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box" }
const label: React.CSSProperties = { fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5, display: "block" }
const btn: React.CSSProperties = { padding: "10px 16px", borderRadius: 8, border: "none", background: "var(--hf-accent-solid-strong)", color: "var(--hf-text-on-solid)", fontSize: 13.5, fontWeight: 700, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-sunken)", color: "var(--hf-text)", border: "1px solid var(--hf-border)" }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 16, padding: "clamp(16px, 3vw, 24px)" }
const BACK = { label: "All requests", to: "/supplier-portal" }
const msg = (e: any, d: string) => e?.response?.data?.message ?? d

interface Summary { rfqId: string; buyerName: string; supplierName: string; rfqNumber: string; title: string; status: string; closesAt: string | null; openForQuotes: boolean; currency: string; requiredByDate: string | null; invitationStatus: string; quotationStatus: string | null; myLandedCost: number | null }

export function SupplierPortalHomePage() {
  const q = useQuery({ queryKey: ["supplier-portal-rfqs"], queryFn: () => api.get("/api/v1/supplier/portal/rfqs").then(r => r.data as Summary[]) })
  const rows = q.data ?? []
  return <PortalFrame width={960}>
    <div className="hf-portal-head"><h1>Requests for quotation</h1><p>What you are invited to quote for.</p></div>
    {q.isLoading ? <Skeleton shape="rows" /> : q.isError ? <ErrorState title="Your requests could not be loaded" text={portalError(q.error)} onRetry={() => void q.refetch()} />
      : rows.length === 0 ? <div className="hf-portal-card"><EmptyState title="No requests yet" text="You get an email when a buyer invites you to quote." /></div>
      : <ul className="hf-portal-pick">{rows.map(r => (
        <li key={r.rfqId}><Link to={`/supplier-portal/rfqs/${r.rfqId}`} className={r.openForQuotes ? undefined : "closed"}>
          <span className="text"><strong>{r.rfqNumber} · {r.title}</strong>
            <span>{r.buyerName}{r.supplierName ? ` · quoting as ${r.supplierName}` : ""}</span>
            <span>{r.closesAt ? `Closes ${fmtDate(r.closesAt)}` : "No closing date"}</span>
            <span className="say">{quoteStatusText(r.invitationStatus, r.quotationStatus, r.openForQuotes)}{r.myLandedCost != null && r.quotationStatus === "SUBMITTED" ? ` · ${fmtR(r.myLandedCost)}` : ""}</span></span>
          <ChevronRight size={18} aria-hidden="true" />
        </Link></li>))}</ul>}
  </PortalFrame>
}

interface RfqLine { id: string; lineNumber: number; itemName: string; description: string | null; quantity: number }
interface MyQuote { id: string; status: string; quoteReference: string | null; validUntil: string | null; leadTimeDays: number | null; warrantyMonths: number | null; paymentTermsDays: number | null; deliveryCost: number; otherCharges: number; notes: string | null; hasFile: boolean; fileName: string | null; landedCost: number
  lines: { rfqLineId: string; noBid: boolean; qtyOffered: number | null; unitPrice: number | null; discountPct: number | null }[] }
interface Detail { summary: Summary; description: string | null; lines: RfqLine[]; myQuotation: MyQuote | null; declineReason: string | null }

function initialForm(d: Detail): QuoteForm & { notes: string } {
  const q = d.myQuotation && d.myQuotation.status === "SUBMITTED" ? d.myQuotation : null
  return {
    supplierId: "self", quoteReference: q?.quoteReference ?? "", validUntil: q?.validUntil ?? "", leadTimeDays: q?.leadTimeDays != null ? String(q.leadTimeDays) : "",
    warrantyMonths: q?.warrantyMonths != null ? String(q.warrantyMonths) : "", paymentTermsDays: q?.paymentTermsDays != null ? String(q.paymentTermsDays) : "",
    deliveryCost: q ? String(q.deliveryCost) : "", otherCharges: q ? String(q.otherCharges) : "", notes: q?.notes ?? "",
    lines: d.lines.map(l => {
      const m = q?.lines.find(x => x.rfqLineId === l.id)
      return { rfqLineId: l.id, quantity: m?.qtyOffered != null ? String(m.qtyOffered) : String(l.quantity), unitPrice: m?.unitPrice != null ? String(m.unitPrice) : "", discountPct: m?.discountPct != null ? String(m.discountPct) : "", noBid: !!m?.noBid }
    }),
  } as QuoteForm & { notes: string }
}

export function SupplierPortalRfqPage() {
  const { rfqId = "" } = useParams(); const qc = useQueryClient()
  const key = ["supplier-portal-rfq", rfqId]
  const q = useQuery({ queryKey: key, queryFn: () => api.get(`/api/v1/supplier/portal/rfqs/${rfqId}`).then(r => r.data as Detail) })
  const [form, setForm] = useState<(QuoteForm & { notes: string }) | null>(null)
  const [err, setErr] = useState(""); const [ok, setOk] = useState(""); const [reason, setReason] = useState("")
  const d = q.data
  if (d && !form) setForm(initialForm(d))
  const done = (m: string) => ({ onSuccess: () => { setErr(""); setOk(m); setForm(null); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["supplier-portal-rfqs"] }) }, onError: (e: any) => { setOk(""); setErr(msg(e, "That did not work")) } })
  const submit = useMutation({ mutationFn: () => api.post(`/api/v1/supplier/portal/rfqs/${rfqId}/quotation`, { ...quoteBody(form!), supplierId: undefined, notes: form!.notes.trim() || null }), ...done("Your quotation was sent.") })
  const withdraw = useMutation({ mutationFn: () => api.post(`/api/v1/supplier/portal/rfqs/${rfqId}/quotation/withdraw`, { reason }), ...done("Your quotation was withdrawn.") })
  const decline = useMutation({ mutationFn: () => api.post(`/api/v1/supplier/portal/rfqs/${rfqId}/decline`, { reason }), ...done("You declined to quote.") })
  const attach = useMutation({ mutationFn: (f: File) => { const b = new FormData(); b.append("file", f); return api.post(`/api/v1/supplier/portal/rfqs/${rfqId}/quotation/file`, b, { headers: { "Content-Type": "multipart/form-data" } }) }, ...done("Document attached.") })

  if (q.isLoading) return <PortalFrame width={960} back={BACK}><Skeleton shape="page" /></PortalFrame>
  if (q.isError || !d || !form) return <PortalFrame width={960} back={BACK}><ErrorState title="This request could not be opened" text={portalError(q.error, "It may have been withdrawn.")} onRetry={() => void q.refetch()} /></PortalFrame>
  const s = d.summary; const open = s.openForQuotes; const mine = d.myQuotation; const live = mine?.status === "SUBMITTED"
  const totals = quoteTotals(form)
  const send = () => { const p = quoteProblem(form); if (p) { setErr(p); return } setErr(""); submit.mutate() }
  const set = (k: keyof QuoteForm, v: string) => setForm({ ...form, [k]: v } as typeof form)
  const setLine = (i: number, patch: Partial<QuoteForm["lines"][number]>) => setForm({ ...form, lines: form.lines.map((l, j) => j === i ? { ...l, ...patch } : l) })

  return <PortalFrame width={960} back={BACK}>
    <div style={card}>
      <h1 style={{ margin: 0, fontSize: 22 }}>{s.rfqNumber} · {s.title}</h1>
      <p style={{ fontSize: 13 }}>{s.buyerName} · {open ? (s.closesAt ? `Closes ${fmtDate(s.closesAt)}` : "Open") : "No longer open for quotations"}{s.requiredByDate ? ` · needed by ${fmtDate(s.requiredByDate)}` : ""} · {s.currency}</p>
      {d.description && <p style={{ fontSize: 13, whiteSpace: "pre-wrap" }}>{d.description}</p>}
      <p style={{ fontWeight: 600, fontSize: 13 }}>{quoteStatusText(s.invitationStatus, s.quotationStatus, open)}{d.declineReason ? `: ${d.declineReason}` : ""}</p>
      {err && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5 }}>{err}</p>}
      {ok && <p role="status" style={{ color: "var(--hf-success-text)", fontSize: 12.5 }}>{ok}</p>}

      <div className="hf-portal-scroll"><table style={{ width: "100%", minWidth: 640, borderCollapse: "collapse", fontSize: 13 }}>
        <thead><tr>{["Item", "Wanted", "No bid", "Your qty", "Unit price (ex VAT)", "Discount %"].map(h => <th key={h} style={{ textAlign: "left", padding: 6 }}>{h}</th>)}</tr></thead>
        <tbody>{d.lines.map((l, i) => { const f = form.lines[i]; return (
          <tr key={l.id} style={{ borderTop: "1px solid var(--hf-border)" }}>
            <td style={{ padding: 6 }}><strong>{l.itemName}</strong>{l.description && <div style={{ fontSize: 12 }}>{l.description}</div>}</td>
            <td style={{ padding: 6 }}>{l.quantity}</td>
            <td style={{ padding: 6 }}><input type="checkbox" aria-label={`No bid ${l.itemName}`} disabled={!open} checked={f.noBid} onChange={e => setLine(i, { noBid: e.target.checked })} /></td>
            <td style={{ padding: 6 }}><input style={input} aria-label={`Quantity ${l.itemName}`} disabled={!open || f.noBid} value={f.quantity} onChange={e => setLine(i, { quantity: e.target.value })} /></td>
            <td style={{ padding: 6 }}><input style={input} aria-label={`Unit price ${l.itemName}`} disabled={!open || f.noBid} value={f.unitPrice} onChange={e => setLine(i, { unitPrice: e.target.value })} /></td>
            <td style={{ padding: 6 }}><input style={input} aria-label={`Discount ${l.itemName}`} disabled={!open || f.noBid} value={f.discountPct} onChange={e => setLine(i, { discountPct: e.target.value })} /></td>
          </tr>) })}</tbody>
      </table></div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(150px, 1fr))", gap: 10, margin: "12px 0" }}>
        {([["quoteReference", "Your quote reference"], ["validUntil", "Valid until"], ["leadTimeDays", "Lead time (days) *"], ["warrantyMonths", "Warranty (months)"], ["paymentTermsDays", "Payment terms (days)"], ["deliveryCost", "Delivery (R, ex VAT)"], ["otherCharges", "Other charges (R)"]] as const).map(([k, l]) => (
          <div key={k}><label style={label}>{l}</label><input style={input} aria-label={l} type={k === "validUntil" ? "date" : "text"} disabled={!open} value={form[k]} onChange={e => set(k, e.target.value)} /></div>))}
      </div>
      <label style={label}>Notes to the buyer</label>
      <textarea style={{ ...input, minHeight: 60 }} disabled={!open} value={form.notes} onChange={e => setForm({ ...form, notes: e.target.value })} />
      <p style={{ fontSize: 13 }}>Subtotal {fmtR(totals.subtotal)} · with delivery and charges {fmtR(totals.landed)} (before VAT)</p>

      {open && <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}><button style={btn} disabled={submit.isPending} onClick={send}>{live ? "Send revised quotation" : "Submit quotation"}</button></div>}

      {live && open && (
        <div style={{ marginTop: 14, fontSize: 13 }}>
          {mine?.hasFile ? <>Document: {mine.fileName} · </> : null}
          <label style={{ cursor: "pointer", textDecoration: "underline" }}>{mine?.hasFile ? "Replace document" : "Attach your quote document"}
            <input type="file" hidden onChange={e => { const f = e.target.files?.[0]; if (f) attach.mutate(f) }} /></label>
        </div>)}

      {open && (live || s.invitationStatus !== "DECLINED") && (
        <div style={{ marginTop: 16, paddingTop: 12, borderTop: "1px solid var(--hf-border)" }}>
          <label style={label}>{live ? "Withdraw your quotation" : "Decline to quote"} (reason required)</label>
          <div style={{ display: "flex", gap: 8 }}>
            <input style={input} aria-label="Reason" value={reason} onChange={e => setReason(e.target.value)} />
            <button style={ghost} disabled={!reason.trim() || withdraw.isPending || decline.isPending} onClick={() => (live ? withdraw : decline).mutate()}>{live ? "Withdraw" : "Decline"}</button>
          </div>
        </div>)}
    </div>
  </PortalFrame>
}
