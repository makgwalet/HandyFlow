import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r?.data?.data ?? r?.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const h4: React.CSSProperties = { fontSize: 13, margin: "14px 0 4px" }
const row: React.CSSProperties = { padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }

interface Firm { id: string; name: string; own: boolean; partner: string | null; independenceOn: string | null; qualityCheckedOn: string | null; qualityNote: string | null }
interface Alloc { id: string; area: string; basis: string; firmId: string | null; firmName: string | null; agreedOn: string | null; toldGovernanceOn: string | null }
interface Cross { id: string; stage: string; firmName: string; method: string; itemsReviewed: string; reviewer: string; reviewedOn: string }
interface Diff { id: string; topic: string; detail: string | null; raisedOn: string; status: string; resolution: string | null; resolvedOn: string | null }
interface Arr { agreementOn: string | null; agreementRef: string | null; disputeProcess: string | null; archiveConfirmedOn: string | null }
interface Ov { joint: boolean; arrangement: Arr | null; firms: Firm[]; allocations: Alloc[]; crossReviews: Cross[]; differences: Diff[]; openPoints: string[] }

export const BASIS: Record<string, string> = { BUSINESS_UNIT: "Business unit", LOCATION: "Location", ACCOUNT: "Account balance", OTHER: "Other" }
export const STAGE: Record<string, string> = { PLANNING: "Planning", EXECUTION: "Execution", COMPLETION: "Completion" }
const METHOD: Record<string, string> = { WORKING_PAPER_REVIEW: "Review of working papers", INQUIRY_ONLY: "Inquiry only" }
const DIFF: Record<string, string> = { OPEN: "Open", RESOLVED: "Resolved", UNRESOLVED: "Closed, not resolved" }
const empty: Ov = { joint: false, arrangement: null, firms: [], allocations: [], crossReviews: [], differences: [], openPoints: [] }

/** The record of a joint audit on an engagement. It records and prompts; it does not say the engagement complies with anything. */
export function JointAuditSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const q = useQuery<Ov>({
    queryKey: ["ap-joint", id],
    queryFn: async () => { const d = unwrap(await apiClient.get(`${BASE}/${id}/joint-audit`)); return d && typeof d.joint === "boolean" ? { ...empty, ...d, firms: d.firms ?? [], allocations: d.allocations ?? [], crossReviews: d.crossReviews ?? [], differences: d.differences ?? [], openPoints: d.openPoints ?? [] } : empty },
  })
  const o = q.data ?? empty
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-joint", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const call = useMutation({ mutationFn: (a: { method: "put" | "post" | "delete"; path: string; body?: any }) => a.method === "delete" ? apiClient.delete(`${BASE}/${id}/joint-audit${a.path}`) : (apiClient as any)[a.method](`${BASE}/${id}/joint-audit${a.path}`, a.body ?? {}), onSuccess: done, onError: fail })

  const [arr, setArr] = useState({ agreementOn: "", agreementRef: "", disputeProcess: "", archiveConfirmedOn: "" })
  useEffect(() => { const a = o.arrangement; if (a) setArr({ agreementOn: a.agreementOn ?? "", agreementRef: a.agreementRef ?? "", disputeProcess: a.disputeProcess ?? "", archiveConfirmedOn: a.archiveConfirmedOn ?? "" }) }, [q.data])
  const [firm, setFirm] = useState({ name: "", own: false, partner: "", independenceOn: "", qualityCheckedOn: "", qualityNote: "" })
  const [al, setAl] = useState({ area: "", basis: "BUSINESS_UNIT", firmId: "", agreedOn: "", toldGovernanceOn: "" })
  const [cr, setCr] = useState({ stage: "PLANNING", firmId: "", method: "WORKING_PAPER_REVIEW", itemsReviewed: "", reviewer: "", reviewedOn: "" })
  const [df, setDf] = useState({ topic: "", detail: "", raisedOn: "" })
  const [closing, setClosing] = useState<{ id: string; status: string; resolution: string; resolvedOn: string } | null>(null)
  const nul = (s: string) => (s.trim() === "" ? null : s.trim())

  if (q.isLoading) return null
  if (!o.joint && !open) return null
  return (
    <section>
      <h3 style={h3}>Joint audit</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {!o.joint && (
        <div style={{ fontSize: 13 }}>
          <p style={{ color: "var(--hf-text-muted)" }}>This engagement is not recorded as a joint audit. In a joint audit two or more firms audit the same financial statements together and sign one report.</p>
          <button style={btn} onClick={() => call.mutate({ method: "put", path: "", body: { agreementOn: null, agreementRef: null, disputeProcess: null, archiveConfirmedOn: null } })}>Record this as a joint audit</button>
        </div>
      )}
      {o.joint && (<>
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>This is a record to help the team keep the file in order, based on the IRBA guide for joint audit engagements (revised May 2024). It does not show that the engagement complies with anything.</p>
        {o.openPoints.length > 0
          ? <div style={{ fontSize: 13 }}><strong>Still to record or check</strong><ul style={{ margin: "4px 0 0 18px" }}>{o.openPoints.map(p => <li key={p}>{p}</li>)}</ul></div>
          : <p style={{ fontSize: 13 }}>Nothing is outstanding on this list.</p>}

        <h4 style={h4}>Arrangement</h4>
        {open ? (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
            <label style={{ fontSize: 12 }}>Agreement date <input aria-label="Agreement date" type="date" style={inp} value={arr.agreementOn} onChange={e => setArr({ ...arr, agreementOn: e.target.value })} /></label>
            <input aria-label="Where the agreement is kept" style={{ ...inp, minWidth: 240 }} placeholder="Where the agreement is kept" value={arr.agreementRef} onChange={e => setArr({ ...arr, agreementRef: e.target.value })} />
            <input aria-label="Process for differences of opinion" style={{ ...inp, minWidth: 300 }} placeholder="How differences of opinion will be resolved" value={arr.disputeProcess} onChange={e => setArr({ ...arr, disputeProcess: e.target.value })} />
            <label style={{ fontSize: 12 }}>Archiving confirmed <input aria-label="Archiving confirmed on" type="date" style={inp} value={arr.archiveConfirmedOn} onChange={e => setArr({ ...arr, archiveConfirmedOn: e.target.value })} /></label>
            <button style={btn} onClick={() => call.mutate({ method: "put", path: "", body: { agreementOn: nul(arr.agreementOn), agreementRef: nul(arr.agreementRef), disputeProcess: nul(arr.disputeProcess), archiveConfirmedOn: nul(arr.archiveConfirmedOn) } })}>Save arrangement</button>
          </div>
        ) : (
          <div style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>
            Agreement: {o.arrangement?.agreementOn ?? "not recorded"}{o.arrangement?.agreementRef ? ` · ${o.arrangement.agreementRef}` : ""}
            {o.arrangement?.disputeProcess && <div>Differences of opinion: {o.arrangement.disputeProcess}</div>}
            {o.arrangement?.archiveConfirmedOn && <div>Archiving confirmed {o.arrangement.archiveConfirmedOn}</div>}
          </div>
        )}

        <h4 style={h4}>Firms</h4>
        {o.firms.map(f => (
          <div key={f.id} style={row}>
            <strong>{f.name}</strong>{f.own ? " (your firm)" : ""}{f.partner ? ` · partner ${f.partner}` : ""}
            · independence {f.independenceOn ?? "not recorded"} · quality management considered {f.qualityCheckedOn ?? "not recorded"}
            {f.qualityNote && <div style={{ color: "var(--hf-text-secondary)" }}>{f.qualityNote}</div>}
            {open && <> <button style={btn} onClick={() => call.mutate({ method: "delete", path: `/firms/${f.id}` })}>Remove {f.name}</button></>}
          </div>
        ))}
        {open && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
            <input aria-label="Firm name" style={inp} placeholder="Firm name" value={firm.name} onChange={e => setFirm({ ...firm, name: e.target.value })} />
            <label style={{ fontSize: 12 }}><input type="checkbox" checked={firm.own} onChange={e => setFirm({ ...firm, own: e.target.checked })} /> This is my firm</label>
            <input aria-label="Engagement partner" style={inp} placeholder="Engagement partner" value={firm.partner} onChange={e => setFirm({ ...firm, partner: e.target.value })} />
            <label style={{ fontSize: 12 }}>Independence <input aria-label="Independence confirmed on" type="date" style={inp} value={firm.independenceOn} onChange={e => setFirm({ ...firm, independenceOn: e.target.value })} /></label>
            <label style={{ fontSize: 12 }}>Quality management considered <input aria-label="Quality management considered on" type="date" style={inp} value={firm.qualityCheckedOn} onChange={e => setFirm({ ...firm, qualityCheckedOn: e.target.value })} /></label>
            <input aria-label="How quality management was considered" style={{ ...inp, minWidth: 220 }} placeholder="How it was considered" value={firm.qualityNote} onChange={e => setFirm({ ...firm, qualityNote: e.target.value })} />
            <button style={btn} disabled={!firm.name.trim()} onClick={() => { call.mutate({ method: "post", path: "/firms", body: { name: firm.name.trim(), own: firm.own, partner: nul(firm.partner), independenceOn: nul(firm.independenceOn), qualityCheckedOn: nul(firm.qualityCheckedOn), qualityNote: nul(firm.qualityNote) } }); setFirm({ name: "", own: false, partner: "", independenceOn: "", qualityCheckedOn: "", qualityNote: "" }) }}>Add firm</button>
          </div>
        )}

        <h4 style={h4}>Division of work</h4>
        {o.allocations.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Nothing recorded yet.</p>}
        {o.allocations.map(a => (
          <div key={a.id} style={row}>
            <strong>{a.area}</strong> · by {BASIS[a.basis] ?? a.basis} · {a.firmName ?? "done jointly"} · agreed {a.agreedOn ?? "not recorded"} · governance told {a.toldGovernanceOn ?? "not recorded"}
            {open && <> <button style={btn} onClick={() => call.mutate({ method: "delete", path: `/allocations/${a.id}` })}>Remove {a.area}</button></>}
          </div>
        ))}
        {open && o.firms.length > 0 && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
            <input aria-label="Area of work" style={{ ...inp, minWidth: 220 }} placeholder="Area of work" value={al.area} onChange={e => setAl({ ...al, area: e.target.value })} />
            <select aria-label="Division basis" style={inp} value={al.basis} onChange={e => setAl({ ...al, basis: e.target.value })}>{Object.entries(BASIS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
            <select aria-label="Performed by" style={inp} value={al.firmId} onChange={e => setAl({ ...al, firmId: e.target.value })}><option value="">Done jointly</option>{o.firms.map(f => <option key={f.id} value={f.id}>{f.name}</option>)}</select>
            <label style={{ fontSize: 12 }}>Agreed <input aria-label="Division agreed on" type="date" style={inp} value={al.agreedOn} onChange={e => setAl({ ...al, agreedOn: e.target.value })} /></label>
            <label style={{ fontSize: 12 }}>Governance told <input aria-label="Governance told on" type="date" style={inp} value={al.toldGovernanceOn} onChange={e => setAl({ ...al, toldGovernanceOn: e.target.value })} /></label>
            <button style={btn} disabled={!al.area.trim()} onClick={() => { call.mutate({ method: "post", path: "/allocations", body: { area: al.area.trim(), basis: al.basis, firmId: al.firmId || null, agreedOn: nul(al.agreedOn), toldGovernanceOn: nul(al.toldGovernanceOn) } }); setAl({ area: "", basis: al.basis, firmId: "", agreedOn: "", toldGovernanceOn: "" }) }}>Add area</button>
          </div>
        )}

        <h4 style={h4}>Cross-reviews</h4>
        {o.crossReviews.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Nothing recorded yet.</p>}
        {o.crossReviews.map(c => (
          <div key={c.id} style={row}>
            <strong>{STAGE[c.stage] ?? c.stage}</strong> · work of {c.firmName} · {METHOD[c.method] ?? c.method} · {c.reviewer} · {c.reviewedOn}
            <div style={{ color: "var(--hf-text-secondary)" }}>{c.itemsReviewed}</div>
          </div>
        ))}
        {open && o.firms.length > 0 && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
            <select aria-label="Review stage" style={inp} value={cr.stage} onChange={e => setCr({ ...cr, stage: e.target.value })}>{Object.entries(STAGE).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
            <select aria-label="Whose work was reviewed" style={inp} value={cr.firmId} onChange={e => setCr({ ...cr, firmId: e.target.value })}><option value="">Whose work…</option>{o.firms.map(f => <option key={f.id} value={f.id}>{f.name}</option>)}</select>
            <select aria-label="Review method" style={inp} value={cr.method} onChange={e => setCr({ ...cr, method: e.target.value })}>{Object.entries(METHOD).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
            <input aria-label="What was reviewed" style={{ ...inp, minWidth: 240 }} placeholder="Working papers or items reviewed" value={cr.itemsReviewed} onChange={e => setCr({ ...cr, itemsReviewed: e.target.value })} />
            <input aria-label="Reviewer" style={inp} placeholder="Reviewer" value={cr.reviewer} onChange={e => setCr({ ...cr, reviewer: e.target.value })} />
            <input aria-label="Review date" type="date" style={inp} value={cr.reviewedOn} onChange={e => setCr({ ...cr, reviewedOn: e.target.value })} />
            <button style={btn} disabled={!cr.firmId || !cr.itemsReviewed.trim() || !cr.reviewer.trim() || !cr.reviewedOn} onClick={() => { call.mutate({ method: "post", path: "/cross-reviews", body: { stage: cr.stage, firmId: cr.firmId, method: cr.method, itemsReviewed: cr.itemsReviewed.trim(), reviewer: cr.reviewer.trim(), reviewedOn: cr.reviewedOn } }); setCr({ ...cr, itemsReviewed: "", reviewer: "" }) }}>Add cross-review</button>
          </div>
        )}

        <h4 style={h4}>Differences of opinion</h4>
        {o.differences.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>None recorded.</p>}
        {o.differences.map(d => (
          <div key={d.id} style={row}>
            <strong>{d.topic}</strong> · raised {d.raisedOn} · {DIFF[d.status] ?? d.status}
            {d.detail && <div style={{ color: "var(--hf-text-secondary)" }}>{d.detail}</div>}
            {d.resolution && <div style={{ color: "var(--hf-text-secondary)" }}>Outcome ({d.resolvedOn}): {d.resolution}</div>}
            {open && d.status === "OPEN" && closing?.id !== d.id && <div style={{ marginTop: 3 }}>
              <button style={btn} onClick={() => setClosing({ id: d.id, status: "RESOLVED", resolution: "", resolvedOn: "" })}>Close {d.topic}</button></div>}
            {closing?.id === d.id && (
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
                <select aria-label="Outcome" style={inp} value={closing.status} onChange={e => setClosing({ ...closing, status: e.target.value })}><option value="RESOLVED">Resolved</option><option value="UNRESOLVED">Not resolved</option></select>
                <input aria-label="How it ended" style={{ ...inp, minWidth: 260 }} placeholder="How it was resolved, or what happens next" value={closing.resolution} onChange={e => setClosing({ ...closing, resolution: e.target.value })} />
                <input aria-label="Closed on" type="date" style={inp} value={closing.resolvedOn} onChange={e => setClosing({ ...closing, resolvedOn: e.target.value })} />
                <button style={btn} disabled={!closing.resolution.trim() || !closing.resolvedOn} onClick={() => { call.mutate({ method: "post", path: `/differences/${d.id}/close`, body: { status: closing.status, resolution: closing.resolution.trim(), resolvedOn: closing.resolvedOn } }); setClosing(null) }}>Confirm: close</button>
                <button style={btn} onClick={() => setClosing(null)}>Cancel</button>
              </div>
            )}
          </div>
        ))}
        {open && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
            <input aria-label="Difference topic" style={{ ...inp, minWidth: 240 }} placeholder="What the difference is about" value={df.topic} onChange={e => setDf({ ...df, topic: e.target.value })} />
            <input aria-label="Difference detail" style={{ ...inp, minWidth: 240 }} placeholder="Detail (optional)" value={df.detail} onChange={e => setDf({ ...df, detail: e.target.value })} />
            <input aria-label="Raised on" type="date" style={inp} value={df.raisedOn} onChange={e => setDf({ ...df, raisedOn: e.target.value })} />
            <button style={btn} disabled={!df.topic.trim() || !df.raisedOn} onClick={() => { call.mutate({ method: "post", path: "/differences", body: { topic: df.topic.trim(), detail: nul(df.detail), raisedOn: df.raisedOn } }); setDf({ topic: "", detail: "", raisedOn: "" }) }}>Add difference</button>
          </div>
        )}
      </>)}
    </section>
  )
}
