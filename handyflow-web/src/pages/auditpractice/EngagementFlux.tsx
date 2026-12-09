// Flux review: lead schedule lines that moved more than the firm's own thresholds, with explanations.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { signedMoney, thresholdProblem } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Row { caption: string; current: number | null; prior: number | null; change: number | null; changePercent: number | null; flagged: boolean; explanation: string | null; explainedAt: string | null; versions: number }
interface Flux { settings: { percentThreshold: number | null; amountThreshold: number | null }; rows: Row[]; flaggedCount: number; unexplained: number }

export function FluxSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [th, setTh] = useState<{ percent: string; amount: string } | null>(null)
  const [ex, setEx] = useState<{ caption: string; text: string } | null>(null)
  const [hist, setHist] = useState<string | null>(null)
  const q = useQuery<Flux>({ queryKey: ["ap-flux", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/flux`)) })
  const h = useQuery<{ explanation: string; at: string }[]>({ queryKey: ["ap-flux-hist", id, hist], enabled: !!hist, queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/flux/history`, { params: { caption: hist } })) })
  const done = () => { setError(null); setTh(null); setEx(null); qc.invalidateQueries({ queryKey: ["ap-flux", id] }); qc.invalidateQueries({ queryKey: ["ap-flux-hist", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const num = (s: string) => (s.trim() === "" ? null : Number(s))
  const saveTh = useMutation({ mutationFn: () => apiClient.put(`${BASE}/${id}/flux/settings`, { percentThreshold: num(th!.percent), amountThreshold: num(th!.amount) }), onSuccess: done, onError: fail })
  const explain = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/flux/explanations`, { caption: ex!.caption, text: ex!.text.trim() }), onSuccess: done, onError: fail })
  const f = q.data
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const none = f && f.settings.percentThreshold === null && f.settings.amountThreshold === null
  return (
    <section>
      <h3 style={h3}>Flux review</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the flux review. Please try again.</p>}
      {f && f.rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Nothing to review yet: import a trial balance for each year and map the accounts.</p>}
      {f && f.rows.length > 0 && (
        <>
          <p style={{ fontSize: 13 }}>
            {none ? "No thresholds set, so nothing is flagged." : `Flagged when a line moves by ${f.settings.amountThreshold !== null ? `${signedMoney(f.settings.amountThreshold)} or more` : ""}${f.settings.amountThreshold !== null && f.settings.percentThreshold !== null ? ", or " : ""}${f.settings.percentThreshold !== null ? `${f.settings.percentThreshold}% or more` : ""}.`}
            {!none && <> {f.flaggedCount} flagged, {f.unexplained} without an explanation.</>}{" "}
            {open && <button style={btn} onClick={() => setTh({ percent: f.settings.percentThreshold?.toString() ?? "", amount: f.settings.amountThreshold?.toString() ?? "" })}>Set thresholds</button>}
          </p>
          {th && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 8, alignItems: "center" }}>
              <input aria-label="Percentage threshold" style={{ ...inp, width: 150 }} inputMode="decimal" placeholder="Percent (optional)" value={th.percent} onChange={e => setTh({ ...th, percent: e.target.value })} />
              <input aria-label="Amount threshold" style={{ ...inp, width: 170 }} inputMode="decimal" placeholder="Amount (optional)" value={th.amount} onChange={e => setTh({ ...th, amount: e.target.value })} />
              <button style={btn} disabled={!!thresholdProblem(th.percent, th.amount) || saveTh.isPending} onClick={() => saveTh.mutate()}>Save thresholds</button>
              <button style={btn} onClick={() => setTh(null)}>Cancel entry</button>
              {thresholdProblem(th.percent, th.amount) && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{thresholdProblem(th.percent, th.amount)}</span>}
            </div>
          )}
          {f.rows.map(r => (
            <div key={r.caption} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
              <strong>{r.caption}</strong> · Current {signedMoney(r.current)} · Prior {signedMoney(r.prior)} · Change {signedMoney(r.change)}{r.changePercent !== null ? ` (${r.changePercent}%)` : ""}
              {r.flagged && <span style={{ color: r.explanation ? "var(--hf-text-secondary)" : "var(--hf-danger-text)" }}> · {r.explanation ? "Flagged, explained" : "Flagged, needs an explanation"}</span>}
              {r.explanation && <div style={{ color: "var(--hf-text-secondary)" }}>Explanation: {r.explanation}</div>}
              <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
                {open && (r.flagged || r.explanation) && <button style={btn} onClick={() => setEx({ caption: r.caption, text: "" })}>{r.explanation ? `Add a new explanation for ${r.caption}` : `Explain ${r.caption}`}</button>}
                {r.versions > 1 && <button style={btn} onClick={() => setHist(hist === r.caption ? null : r.caption)}>History of {r.caption} ({r.versions})</button>}
              </div>
              {ex?.caption === r.caption && (
                <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                  <input aria-label="Explanation" style={{ ...inp, minWidth: 360 }} placeholder="Why it moved, and what you did to check" value={ex.text} onChange={e => setEx({ ...ex, text: e.target.value })} />
                  <button style={btn} disabled={!ex.text.trim() || explain.isPending} onClick={() => explain.mutate()}>Save explanation</button>
                  <button style={btn} onClick={() => setEx(null)}>Cancel entry</button>
                </div>
              )}
              {hist === r.caption && h.data && h.data.map((v, i) => <div key={i} style={{ color: "var(--hf-text-secondary)", fontSize: 12 }}>{v.at.slice(0, 10)} · {v.explanation}</div>)}
            </div>
          ))}
        </>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The thresholds are yours; nothing is assumed. An explanation is never edited: add a new one and the old stays in the history.</p>
    </section>
  )
}
