// The tenant's rent account in the portal: balance, statement and receipts, deposit, notices to read, maintenance requests, own details.
// After the lease ends everything can still be read and downloaded; actions are switched off (server enforces it too).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { propPortalClient } from "../../api/propertyPortal.client"
import { downloadFile } from "../agriculture/agDownload"
import { toast, errorMessage } from "../../store/toast.store"
import { money, day } from "../property/format"
import PhotoStrip from "../property/PhotoStrip"
import { maintenancePaths } from "../../api/propertyInspections.api"
import PropPortalRequests from "./PropPortalRequests"

const B = (id: string) => `/api/v1/property/portal/leases/${id}`
const unwrap = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

interface Tx { id: string; type: string; chargeType: string | null; date: string; dueDate: string | null; description: string | null; amount: number; owing: number | null; reversed: boolean; invoiceNumber: string | null; runningBalance: number }
interface Account { balance: number; overdue: number; credit: number; rows: Tx[] }
interface Landlord { name: string; phone: string | null; email: string | null; readOnly: boolean }
interface Notice { id: string; type: string; number: string; givenOn: string; termEnd: string | null; effectiveDate: string | null; proposedRent: number | null; details: string | null; acknowledgedAt: string | null }
interface Req { id: string; title: string; description: string | null; category: string; urgent: boolean; status: string; staffNote: string | null; createdAt: string }
interface Deposit { held: number; interest: number; status: string; refundDeadline: string | null; settlement: { refunded: number } | null }

const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "14px 16px", marginBottom: 12 }
const h: React.CSSProperties = { fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase", letterSpacing: 0.4, margin: "24px 0 10px" }
const btn: React.CSSProperties = { padding: "9px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 13, fontWeight: 600, cursor: "pointer", minHeight: 40 }
const inp: React.CSSProperties = { width: "100%", padding: "10px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 15, boxSizing: "border-box", background: "var(--hf-surface)" }
const linkBtn: React.CSSProperties = { border: "none", background: "none", color: "var(--hf-accent-text)", fontWeight: 600, cursor: "pointer", fontSize: 12, padding: "6px 4px", minHeight: 32 }

export function usePortalAccount(leaseId: string) {
  return useQuery<Account>({ queryKey: ["prop-portal-account", leaseId], queryFn: async () => unwrap<Account>(await propPortalClient.get(`${B(leaseId)}/account`)) })
}

export default function PropPortalAccount({ leaseId, depositAmount }: { leaseId: string; depositAmount: number }) {
  const { data: acc, isError } = usePortalAccount(leaseId)
  const { data: landlord } = useQuery<Landlord>({ queryKey: ["prop-portal-landlord", leaseId], queryFn: async () => unwrap<Landlord>(await propPortalClient.get(`${B(leaseId)}/landlord`)) })
  const readOnly = landlord?.readOnly ?? false
  return (
    <div>
      {readOnly && <div role="status" style={{ ...card, background: "var(--hf-info-soft)", borderColor: "var(--hf-info-border)", color: "var(--hf-info-text)", fontSize: 13 }}>This lease has ended. You can still read and download your documents, but you can no longer make changes or send requests.</div>}
      <div style={h}>Your account</div>
      {isError && <p style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>We could not load your account. Please try again later.</p>}
      {acc && <AccountView leaseId={leaseId} acc={acc} />}
      {depositAmount > 0 && <DepositView leaseId={leaseId} />}
      <Notices leaseId={leaseId} readOnly={readOnly} />
      <Maintenance leaseId={leaseId} readOnly={readOnly} />
      <PropPortalRequests leaseId={leaseId} readOnly={readOnly} />
      <Details leaseId={leaseId} readOnly={readOnly} landlord={landlord} />
    </div>
  )
}

function AccountView({ leaseId, acc }: { leaseId: string; acc: Account }) {
  const [all, setAll] = useState(false)
  const rows = [...acc.rows].reverse()
  const shown = all ? rows : rows.slice(0, 8)
  return (
    <>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(2, 1fr)", gap: 10, marginBottom: 12 }}>
        <div style={card}><div style={{ fontSize: 11, fontWeight: 600, color: "var(--hf-text-faint)" }}>BALANCE</div>
          <div style={{ fontSize: 20, fontWeight: 800, color: acc.balance > 0 ? "var(--hf-danger-text)" : "var(--hf-success-text-strong)" }}>{money(acc.balance)}</div>
          <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{acc.balance > 0 ? (acc.overdue > 0 ? `${money(acc.overdue)} is overdue` : "Not yet due") : acc.balance < 0 ? "You are in credit" : "All paid up"}</div></div>
        <div style={card}><div style={{ fontSize: 11, fontWeight: 600, color: "var(--hf-text-faint)" }}>STATEMENT</div>
          <button style={{ ...btn, marginTop: 6 }} onClick={() => downloadFile(`${B(leaseId)}/statement/pdf`, {}, "Statement.pdf")}>Download PDF</button></div>
      </div>
      {rows.length === 0 ? <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Nothing on your account yet.</p> : shown.map(r => (
        <div key={r.id} style={{ ...card, padding: "10px 14px", marginBottom: 6, opacity: r.reversed ? 0.55 : 1 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 8, fontSize: 13 }}>
            <span><strong>{r.description ?? (r.type === "RECEIPT" ? "Payment received" : r.type === "CHARGE" ? "Charge" : r.type)}</strong>{r.reversed && " (reversed)"}</span>
            <span style={{ fontWeight: 700, whiteSpace: "nowrap" }}>{r.type === "CHARGE" ? money(r.amount) : `-${money(r.amount)}`}</span>
          </div>
          <div style={{ display: "flex", justifyContent: "space-between", fontSize: 12, color: "var(--hf-text-faint)", flexWrap: "wrap" }}>
            <span>{day(r.date)}{r.type === "CHARGE" && r.dueDate ? ` · due ${day(r.dueDate)}` : ""}{r.type === "CHARGE" && !r.reversed && (r.owing ?? 0) > 0 ? ` · ${money(r.owing)} still owing` : ""}</span>
            <span>
              {r.type === "CHARGE" && !r.reversed && <button style={linkBtn} onClick={() => downloadFile(`${B(leaseId)}/charges/${r.id}/invoice/pdf`, {}, "Invoice.pdf")}>Invoice</button>}
              {r.type === "RECEIPT" && !r.reversed && <button style={linkBtn} onClick={() => downloadFile(`${B(leaseId)}/receipts/${r.id}/pdf`, {}, "Receipt.pdf")}>Receipt</button>}
            </span>
          </div>
        </div>))}
      {rows.length > 8 && <button style={linkBtn} onClick={() => setAll(!all)}>{all ? "Show fewer" : `Show all ${rows.length}`}</button>}
    </>
  )
}

function DepositView({ leaseId }: { leaseId: string }) {
  const { data: d } = useQuery<Deposit>({ queryKey: ["prop-portal-deposit", leaseId], queryFn: async () => unwrap<Deposit>(await propPortalClient.get(`${B(leaseId)}/deposit`)) })
  if (!d) return null
  return (
    <>
      <div style={h}>Your deposit</div>
      <div style={card}>
        <div style={{ fontSize: 13 }}>Held for you: <strong>{money(d.held)}</strong> · Interest so far: <strong>{money(d.interest)}</strong></div>
        {d.settlement && <div style={{ fontSize: 13, marginTop: 4 }}>Refunded to you: <strong>{money(d.settlement.refunded)}</strong></div>}
        {d.refundDeadline && !d.settlement && <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 4 }}>Refund due by {day(d.refundDeadline)}</div>}
        <button style={{ ...btn, marginTop: 8 }} onClick={() => downloadFile(`${B(leaseId)}/deposit/pdf`, {}, "Deposit statement.pdf")}>Deposit statement (PDF)</button>
      </div>
    </>
  )
}

const NOTICE: Record<string, string> = { CPA_EXPIRY: "Your lease is ending", BREACH: "Notice of breach" }

function Notices({ leaseId, readOnly }: { leaseId: string; readOnly: boolean }) {
  const qc = useQueryClient()
  const { data = [] } = useQuery<Notice[]>({ queryKey: ["prop-portal-notices", leaseId], queryFn: async () => unwrap<Notice[]>(await propPortalClient.get(`${B(leaseId)}/notices`)) })
  const ack = useMutation({ mutationFn: (id: string) => propPortalClient.post(`${B(leaseId)}/notices/${id}/acknowledge`), onSuccess: () => qc.invalidateQueries({ queryKey: ["prop-portal-notices", leaseId] }), onError: e => toast.error(errorMessage(e)) })
  if (data.length === 0) return null
  return (
    <>
      <div style={h}>Notices</div>
      {data.map(n => (
        <div key={n.id} style={card}>
          <div style={{ fontSize: 14, fontWeight: 700 }}>{NOTICE[n.type] ?? "Notice"}</div>
          <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{n.number} · {day(n.givenOn)}</div>
          {n.type === "CPA_EXPIRY" && <div style={{ fontSize: 13, marginTop: 4 }}>Lease ends {day(n.termEnd)}{n.proposedRent != null && `. Rent offered if you renew: ${money(n.proposedRent)}`}</div>}
          {n.type === "BREACH" && <div style={{ fontSize: 13, marginTop: 4 }}>{n.details} Please put this right by <strong>{day(n.effectiveDate)}</strong>.</div>}
          <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
            <button style={btn} onClick={() => downloadFile(`${B(leaseId)}/notices/${n.id}/pdf`, {}, "Notice.pdf")}>Read the notice (PDF)</button>
            {n.acknowledgedAt ? <span style={{ fontSize: 12, alignSelf: "center", color: "var(--hf-success-text-strong)" }}>You confirmed you read this on {day(n.acknowledgedAt)}</span>
              : <button style={btn} disabled={readOnly || ack.isPending} onClick={() => ack.mutate(n.id)}>I have read this</button>}
          </div>
        </div>))}
    </>
  )
}

const STATUS: Record<string, string> = { OPEN: "Received", IN_PROGRESS: "Being dealt with", DONE: "Done", CANCELLED: "Cancelled" }

function Maintenance({ leaseId, readOnly }: { leaseId: string; readOnly: boolean }) {
  const qc = useQueryClient()
  const { data = [] } = useQuery<Req[]>({ queryKey: ["prop-portal-maint", leaseId], queryFn: async () => unwrap<Req[]>(await propPortalClient.get(`${B(leaseId)}/maintenance`)) })
  const [open, setOpen] = useState(false); const [title, setTitle] = useState(""); const [desc, setDesc] = useState(""); const [cat, setCat] = useState("OTHER"); const [urgent, setUrgent] = useState(false)
  const refresh = () => qc.invalidateQueries({ queryKey: ["prop-portal-maint", leaseId] })
  const send = useMutation({
    mutationFn: () => propPortalClient.post(`${B(leaseId)}/maintenance`, { title: title.trim(), description: desc.trim() || undefined, category: cat, urgent }),
    onSuccess: () => { toast.success("Your request was sent."); setOpen(false); setTitle(""); setDesc(""); setUrgent(false); refresh() }, onError: e => toast.error(errorMessage(e, "Your request was not sent.")),
  })
  const cancel = useMutation({ mutationFn: (id: string) => propPortalClient.delete(`${B(leaseId)}/maintenance/${id}`), onSuccess: refresh, onError: e => toast.error(errorMessage(e)) })
  return (
    <>
      <div style={h}>Report a problem</div>
      {!readOnly && !open && <button style={{ ...btn, marginBottom: 10 }} onClick={() => setOpen(true)}>Report a problem with the unit</button>}
      {open && (
        <div style={card}>
          <label style={{ display: "block", fontSize: 13, fontWeight: 600, marginBottom: 10 }}>What is wrong?<input style={inp} value={title} maxLength={120} onChange={e => setTitle(e.target.value)} /></label>
          <label style={{ display: "block", fontSize: 13, fontWeight: 600, marginBottom: 10 }}>Kind of problem
            <select style={inp} value={cat} onChange={e => setCat(e.target.value)}>{[["PLUMBING", "Plumbing or water"], ["ELECTRICAL", "Electrical"], ["SECURITY", "Locks or security"], ["APPLIANCE", "Appliance"], ["STRUCTURE", "Walls, roof or floors"], ["OTHER", "Something else"]].map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></label>
          <label style={{ display: "block", fontSize: 13, fontWeight: 600, marginBottom: 10 }}>More detail<textarea style={{ ...inp, minHeight: 80 }} value={desc} maxLength={2000} onChange={e => setDesc(e.target.value)} /></label>
          <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 12 }}><input type="checkbox" checked={urgent} onChange={e => setUrgent(e.target.checked)} /> It is urgent (water leak, no power, unsafe)</label>
          <div style={{ display: "flex", gap: 8 }}><button style={btn} onClick={() => setOpen(false)}>Cancel</button><button style={{ ...btn, background: "var(--hf-accent)", color: "var(--hf-text-on-solid)" }} disabled={title.trim().length < 3 || send.isPending} onClick={() => send.mutate()}>{send.isPending ? "Sending…" : "Send"}</button></div>
        </div>)}
      {data.map(r => (
        <div key={r.id} style={{ ...card, padding: "10px 14px", marginBottom: 6 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 8, fontSize: 13 }}><strong>{r.title}{r.urgent && " (urgent)"}</strong><span>{STATUS[r.status] ?? r.status}</span></div>
          <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Sent {day(r.createdAt)}</div>
          {r.staffNote && <div style={{ fontSize: 12, marginTop: 4 }}>From your landlord: {r.staffNote}</div>}
          <div style={{ marginTop: 6 }}><PhotoStrip listPath={maintenancePaths.portal(leaseId, r.id)} canAdd={!readOnly && (r.status === "OPEN" || r.status === "IN_PROGRESS")} max={6} label="Photo" /></div>
          {r.status === "OPEN" && !readOnly && <button style={linkBtn} onClick={() => cancel.mutate(r.id)}>Cancel this request</button>}
        </div>))}
      {data.length === 0 && !open && <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No requests yet.</p>}
    </>
  )
}

function Details({ leaseId, readOnly, landlord }: { leaseId: string; readOnly: boolean; landlord?: Landlord }) {
  const [phone, setPhone] = useState(""); const [email, setEmail] = useState("")
  const save = useMutation({
    mutationFn: () => propPortalClient.put(`${B(leaseId)}/profile`, { phone: phone.trim() || undefined, email: email.trim() || undefined }),
    onSuccess: () => { toast.success("Saved."); setPhone(""); setEmail("") }, onError: e => toast.error(errorMessage(e, "That was not saved.")),
  })
  return (
    <>
      <div style={h}>Your landlord and your details</div>
      <div style={card}>
        <div style={{ fontSize: 13 }}><strong>{landlord?.name ?? "Your landlord"}</strong>{landlord?.phone && <> · {landlord.phone}</>}{landlord?.email && <> · {landlord.email}</>}</div>
        {!readOnly && <>
          <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "12px 0 6px" }}>Change your contact details. Leave a box empty to keep what we have.</p>
          <input aria-label="New phone number" placeholder="New phone number" style={{ ...inp, marginBottom: 8 }} value={phone} maxLength={20} onChange={e => setPhone(e.target.value)} />
          <input aria-label="New email address" placeholder="New email address" type="email" style={{ ...inp, marginBottom: 8 }} value={email} maxLength={255} onChange={e => setEmail(e.target.value)} />
          <button style={btn} disabled={(!phone.trim() && !email.trim()) || save.isPending} onClick={() => save.mutate()}>Save my details</button></>}
      </div>
    </>
  )
}
