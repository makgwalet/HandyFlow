// Register of misstatements found, management's response to each, and the uncorrected total beside the approved materiality.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { byText, MIS_KIND, MIS_STATUS, misResolveProblem, misstatementProblem, money } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Row { id: string; ref: string; description: string; kind: string; caption: string | null; accountCode: string | null; profitEffect: number; netAssetsEffect: number; sampleRef: string | null; status: string; response: string | null; belowTrivial: boolean }
interface Overview { items: Row[]; materiality: { overall: number; performance: number; trivial: number } | null
  summary: { identified: number; adjusted: number; unadjusted: number; belowTrivial: number; unadjustedProfitNet: number; unadjustedProfitGross: number; unadjustedNetAssetsNet: number; unadjustedNetAssetsGross: number; unadjustedAggregate: number; against: { name: string; amount: number; atOrAbove: boolean }[] } }
type Act = { id: string; kind: "resolve" | "reopen" | "edit"; status: string; text: string }
const empty = { description: "", kind: "FACTUAL", caption: "", accountCode: "", profit: "", netAssets: "" }

export function MisstatementSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState(empty)
  const [editing, setEditing] = useState<string | null>(null)
  const [a, setA] = useState<Act | null>(null)
  const [hist, setHist] = useState<string | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-mis", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/misstatements`)) })
  const h = useQuery<{ action: string; note: string | null; at: string; byName?: string | null }[]>({ queryKey: ["ap-mis-hist", id, hist], enabled: !!hist, queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/misstatements/${hist}/history`)) })
  const done = () => { setError(null); setA(null); setEditing(null); setF(empty); qc.invalidateQueries({ queryKey: ["ap-mis", id] }); qc.invalidateQueries({ queryKey: ["ap-mis-hist", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const num = (s: string) => (s.trim() === "" ? null : Number(s))
  const body = () => ({ description: f.description.trim(), kind: f.kind, caption: f.caption.trim() || null, accountCode: f.accountCode.trim() || null, profitEffect: num(f.profit), netAssetsEffect: num(f.netAssets), sampleId: null })
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${id}/misstatements/${editing}`, body()) : apiClient.post(`${BASE}/${id}/misstatements`, body()), onSuccess: done, onError: fail })
  const act = useMutation({ mutationFn: () => a!.kind === "resolve" ? apiClient.post(`${BASE}/${id}/misstatements/${a!.id}/resolve`, { status: a!.status, response: a!.text.trim() })
    : apiClient.post(`${BASE}/${id}/misstatements/${a!.id}/reopen`, { reason: a!.text.trim() }), onSuccess: done, onError: fail })
  const o = q.data
  const rows = o?.items ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const formProblem = misstatementProblem(f.description, f.profit, f.netAssets)
  const startEdit = (r: Row) => { setEditing(r.id); setF({ description: r.description, kind: r.kind, caption: r.caption ?? "", accountCode: r.accountCode ?? "", profit: String(r.profitEffect), netAssets: String(r.netAssetsEffect) }) }
  return (
    <section>
      <h3 style={h3}>Misstatements</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the misstatements. Please try again.</p>}
      {o && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No misstatements recorded.</p>}
      {o && rows.length > 0 && (
        <div style={{ fontSize: 13, marginBottom: 6 }}>
          <div>{o.summary.identified} not yet resolved, {o.summary.adjusted} corrected, {o.summary.unadjusted} left uncorrected.</div>
          {o.summary.unadjusted > 0 && (
            <div>Left uncorrected: profit {money(o.summary.unadjustedProfitNet)} net ({money(o.summary.unadjustedProfitGross)} ignoring signs), net assets {money(o.summary.unadjustedNetAssetsNet)} net ({money(o.summary.unadjustedNetAssetsGross)} ignoring signs).
              {o.materiality ? <> Largest of the two totals ignoring signs, {money(o.summary.unadjustedAggregate)}: {o.summary.against.map(l => `${l.atOrAbove ? "at or above" : "below"} ${l.name.toLowerCase()} (${money(l.amount)})`).join("; ")}.</> : <> No approved materiality to set it beside.</>}</div>
          )}
        </div>
      )}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.ref}</strong> · {MIS_KIND[r.kind]} · {MIS_STATUS[r.status]}{r.caption ? ` · ${r.caption}` : ""}{r.accountCode ? ` (${r.accountCode})` : ""}{r.sampleRef ? ` · from ${r.sampleRef}` : ""}
          <div>{r.description}</div>
          <div style={{ color: "var(--hf-text-secondary)" }}>If corrected: profit {money(r.profitEffect)}, net assets {money(r.netAssetsEffect)}{r.belowTrivial ? " · below the clearly trivial figure" : ""}</div>
          {r.response && <div style={{ color: "var(--hf-text-secondary)" }}>Management's response: {r.response}</div>}
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 3 }}>
            {open && r.status === "IDENTIFIED" && <><button style={btn} onClick={() => setA({ id: r.id, kind: "resolve", status: "UNADJUSTED", text: "" })}>Resolve {r.ref}</button><button style={btn} onClick={() => startEdit(r)}>Edit {r.ref}</button></>}
            {open && r.status !== "IDENTIFIED" && <button style={btn} onClick={() => setA({ id: r.id, kind: "reopen", status: "", text: "" })}>Reopen {r.ref}</button>}
            <button style={btn} onClick={() => setHist(hist === r.id ? null : r.id)}>History of {r.ref}</button>
          </div>
          {a?.id === r.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              {a.kind === "resolve" && <select aria-label="Outcome" style={inp} value={a.status} onChange={e => setA({ ...a, status: e.target.value })}><option value="ADJUSTED">Corrected by management</option><option value="UNADJUSTED">Left uncorrected</option></select>}
              <input aria-label={a.kind === "resolve" ? "Management's response" : "Reason for reopening"} style={{ ...inp, minWidth: 340 }} placeholder={a.kind === "resolve" ? "What management said" : "Why it is being reopened"} value={a.text} onChange={e => setA({ ...a, text: e.target.value })} />
              <button style={btn} disabled={(a.kind === "resolve" ? !!misResolveProblem(a.text) : !a.text.trim()) || act.isPending} onClick={() => act.mutate()}>Save</button>
              <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
            </div>
          )}
          {hist === r.id && h.data && h.data.map((e, i) => <div key={i} style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{e.at.slice(0, 10)} · {e.action}{byText(e.byName)}{e.note ? ` · ${e.note}` : ""}</div>)}
        </div>
      ))}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Misstatement description" style={{ ...inp, minWidth: 280 }} placeholder="What is wrong" value={f.description} onChange={e => setF({ ...f, description: e.target.value })} />
          <select aria-label="Misstatement kind" style={inp} value={f.kind} onChange={e => setF({ ...f, kind: e.target.value })}>{Object.entries(MIS_KIND).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Statement line" style={inp} placeholder="Statement line (optional)" value={f.caption} onChange={e => setF({ ...f, caption: e.target.value })} />
          <input aria-label="Account code" style={{ ...inp, width: 130 }} placeholder="Account (optional)" value={f.accountCode} onChange={e => setF({ ...f, accountCode: e.target.value })} />
          <input aria-label="Effect on profit" style={{ ...inp, width: 150 }} inputMode="decimal" placeholder="Profit if corrected (+/-)" value={f.profit} onChange={e => setF({ ...f, profit: e.target.value })} />
          <input aria-label="Effect on net assets" style={{ ...inp, width: 170 }} inputMode="decimal" placeholder="Net assets if corrected (+/-)" value={f.netAssets} onChange={e => setF({ ...f, netAssets: e.target.value })} />
          <button style={btn} disabled={!!formProblem || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Add misstatement"}</button>
          {editing && <button style={btn} onClick={() => { setEditing(null); setF(empty) }}>Cancel entry</button>}
          {formProblem && f.description.trim() && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{formProblem}</span>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Effects are what would change if the item were corrected: use a minus sign to reduce profit or net assets. A misstatement is never deleted; resolving it needs management's response, and reopening it needs a reason. Every change is kept in its history. The totals are set beside the approved materiality for you to judge; they conclude nothing.</p>
    </section>
  )
}
