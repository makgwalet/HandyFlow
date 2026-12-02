// src/pages/recruitment-agency/ApplicationsPanel.tsx
//
// The step before the client sees anyone: candidates being considered for a role. Add from the pool, screen and score,
// shortlist, then submit. Submitting uses the same consent and agreement checks as any submission and creates the placement.
import { useEffect, useState } from "react"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import { APPLICATION_SOURCES, type Application, type Candidate, type RoleMatches } from "../../types/recruitmentAgency.types"

const BORDER = "var(--hf-border)"
const INK = "var(--hf-text)"
const MUTED = "var(--hf-text-muted)"
const FAINT = "var(--hf-text-faint)"
const NAVY = "var(--hf-primary)"
const NAVY_TEXT = "var(--hf-primary-text)"

const inputStyle: React.CSSProperties = { width: "100%", padding: "8px 10px", border: `1.5px solid ${BORDER}`, borderRadius: 6, fontSize: 13, boxSizing: "border-box" }
const btnPrimary: React.CSSProperties = { padding: "6px 12px", background: NAVY, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 6, fontSize: 12, fontWeight: 700, cursor: "pointer" }
const btnSecondary: React.CSSProperties = { padding: "5px 10px", background: "var(--hf-surface)", color: NAVY_TEXT, border: `1px solid ${NAVY}`, borderRadius: 6, fontSize: 11.5, fontWeight: 700, cursor: "pointer" }

const message = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

const STAGE_TONE: Record<string, string> = {
  APPLIED: "var(--hf-surface-sunken)", SCREENING: "var(--hf-info-soft)", SHORTLISTED: "var(--hf-success-soft)",
  SUBMITTED: "var(--hf-success-soft)", REJECTED: "var(--hf-danger-soft)", WITHDRAWN: "var(--hf-surface-sunken)",
}

function Modal({ title, onClose, children, width = 460 }: { title: string; onClose: () => void; children: React.ReactNode; width?: number }) {
  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }} onClick={onClose}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 12, padding: 24, width, maxHeight: "85vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }} onClick={e => e.stopPropagation()}>
        <h3 style={{ margin: "0 0 16px", fontSize: 15, fontWeight: 800, color: INK }}>{title}</h3>
        {children}
      </div>
    </div>
  )
}
const ErrorBox = ({ text }: { text: string }) =>
  <div role="alert" style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 6, fontSize: 12.5, color: "var(--hf-danger-text)", marginBottom: 12 }}>{text}</div>

export function ApplicationsPanel({ requisitionId, open, onSubmitted }: { requisitionId: string; open: boolean; onSubmitted: () => void }) {
  const [items, setItems] = useState<Application[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [showAdd, setShowAdd] = useState(false)
  const [screening, setScreening] = useState<Application | null>(null)
  const [rejecting, setRejecting] = useState<Application | null>(null)
  const [busy, setBusy] = useState<string | null>(null)

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getApplications(requisitionId).then(setItems).catch(e => setError(message(e, "Could not load the candidates being considered"))).finally(() => setLoading(false))
  }
  useEffect(refetch, [requisitionId])

  const run = async (id: string, action: () => Promise<unknown>, after?: () => void) => {
    setBusy(id); setError("")
    try { await action(); refetch(); after?.() }
    catch (e: any) { setError(message(e, "That did not work")) }
    finally { setBusy(null) }
  }

  const live = items.filter(a => !["REJECTED", "WITHDRAWN"].includes(a.stage))

  return (
    <div style={{ marginBottom: 22 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
        <h3 style={{ fontSize: 13.5, fontWeight: 800, color: INK, margin: 0 }}>Being considered <span style={{ fontWeight: 500, color: FAINT }}>({live.length})</span></h3>
        <button onClick={() => setShowAdd(true)} disabled={!open} style={btnPrimary}>+ Add candidate</button>
      </div>
      {error && <ErrorBox text={error} />}
      {loading ? <div style={{ color: FAINT, fontSize: 13 }}>Loading…</div> : items.length === 0 ? (
        <div style={{ color: FAINT, fontSize: 12.5, padding: "8px 0" }}>Nobody is being considered yet. Add candidates from the pool, screen them, then submit the shortlisted ones to the client.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
          {items.map(a => (
            <div key={a.id} style={{ padding: "10px 14px", background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, opacity: a.stage === "REJECTED" || a.stage === "WITHDRAWN" ? 0.6 : 1 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                <div>
                  <span style={{ fontWeight: 700, fontSize: 13, color: INK }}>{a.candidateName}</span>
                  {a.candidateTitle && <span style={{ fontSize: 12, color: MUTED }}> · {a.candidateTitle}</span>}
                </div>
                <span style={{ fontSize: 11, fontWeight: 700, padding: "2px 8px", borderRadius: 10, background: STAGE_TONE[a.stage] ?? STAGE_TONE.APPLIED, color: INK }}>{a.stage.replace("_", " ")}</span>
              </div>
              {(a.screeningScore != null || a.screeningNotes) && (
                <div style={{ fontSize: 12, color: MUTED, marginTop: 3 }}>
                  {a.screeningScore != null && `Score ${a.screeningScore}/5`}{a.screeningScore != null && a.screeningNotes ? " · " : ""}{a.screeningNotes}
                </div>
              )}
              {a.stage === "REJECTED" && a.rejectionReason && <div style={{ fontSize: 11.5, color: FAINT, marginTop: 2 }}>Rejected: {a.rejectionReason}</div>}
              {["APPLIED", "SCREENING", "SHORTLISTED"].includes(a.stage) && (
                <div style={{ display: "flex", gap: 6, marginTop: 8, flexWrap: "wrap" }}>
                  <button onClick={() => setScreening(a)} style={btnSecondary}>Screen</button>
                  {a.stage === "APPLIED" && <button disabled={busy === a.id} onClick={() => run(a.id, () => recruitmentAgencyApi.moveApplication(a.id, "SCREENING"))} style={btnSecondary}>Start screening</button>}
                  {a.stage === "SCREENING" && <button disabled={busy === a.id} onClick={() => run(a.id, () => recruitmentAgencyApi.moveApplication(a.id, "SHORTLISTED"))} style={btnSecondary}>Shortlist</button>}
                  {a.stage === "SHORTLISTED" && <button disabled={busy === a.id || !open} onClick={() => run(a.id, () => recruitmentAgencyApi.submitApplication(a.id), onSubmitted)} style={btnPrimary}>{busy === a.id ? "…" : "Submit to client"}</button>}
                  <button onClick={() => setRejecting(a)} style={{ ...btnSecondary, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>Reject</button>
                  <button disabled={busy === a.id} onClick={() => run(a.id, () => recruitmentAgencyApi.moveApplication(a.id, "WITHDRAWN"))} style={{ ...btnSecondary, color: MUTED, borderColor: BORDER }}>Withdrawn</button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
      {showAdd && <AddCandidateModal requisitionId={requisitionId} onClose={() => setShowAdd(false)} onAdded={() => { setShowAdd(false); refetch() }} />}
      {screening && <ScreenModal application={screening} onClose={() => setScreening(null)} onSaved={() => { setScreening(null); refetch() }} />}
      {rejecting && <RejectModal application={rejecting} onClose={() => setRejecting(null)} onDone={() => { setRejecting(null); refetch() }} />}
    </div>
  )
}

function AddCandidateModal({ requisitionId, onClose, onAdded }: { requisitionId: string; onClose: () => void; onAdded: () => void }) {
  const [search, setSearch] = useState("")
  const [results, setResults] = useState<Candidate[]>([])
  const [source, setSource] = useState("DATABASE")
  const [adding, setAdding] = useState<string | null>(null)
  const [error, setError] = useState("")
  const [tab, setTab] = useState<"matches" | "search">("matches")
  const [matches, setMatches] = useState<RoleMatches | null>(null)
  const [matchError, setMatchError] = useState("")

  useEffect(() => {
    recruitmentAgencyApi.getRoleMatches(requisitionId)
      .then(m => { setMatches(m); if (!m.hasCriteria) setTab("search") })
      .catch(e => { setMatchError(message(e, "Could not work out the best matches")); setTab("search") })
  }, [requisitionId])

  useEffect(() => {
    const t = setTimeout(() => { recruitmentAgencyApi.searchCandidates(search).then(r => setResults(r.content)).catch(() => setResults([])) }, 250)
    return () => clearTimeout(t)
  }, [search])

  const add = async (id: string) => {
    setAdding(id); setError("")
    try { await recruitmentAgencyApi.addApplication(requisitionId, id, source); onAdded() }
    catch (e: any) { setError(message(e, "Could not add this candidate")); setAdding(null) }
  }

  return (
    <Modal title="Add a candidate to this role" onClose={onClose} width={640}>
      <div role="tablist" style={{ display: "flex", gap: 4, borderBottom: `1px solid ${BORDER}`, marginBottom: 12 }}>
        {([["matches", "Best matches"], ["search", "Search the pool"]] as const).map(([k, label]) => (
          <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}
            style={{ padding: "7px 12px", fontSize: 12.5, fontWeight: tab === k ? 700 : 500, color: tab === k ? NAVY_TEXT : MUTED, background: "none", border: "none", cursor: "pointer",
              borderBottom: tab === k ? `2px solid ${NAVY}` : "2px solid transparent", marginBottom: -1 }}>{label}</button>
        ))}
      </div>
      <select value={source} onChange={e => setSource(e.target.value)} style={{ ...inputStyle, marginBottom: 10 }} aria-label="Where this candidate came from">
        {APPLICATION_SOURCES.map(s => <option key={s.value} value={s.value}>Came from: {s.label}</option>)}
      </select>
      {error && <ErrorBox text={error} />}
      {tab === "matches" ? (
        <div style={{ maxHeight: 380, overflowY: "auto" }}>
          {matchError && <ErrorBox text={matchError} />}
          {!matches && !matchError && <div style={{ padding: 16, color: FAINT, fontSize: 13, textAlign: "center" }}>Working out the best matches…</div>}
          {matches && matches.hasCriteria && (
            <div style={{ fontSize: 11.5, color: FAINT, marginBottom: 8 }}>
              Compared with the {matches.considered} active candidates not yet on this role
              {matches.alreadyOnRole > 0 ? ` (${matches.alreadyOnRole} already on it)` : ""}. A score is how much of what the role asks for is on the candidate's record.
            </div>
          )}
          {matches && matches.hasCriteria && matches.matches.length === 0 && (
            <div style={{ padding: 16, color: FAINT, fontSize: 13, textAlign: "center" }}>
              Nobody on record matches yet. Search the pool, or add candidates.
            </div>
          )}
          {matches?.matches.map(m => (
            <div key={m.candidateId} style={{ display: "flex", gap: 12, padding: "10px 0", borderBottom: `1px solid ${BORDER}` }}>
              <div title="How much of what the role asks for is on the record" style={{ minWidth: 44, height: 44, borderRadius: 22, display: "flex", alignItems: "center", justifyContent: "center", fontWeight: 800, fontSize: 14,
                background: m.score >= 75 ? "var(--hf-success-soft)" : m.score >= 50 ? "var(--hf-info-soft)" : "var(--hf-surface-sunken)", color: INK }}>{m.score}</div>
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: INK }}>{m.fullName}
                  <span style={{ fontWeight: 400, color: FAINT, fontSize: 11.5 }}> · {[m.currentTitle, m.city, m.yearsExperience != null && `${m.yearsExperience} yrs`].filter(Boolean).join(" · ") || "No details yet"}</span>
                </div>
                <ul style={{ margin: "4px 0 0", paddingLeft: 16, fontSize: 11.5, color: MUTED }}>
                  {m.reasons.map(r => <li key={r}>{r}</li>)}
                </ul>
                {m.warnings.length > 0 && (
                  <ul style={{ margin: "4px 0 0", paddingLeft: 16, fontSize: 11.5, color: "var(--hf-warning-text, #92400e)" }}>
                    {m.warnings.map(w => <li key={w}>{w}</li>)}
                  </ul>
                )}
              </div>
              <button onClick={() => add(m.candidateId)} disabled={adding === m.candidateId} style={{ ...btnPrimary, alignSelf: "center" }}>{adding === m.candidateId ? "…" : "Add"}</button>
            </div>
          ))}
        </div>
      ) : (<>
      {matches && !matches.hasCriteria && (
        <div style={{ fontSize: 12, color: MUTED, background: "var(--hf-surface-sunken)", borderRadius: 6, padding: "8px 10px", marginBottom: 10 }}>
          This role does not say enough to rank candidates yet. Add must-have skills, experience, location or a start date to the role to get a best-matches list.
        </div>
      )}
      <input placeholder="Search the candidate pool…" value={search} onChange={e => setSearch(e.target.value)} style={{ ...inputStyle, marginBottom: 8 }} autoFocus />
      <div style={{ maxHeight: 260, overflowY: "auto" }}>
        {results.map(c => (
          <div key={c.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "8px 0", borderBottom: `1px solid ${BORDER}` }}>
            <div>
              <div style={{ fontSize: 13, fontWeight: 700, color: INK }}>{c.fullName}</div>
              <div style={{ fontSize: 11.5, color: FAINT }}>{c.currentTitle ?? "No title set"}{c.status === "DO_NOT_CONTACT" ? " · do not contact" : ""}</div>
            </div>
            <button onClick={() => add(c.id)} disabled={adding === c.id || c.status === "DO_NOT_CONTACT"} style={btnPrimary}>{adding === c.id ? "…" : "Add"}</button>
          </div>
        ))}
        {results.length === 0 && <div style={{ padding: 16, color: FAINT, fontSize: 13, textAlign: "center" }}>No candidates found. Add them in the Candidate Pool tab first.</div>}
      </div>
      </>)}
      <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 14 }}><button onClick={onClose} style={btnSecondary}>Close</button></div>
    </Modal>
  )
}

function ScreenModal({ application, onClose, onSaved }: { application: Application; onClose: () => void; onSaved: () => void }) {
  const [score, setScore] = useState(application.screeningScore != null ? String(application.screeningScore) : "")
  const [notes, setNotes] = useState(application.screeningNotes ?? "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const save = async () => {
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.screenApplication(application.id, score === "" ? null : Number(score), notes.trim() || null); onSaved() }
    catch (e: any) { setError(message(e, "Could not save the screening")); setSaving(false) }
  }
  return (
    <Modal title={`Screening: ${application.candidateName}`} onClose={onClose}>
      <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: MUTED, marginBottom: 4 }}>Score (1 to 5)</label>
      <select value={score} onChange={e => setScore(e.target.value)} style={{ ...inputStyle, marginBottom: 12 }}>
        <option value="">Not scored</option>
        {[1, 2, 3, 4, 5].map(n => <option key={n} value={n}>{n}</option>)}
      </select>
      <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: MUTED, marginBottom: 4 }}>Notes</label>
      <textarea value={notes} onChange={e => setNotes(e.target.value)} style={{ ...inputStyle, minHeight: 80, fontFamily: "inherit", marginBottom: 12 }} />
      {error && <ErrorBox text={error} />}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button onClick={onClose} style={btnSecondary}>Cancel</button>
        <button onClick={save} disabled={saving} style={btnPrimary}>{saving ? "Saving…" : "Save"}</button>
      </div>
    </Modal>
  )
}

function RejectModal({ application, onClose, onDone }: { application: Application; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const go = async () => {
    if (!reason.trim()) { setError("Say why this candidate is being rejected"); return }
    setSaving(true); setError("")
    try { await recruitmentAgencyApi.moveApplication(application.id, "REJECTED", reason.trim()); onDone() }
    catch (e: any) { setError(message(e, "Could not reject")); setSaving(false) }
  }
  return (
    <Modal title={`Reject ${application.candidateName}`} onClose={onClose}>
      <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: MUTED, marginBottom: 4 }}>Reason *</label>
      <textarea value={reason} onChange={e => setReason(e.target.value)} style={{ ...inputStyle, minHeight: 70, fontFamily: "inherit", marginBottom: 12 }} />
      {error && <ErrorBox text={error} />}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
        <button onClick={onClose} style={btnSecondary}>Cancel</button>
        <button onClick={go} disabled={saving} style={{ ...btnPrimary, background: "var(--hf-danger)" }}>{saving ? "…" : "Reject"}</button>
      </div>
    </Modal>
  )
}
