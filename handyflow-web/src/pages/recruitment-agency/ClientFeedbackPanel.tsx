// src/pages/recruitment-agency/ClientFeedbackPanel.tsx
//
// What clients have said about this candidate: proceed, hold or reject, with a rating and a comment. Clients can give it in the
// portal; the recruiter can also record what was said on a call or in an email. It is kept as a history and never edited.
// Recording feedback does not move the candidate or reject anyone; that stays a decision for the recruiter.
import { useEffect, useState } from "react"
import { Card } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import { FEEDBACK_VERDICT_LABEL, type ClientFeedback, type FeedbackVerdict, type Interview } from "../../types/recruitmentAgency.types"
import { MUTED, INK, Empty, ErrorBox, Field, Modal, ModalActions, btnPrimary, inputStyle } from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const fmtT = (iso: string) => new Date(iso).toLocaleString("en-ZA", { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" })

const TONE: Record<FeedbackVerdict, { c: string; bg: string }> = {
  PROCEED: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
  HOLD: { c: "var(--hf-warning-text, #92400e)", bg: "var(--hf-warning-soft, #fef3c7)" },
  REJECT: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
}

export function ClientFeedbackCard({ candidateId, placements, canRecord }: {
  candidateId: string; placements: { id: string; roleTitle: string; clientName: string }[]; canRecord: boolean
}) {
  const [items, setItems] = useState<ClientFeedback[] | null>(null)
  const [error, setError] = useState("")
  const [adding, setAdding] = useState(false)

  const load = () => { recruitmentAgencyApi.getClientFeedback(candidateId).then(setItems).catch(e => setError(msg(e, "Could not load the client feedback"))) }
  useEffect(load, [candidateId])

  return (
    <Card title="Client feedback">
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
        <span style={{ fontSize: 12, color: MUTED }}>What the client thought of this candidate. It does not move the candidate on its own.</span>
        {canRecord && placements.length > 0 && <button onClick={() => setAdding(true)} style={btnPrimary}>+ Record</button>}
      </div>
      {error ? <ErrorBox text={error} /> : !items ? <Empty text="Loading…" /> : items.length === 0
        ? <div style={{ fontSize: 12.5, color: MUTED }}>No client feedback yet.{placements.length === 0 ? " It can be recorded once the candidate has been put forward to a client." : ""}</div>
        : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {items.map(f => (
              <div key={f.id} style={{ padding: "8px 12px", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                  <span style={{ fontSize: 13, fontWeight: 700, color: INK }}>{f.clientName ?? "Client"}{f.roleTitle ? ` · ${f.roleTitle}` : ""}</span>
                  <span style={{ background: TONE[f.verdict].bg, color: TONE[f.verdict].c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700, whiteSpace: "nowrap" }}>
                    {FEEDBACK_VERDICT_LABEL[f.verdict]}
                  </span>
                </div>
                <div style={{ fontSize: 12, color: MUTED, marginTop: 3 }}>
                  {[`From ${f.givenByName}`, f.rating != null ? `Rating ${f.rating} / 5` : null, fmtT(f.createdAt),
                    f.source === "CLIENT_PORTAL" ? "Given in the client portal" : f.recordedByName ? `Recorded by ${f.recordedByName}` : null].filter(Boolean).join(" · ")}
                </div>
                {f.comment && <div style={{ fontSize: 12.5, color: INK, marginTop: 3, whiteSpace: "pre-wrap" }}>{f.comment}</div>}
              </div>
            ))}
          </div>
        )}
      {adding && <FeedbackModal candidateId={candidateId} placements={placements} onClose={() => setAdding(false)} onSaved={() => { setAdding(false); load() }} />}
    </Card>
  )
}

function FeedbackModal({ candidateId, placements, onClose, onSaved }: {
  candidateId: string; placements: { id: string; roleTitle: string; clientName: string }[]; onClose: () => void; onSaved: () => void
}) {
  const [placementId, setPlacementId] = useState(placements[0]?.id ?? "")
  const [interviewId, setInterviewId] = useState("")
  const [interviews, setInterviews] = useState<Interview[]>([])
  const [verdict, setVerdict] = useState<FeedbackVerdict>("PROCEED")
  const [rating, setRating] = useState("")
  const [comment, setComment] = useState("")
  const [by, setBy] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => { recruitmentAgencyApi.getCandidateInterviews(candidateId).then(setInterviews).catch(() => setInterviews([])) }, [candidateId])

  const submit = async () => {
    if (!placementId) { setError("Choose who the candidate was put forward to"); return }
    if (!by.trim()) { setError("Say who at the client gave this feedback"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.recordClientFeedback(candidateId, {
        placementId, interviewId: interviewId || null, verdict, rating: rating ? Number(rating) : null, comment: comment || null, givenByName: by,
      })
      onSaved()
    } catch (e: any) { setError(msg(e, "Could not save")); setSaving(false) }
  }

  return (
    <Modal title="Record client feedback" onClose={onClose}>
      <Field label="Put forward to">
        <select value={placementId} onChange={e => setPlacementId(e.target.value)} style={inputStyle}>
          {placements.map(p => <option key={p.id} value={p.id}>{p.clientName} · {p.roleTitle}</option>)}
        </select>
      </Field>
      <Field label="About an interview (optional)">
        <select value={interviewId} onChange={e => setInterviewId(e.target.value)} style={inputStyle}>
          <option value="">Not about one interview</option>
          {interviews.map(i => <option key={i.id} value={i.id}>{i.roleTitle ?? "Interview"} · {new Date(i.scheduledAt).toLocaleDateString("en-ZA")}</option>)}
        </select>
      </Field>
      <Field label="Who at the client said this">
        <input value={by} onChange={e => setBy(e.target.value)} placeholder="e.g. Pat Naidoo" style={inputStyle} />
      </Field>
      <Field label="Their view">
        <select value={verdict} onChange={e => setVerdict(e.target.value as FeedbackVerdict)} style={inputStyle}>
          {(Object.keys(FEEDBACK_VERDICT_LABEL) as FeedbackVerdict[]).map(v => <option key={v} value={v}>{FEEDBACK_VERDICT_LABEL[v]}</option>)}
        </select>
      </Field>
      <Field label="Rating (optional)">
        <select value={rating} onChange={e => setRating(e.target.value)} style={inputStyle}>
          <option value="">No rating</option>
          {[1, 2, 3, 4, 5].map(n => <option key={n} value={n}>{n} / 5</option>)}
        </select>
      </Field>
      <Field label={verdict === "REJECT" ? "Why (required)" : "Comment (optional)"}>
        <textarea value={comment} onChange={e => setComment(e.target.value)} rows={3} maxLength={1000} style={inputStyle} />
      </Field>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save feedback" />
    </Modal>
  )
}
