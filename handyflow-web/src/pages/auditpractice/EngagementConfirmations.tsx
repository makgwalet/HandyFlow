// Register of external confirmations of an engagement.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ConfirmationNetwork } from "./ConfirmationNetwork"
import { CONF_STATUS, CONF_TYPE, money, replyProblem, sendProblem } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Conf { id: string; ref: string; type: string; partyName: string; accountRef: string | null; currency: string | null; bookAmount: number | null; status: string; sentOn: string | null; dueOn: string | null; overdue: boolean
  repliedOn: string | null; replyAmount: number | null; difference: number | null; differenceNote: string | null; alternativeNote: string | null; cancelReason: string | null }
interface Overview { items: Conf[]; summary: { total: number; sent: number; replied: number; outstanding: number; overdue: number; noReply: number; withDifference: number } }
type Action = { id: string; kind: "send" | "reply" | "noReply" | "cancel"; sentOn: string; dueOn: string; direct: boolean; repliedOn: string; amount: string; note: string }

export function ConfirmationSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ type: "BANK", partyName: "", accountRef: "", bookAmount: "" })
  const [a, setA] = useState<Action | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-conf", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/confirmations`)) })
  const done = () => { setError(null); setA(null); qc.invalidateQueries({ queryKey: ["ap-conf", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const add = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/confirmations`, { type: f.type, partyName: f.partyName.trim(), accountRef: f.accountRef.trim() || null, bookAmount: f.bookAmount.trim() === "" ? null : Number(f.bookAmount) }),
    onSuccess: () => { setF({ ...f, partyName: "", accountRef: "", bookAmount: "" }); done() }, onError: fail })
  const act = useMutation({ mutationFn: () => {
      const u = `${BASE}/${id}/confirmations/${a!.id}`
      if (a!.kind === "send") return apiClient.post(`${u}/send`, { sentOn: a!.sentOn, dueOn: a!.dueOn || null, sentDirect: a!.direct })
      if (a!.kind === "reply") return apiClient.post(`${u}/reply`, { repliedOn: a!.repliedOn, replyAmount: a!.amount.trim() === "" ? null : Number(a!.amount), replyDirect: a!.direct, differenceNote: a!.note.trim() || null })
      if (a!.kind === "noReply") return apiClient.post(`${u}/no-reply`, { note: a!.note.trim() })
      return apiClient.post(`${u}/cancel`, { note: a!.note.trim() })
    }, onSuccess: done, onError: fail })
  const o = q.data
  const items = o?.items ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const cur = a ? items.find(c => c.id === a.id) : undefined
  const problem = !a ? null
    : a.kind === "send" ? sendProblem(a.sentOn, a.dueOn)
    : a.kind === "reply" ? replyProblem(cur?.bookAmount ?? null, a.amount, a.repliedOn, a.note)
    : !a.note.trim() ? "Write the reason or the alternative procedures." : null
  const start = (c: Conf, kind: Action["kind"]) => setA({ id: c.id, kind, sentOn: "", dueOn: "", direct: true, repliedOn: "", amount: "", note: "" })
  return (
    <section>
      <h3 style={h3}>External confirmations</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the confirmations. Please try again.</p>}
      {o && items.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No confirmations yet.</p>}
      {o && items.length > 0 && <p style={{ fontSize: 13 }}>{o.summary.outstanding} outstanding, {o.summary.overdue} overdue, {o.summary.replied} replied, {o.summary.withDifference} with a difference.</p>}
      {items.map(c => (
        <div key={c.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{c.ref}</strong> · {CONF_TYPE[c.type]} · {c.partyName}{c.accountRef ? ` (${c.accountRef})` : ""} · {CONF_STATUS[c.status]}{c.overdue ? " · Overdue" : ""}
          {c.bookAmount !== null && <> · Books {c.currency ?? ""} {money(c.bookAmount)}</>}
          {c.replyAmount !== null && <> · Confirmed {money(c.replyAmount)}</>}
          {c.difference !== null && c.difference !== 0 && <> · Difference {money(c.difference)}</>}
          {c.differenceNote && <div style={{ color: "var(--hf-text-secondary)" }}>Explanation: {c.differenceNote}</div>}
          {c.alternativeNote && <div style={{ color: "var(--hf-text-secondary)" }}>Alternative procedures: {c.alternativeNote}</div>}
          {c.cancelReason && <div style={{ color: "var(--hf-text-secondary)" }}>Cancelled because: {c.cancelReason}</div>}
          {open && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4 }}>
              {c.status === "DRAFT" && <button style={btn} onClick={() => start(c, "send")}>Record sent {c.ref}</button>}
              {(c.status === "SENT" || c.status === "NO_REPLY") && <button style={btn} onClick={() => start(c, "reply")}>Record reply {c.ref}</button>}
              {c.status === "SENT" && <button style={btn} onClick={() => start(c, "noReply")}>No reply {c.ref}</button>}
              {(c.status === "DRAFT" || c.status === "SENT") && <button style={btn} onClick={() => start(c, "cancel")}>Cancel {c.ref}</button>}
            </div>
          )}
          <ConfirmationNetwork engagementId={id} confId={c.id} reference={c.ref} status={c.status} bookAmount={c.bookAmount} currency={c.currency} open={open} manage={manage} />
          {a?.id === c.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
              {a.kind === "send" && <>
                <input aria-label="Date sent" type="date" style={inp} value={a.sentOn} onChange={e => setA({ ...a, sentOn: e.target.value })} />
                <input aria-label="Reply by" type="date" style={inp} value={a.dueOn} onChange={e => setA({ ...a, dueOn: e.target.value })} />
                <label style={{ fontSize: 12 }}><input type="checkbox" checked={a.direct} onChange={e => setA({ ...a, direct: e.target.checked })} /> Sent by the firm directly</label>
              </>}
              {a.kind === "reply" && <>
                <input aria-label="Date replied" type="date" style={inp} value={a.repliedOn} onChange={e => setA({ ...a, repliedOn: e.target.value })} />
                <input aria-label="Amount confirmed" style={{ ...inp, width: 150 }} inputMode="decimal" placeholder="Amount confirmed" value={a.amount} onChange={e => setA({ ...a, amount: e.target.value })} />
                <label style={{ fontSize: 12 }}><input type="checkbox" checked={a.direct} onChange={e => setA({ ...a, direct: e.target.checked })} /> Reply came directly to the firm</label>
                <input aria-label="Explanation of difference" style={{ ...inp, minWidth: 260 }} placeholder="Explanation if it differs" value={a.note} onChange={e => setA({ ...a, note: e.target.value })} />
              </>}
              {(a.kind === "noReply" || a.kind === "cancel") && <input aria-label={a.kind === "noReply" ? "Alternative procedures" : "Reason"} style={{ ...inp, minWidth: 320 }} placeholder={a.kind === "noReply" ? "Alternative procedures performed" : "Why it is cancelled"} value={a.note} onChange={e => setA({ ...a, note: e.target.value })} />}
              <button style={btn} disabled={!!problem || act.isPending} onClick={() => act.mutate()}>Save</button>
              <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
              {problem && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
            </div>
          )}
        </div>
      ))}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <select aria-label="Confirmation type" style={inp} value={f.type} onChange={e => setF({ ...f, type: e.target.value })}>{Object.entries(CONF_TYPE).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Confirming party" style={{ ...inp, minWidth: 200 }} placeholder="Who is asked to confirm" value={f.partyName} onChange={e => setF({ ...f, partyName: e.target.value })} />
          <input aria-label="Account reference" style={inp} placeholder="Account (optional)" value={f.accountRef} onChange={e => setF({ ...f, accountRef: e.target.value })} />
          <input aria-label="Amount per books" style={{ ...inp, width: 150 }} inputMode="decimal" placeholder="Amount per books" value={f.bookAmount} onChange={e => setF({ ...f, bookAmount: e.target.value })} />
          <button style={btn} disabled={!f.partyName.trim() || add.isPending} onClick={() => add.mutate()}>Add confirmation</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>This is a register: nothing is sent to anyone from here. A reply that differs from the books needs its explanation, and a confirmation with no reply needs the alternative procedures performed.</p>
    </section>
  )
}
