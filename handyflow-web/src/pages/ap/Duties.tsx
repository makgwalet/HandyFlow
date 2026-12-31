// src/pages/ap/Duties.tsx — who may act next on a bill or a payment batch, rejecting a bill, what people did to it, and the stricter payment checks.
import { useId, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { Dialog } from "../../components/ui/Dialog"
import { names, nextText, type BillEvent, type NextStep, type PaymentChecks } from "./duties.logic"

const read = <T,>(url: string) => async (): Promise<T | null> => { const r = await apiClient.get(url); return (r.data?.data ?? r.data ?? null) as T | null }
const said = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "That did not work. Please try again."

/** @param state changes whenever the bill or batch does, so that the line is asked for again */
export function WhoActsNext({ kind, id, state }: { kind: "bills" | "batches"; id: string; state: string }) {
  const { data } = useQuery({ queryKey: ["ap-next", kind, id, state], retry: false, queryFn: read<NextStep>(`/api/v1/ap/${kind}/${id}/next`) })
  if (!data?.action || !Array.isArray(data.people)) return null
  const text = nextText(data)
  if (!text && !data.problem) return null
  return (
    <div className="hf-say info" style={{ width: "100%", boxSizing: "border-box", marginBottom: 12, fontSize: 13 }}>
      {text && <div>{text}</div>}
      {data.problem && data.action !== "NONE" && <div style={{ marginTop: text ? 4 : 0, color: "var(--hf-warning-text)" }}>First: {data.problem}</div>}
    </div>
  )
}

const MIN_REASON = 5

export function RejectBillModal({ bill, busy, error, onReject, onClose }: { bill: { billNumber: string; supplierName: string }; busy: boolean; error: unknown; onReject: (reason: string) => void; onClose: () => void }) {
  const [reason, setReason] = useState(""), id = useId(), ok = reason.trim().length >= MIN_REASON
  return (
    <Dialog title={`Reject bill ${bill.billNumber}?`} onClose={onClose} busy={busy} actions={<>
      <button type="button" className="hf-btn secondary" onClick={onClose} disabled={busy}>Go back</button>
      <button type="submit" form={`${id}-f`} className="hf-btn primary" disabled={!ok || busy}>Reject bill</button>
    </>}>
      <form id={`${id}-f`} onSubmit={e => { e.preventDefault(); if (ok && !busy) onReject(reason.trim()) }}>
        <p style={{ fontSize: 13, lineHeight: 1.6, margin: "0 0 14px" }}>This bill from {bill.supplierName} goes back to whoever captured it, with your reason. It can be corrected and approved after that.</p>
        <label htmlFor={id} style={{ fontSize: 13, fontWeight: 600 }}>What is wrong</label>
        <textarea id={id} rows={3} maxLength={500} value={reason} onChange={e => setReason(e.target.value)}
          style={{ width: "100%", boxSizing: "border-box", marginTop: 6, padding: 10, borderRadius: 8, border: "1px solid var(--hf-border-strong)", background: "var(--hf-surface)", color: "inherit", font: "inherit", fontSize: 13 }} />
        {!!error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, margin: "10px 0 0" }}>{said(error)}</p>}
      </form>
    </Dialog>
  )
}

const EVENTS: Record<string, string> = { EDITED: "Changed", PROJECT: "Project changed", FIRST_APPROVAL: "First approval", APPROVED: "Approved", REJECTED: "Rejected", CANCEL_ASKED: "Asked to cancel", KEPT: "Kept after all", CANCELLED: "Cancelled" }
const FIELDS: Record<string, string> = { supplierName: "Supplier", billNumber: "Bill number", billDate: "Bill date", dueDate: "Due date", category: "Category", description: "Description", amount: "Amount excl. VAT", vatAmount: "VAT", notes: "Notes" }

export function BillHistory({ id, state }: { id: string; state: string }) {
  const { data } = useQuery({ queryKey: ["ap-bill-history", id, state], retry: false, queryFn: read<BillEvent[]>(`/api/v1/ap/bills/${id}/history`) })
  if (!Array.isArray(data) || data.length === 0) return null
  return (
    <details style={{ marginBottom: 16, fontSize: 13 }}>
      <summary style={{ cursor: "pointer", fontWeight: 600 }}>What happened to this bill ({data.length})</summary>
      <ul style={{ margin: "8px 0 0", paddingLeft: 18 }}>
        {data.map((e, i) => (
          <li key={i} style={{ marginBottom: 8 }}>
            <strong>{EVENTS[e.event] ?? e.event}</strong>{e.actorName ? ` by ${e.actorName}` : ""}, {new Date(e.at).toLocaleString("en-ZA", { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" })}
            {Object.entries(e.changes ?? {}).filter(([k]) => FIELDS[k]).map(([k, [was, now]]) => <div key={k}>{FIELDS[k]}: {was || "empty"} → {now || "empty"}</div>)}
            {e.reason && <div>{e.reason}</div>}
          </li>
        ))}
      </ul>
    </details>
  )
}

/** Above the batches: whether the stricter checks are on, and what to put right before switching them on. */
export function PaymentChecksPanel() {
  const qc = useQueryClient(), maySwitch = [usePermission("AP_APPROVE"), usePermission("AP_MANAGE")].every(Boolean), [asking, setAsking] = useState(false)
  const { data } = useQuery({ queryKey: ["ap-payment-checks"], retry: false, queryFn: read<PaymentChecks>("/api/v1/ap/payment-checks") })
  const switchOn = useMutation({
    mutationFn: () => apiClient.post("/api/v1/ap/payment-checks/on"),
    onSuccess: () => { setAsking(false); for (const key of ["ap-payment-checks", "ap-next"]) void qc.invalidateQueries({ queryKey: [key] }) },
  })
  if (typeof data?.on !== "boolean") return null
  const without = data.suppliersWithoutDetails ?? [], toCheck = data.suppliersToCheck ?? []
  const open = [
    without.length > 0 && `No bank details for ${names(without)}`,
    toCheck.length > 0 && `Bank details to be checked by a second person for ${names(toCheck)}`,
  ].filter(Boolean) as string[]
  if (data.on && open.length === 0) return null
  return (
    <div className={`hf-say ${data.on ? "warn" : "info"}`} style={{ marginBottom: 14, fontSize: 13 }}>
      <strong>{data.on ? "Some suppliers cannot be paid yet" : "Stricter payment checks are off"}</strong>
      {open.length > 0 && <ul style={{ margin: "6px 0 0", paddingLeft: 18 }}>{open.map(o => <li key={o}>{o}</li>)}</ul>}
      {!data.on && <div style={{ marginTop: 6 }}>With them on, a supplier is only paid on bank details that somebody checked, and a batch is released by a second person before its bank file is taken.</div>}
      {!data.on && maySwitch && <button type="button" className="hf-btn secondary" style={{ marginTop: 10 }} onClick={() => { switchOn.reset(); setAsking(true) }}>Switch them on</button>}
      {asking && (
        <Dialog title="Switch the stricter payment checks on?" onClose={() => setAsking(false)} busy={switchOn.isPending} actions={<>
          <button type="button" className="hf-btn secondary" onClick={() => setAsking(false)} disabled={switchOn.isPending}>Go back</button>
          <button type="button" className="hf-btn primary" onClick={() => switchOn.mutate()} disabled={switchOn.isPending}>Switch on</button>
        </>}>
          <ul style={{ margin: 0, paddingLeft: 18, fontSize: 13, lineHeight: 1.7 }}>
            <li>A supplier needs bank details that a second person checked, also for a single payment.</li>
            <li>A batch is released first. Only then can its bank file be taken, by somebody who may pay, and only then is it confirmed as paid.</li>
            <li>Whoever changed the amount, supplier or dates of a bill does not approve it.</li>
            <li>A supplier that is on hold in Supply Chain is not paid at all.</li>
          </ul>
          <p style={{ fontSize: 13, margin: "12px 0 0" }}>In your company {data.approvers === 1 ? "1 person" : `${data.approvers} people`} can approve bills and {data.payers === 1 ? "1 person" : `${data.payers} people`} can pay. Where only one person can do a step, that person still can, and it is kept on record.</p>
          <p style={{ fontSize: 13, margin: "8px 0 0" }}>You cannot switch this off yourself. Ask support if you need that.</p>
          {switchOn.isError && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, margin: "10px 0 0" }}>{said(switchOn.error)}</p>}
        </Dialog>
      )}
    </div>
  )
}
