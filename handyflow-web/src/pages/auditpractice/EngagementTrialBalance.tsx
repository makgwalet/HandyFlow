// Trial balance snapshots and the lead schedule of an engagement.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ImportAssistant } from "./ImportAssistant"
import { TB_KIND, signedMoney, tbImportProblem } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const th: React.CSSProperties = { textAlign: "left", padding: "4px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)" }
const td: React.CSSProperties = { padding: "4px 8px", fontSize: 13, borderBottom: "1px solid var(--hf-border-subtle)" }
const num: React.CSSProperties = { textAlign: "right", fontVariantNumeric: "tabular-nums" }

interface Row { id: string; ref: string; label: string; kind: string; periodEnd: string; lines: number; totalDebit: number; totalCredit: number; difference: number }
interface Detail { snapshot: Row; sourceNote: string | null; lines: { accountCode: string; accountName: string; debit: number; credit: number; balance: number }[] }
interface Lead { current: Row | null; prior: Row | null
  rows: { caption: string; accounts: number; inScopeAccounts: number; current: number | null; prior: number | null; change: number | null; changePercent: number | null; withoutBalance: number }[]
  unmapped: { code: string; name: string; current: number | null; prior: number | null }[] }

export function TrialBalanceSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [openId, setOpenId] = useState<string | null>(null)
  const [f, setF] = useState({ label: "", kind: "CURRENT", periodEnd: "", sourceNote: "", text: "" })
  const list = useQuery<Row[]>({ queryKey: ["ap-tb", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/trial-balances`)) })
  const det = useQuery<Detail>({ queryKey: ["ap-tb-detail", id, openId], enabled: !!openId, queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/trial-balances/${openId}`)) })
  const save = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/trial-balances`, { label: f.label.trim(), kind: f.kind, periodEnd: f.periodEnd, sourceNote: f.sourceNote.trim() || null, text: f.text })),
    onSuccess: () => { setF({ label: "", kind: f.kind, periodEnd: "", sourceNote: "", text: "" }); setError(null); qc.invalidateQueries({ queryKey: ["ap-tb", id] }); qc.invalidateQueries({ queryKey: ["ap-lead", id] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.") })
  const rows = list.data ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const problem = tbImportProblem(f.label, f.periodEnd, f.text)
  const d = det.data
  return (
    <section>
      <h3 style={h3}>Trial balances</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the trial balances. Please try again.</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No trial balance imported yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.ref}</strong> · {r.label} · {TB_KIND[r.kind]} · {r.periodEnd} · {r.lines} accounts
          {r.difference !== 0 ? <span style={{ color: "var(--hf-danger-text)" }}> · Does not balance: debits exceed credits by {signedMoney(r.difference)}</span> : " · Balances"}{" "}
          <button style={btn} onClick={() => setOpenId(openId === r.id ? null : r.id)}>{openId === r.id ? `Close ${r.ref}` : `View ${r.ref}`}</button>
        </div>
      ))}
      {openId && d && (
        <div style={{ margin: "6px 0" }}>
          {d.sourceNote && <p style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Source: {d.sourceNote}</p>}
          <table style={{ borderCollapse: "collapse", width: "100%" }}>
            <thead><tr><th style={th}>Account</th><th style={th}>Name</th><th style={{ ...th, ...num }}>Debit</th><th style={{ ...th, ...num }}>Credit</th></tr></thead>
            <tbody>
              {d.lines.map(l => <tr key={l.accountCode}><td style={td}>{l.accountCode}</td><td style={td}>{l.accountName}</td><td style={{ ...td, ...num }}>{signedMoney(l.debit)}</td><td style={{ ...td, ...num }}>{signedMoney(l.credit)}</td></tr>)}
              <tr><td style={td} colSpan={2}><strong>Total</strong></td><td style={{ ...td, ...num }}><strong>{signedMoney(d.snapshot.totalDebit)}</strong></td><td style={{ ...td, ...num }}><strong>{signedMoney(d.snapshot.totalCredit)}</strong></td></tr>
            </tbody>
          </table>
        </div>
      )}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Trial balance label" style={{ ...inp, minWidth: 200 }} placeholder="Label, e.g. Final trial balance" value={f.label} onChange={e => setF({ ...f, label: e.target.value })} />
          <select aria-label="Trial balance year" style={inp} value={f.kind} onChange={e => setF({ ...f, kind: e.target.value })}>{Object.entries(TB_KIND).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Period end" type="date" style={inp} value={f.periodEnd} onChange={e => setF({ ...f, periodEnd: e.target.value })} />
          <input aria-label="Source" style={{ ...inp, minWidth: 220 }} placeholder="Where it came from (optional)" value={f.sourceNote} onChange={e => setF({ ...f, sourceNote: e.target.value })} />
          <ImportAssistant target="TB" onUse={t => setF({ ...f, text: t })} />
          <textarea aria-label="Trial balance lines" style={{ ...inp, width: "100%", minHeight: 80 }} placeholder={"One account per line: code, name, debit, credit\n1000, Bank, 15000.00,\n2000, Creditors, , 15000.00"} value={f.text} onChange={e => setF({ ...f, text: e.target.value })} />
          <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Import trial balance</button>
          {problem && f.text.trim() && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Each import is a snapshot of what the client supplied on that date. It is never edited: import a corrected one instead, and the latest of each year is used. This is not a ledger. A trial balance that does not balance is saved and flagged, not refused.</p>
    </section>
  )
}

export function LeadScheduleSection({ id }: { id: string }) {
  const q = useQuery<Lead>({ queryKey: ["ap-lead", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/lead-schedule`)) })
  const l = q.data
  return (
    <section>
      <h3 style={h3}>Lead schedule</h3>
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the lead schedule. Please try again.</p>}
      {l && l.rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Map the accounts to statement lines first; the lead schedule groups the trial balance by those lines.</p>}
      {l && l.rows.length > 0 && (
        <>
          <p style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Current: {l.current ? `${l.current.ref} (${l.current.periodEnd})` : "none imported"} · Prior: {l.prior ? `${l.prior.ref} (${l.prior.periodEnd})` : "none imported"}. Debits are positive, credits negative.</p>
          <table style={{ borderCollapse: "collapse", width: "100%" }}>
            <thead><tr><th style={th}>Statement line</th><th style={{ ...th, ...num }}>Accounts</th><th style={{ ...th, ...num }}>Current</th><th style={{ ...th, ...num }}>Prior</th><th style={{ ...th, ...num }}>Change</th><th style={{ ...th, ...num }}>Change %</th></tr></thead>
            <tbody>
              {l.rows.map(r => (
                <tr key={r.caption}>
                  <td style={td}>{r.caption}{r.withoutBalance > 0 ? ` (${r.withoutBalance} account${r.withoutBalance === 1 ? "" : "s"} not in the trial balance)` : ""}</td>
                  <td style={{ ...td, ...num }}>{r.accounts}</td>
                  <td style={{ ...td, ...num }}>{signedMoney(r.current)}</td>
                  <td style={{ ...td, ...num }}>{signedMoney(r.prior)}</td>
                  <td style={{ ...td, ...num }}>{signedMoney(r.change)}</td>
                  <td style={{ ...td, ...num }}>{r.changePercent === null ? "—" : `${r.changePercent}%`}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </>
      )}
      {l && l.unmapped.length > 0 && (
        <div style={{ marginTop: 8, fontSize: 13 }}>
          <strong>Accounts in the trial balance that are not in the account map ({l.unmapped.length})</strong>
          {l.unmapped.map(u => <div key={u.code}>{u.code} · {u.name} · Current {signedMoney(u.current)} · Prior {signedMoney(u.prior)}</div>)}
        </div>
      )}
    </section>
  )
}
