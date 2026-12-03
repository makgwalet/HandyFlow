// src/pages/recruitment-agency/AssessmentsPanel.tsx
//
// Assessments of a candidate: skills tests, psychometrics, reference and background checks. Each one keeps what it was, when,
// who did it, the result and score, and the result file. They are edited if wrong, never deleted. Background checks are
// sensitive, so the list is only loaded for people who may see candidate details.
import { useEffect, useRef, useState } from "react"
import { Card } from "../../components/DashboardBits"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import {
  ASSESSMENT_KIND_LABEL, type Assessment, type AssessmentInput, type AssessmentKind, type AssessmentResult,
} from "../../types/recruitmentAgency.types"
import { FAINT, INK, MUTED, Empty, ErrorBox, Field, Modal, ModalActions, btnPrimary, btnSecondary, inputStyle } from "./RecruitmentAgencyPage"

const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const fmtD = (iso: string) => new Date(iso + "T00:00:00").toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const today = () => new Date().toISOString().slice(0, 10)

const RESULT_TONE: Record<string, { c: string; bg: string; label: string }> = {
  PASS: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Pass" },
  FAIL: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", label: "Fail" },
  INCONCLUSIVE: { c: "var(--hf-warning-text, #92400e)", bg: "var(--hf-warning-soft, #fef3c7)", label: "Inconclusive" },
  PENDING: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)", label: "Pending" },
}

function Pill({ tone }: { tone: string }) {
  const t = RESULT_TONE[tone]
  return <span style={{ background: t.bg, color: t.c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700, whiteSpace: "nowrap" }}>{t.label}</span>
}

export function AssessmentsCard({ candidateId, roles, canEdit }: { candidateId: string; roles: { id: string; title: string }[]; canEdit: boolean }) {
  const [items, setItems] = useState<Assessment[] | null>(null)
  const [error, setError] = useState("")
  const [editing, setEditing] = useState<Assessment | "new" | null>(null)

  const load = () => { recruitmentAgencyApi.getAssessments(candidateId).then(setItems).catch(e => setError(msg(e, "Could not load the assessments"))) }
  useEffect(load, [candidateId])

  const open = async (a: Assessment) => {
    try {
      const blob = await recruitmentAgencyApi.downloadAssessmentFile(a.id)
      const u = URL.createObjectURL(blob)
      const el = document.createElement("a")
      el.href = u; el.download = a.fileName ?? "assessment-result"
      document.body.appendChild(el); el.click(); el.remove(); URL.revokeObjectURL(u)
    } catch (e: any) { setError(msg(e, "Could not open the file")) }
  }

  return (
    <Card title="Assessments and checks">
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
        <span style={{ fontSize: 12, color: MUTED }}>Skills tests, psychometrics, reference and background checks, with the result and the report.</span>
        {canEdit && <button onClick={() => setEditing("new")} style={btnPrimary}>+ Record</button>}
      </div>
      {error ? <ErrorBox text={error} /> : !items ? <Empty text="Loading…" /> : items.length === 0
        ? <div style={{ fontSize: 12.5, color: MUTED }}>Nothing recorded yet.</div>
        : (
          <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            {items.map(a => (
              <div key={a.id} style={{ padding: "8px 12px", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                  <div>
                    <span style={{ fontWeight: 700, fontSize: 13, color: INK }}>{a.title}</span>
                    <span style={{ fontSize: 12, color: MUTED }}> · {ASSESSMENT_KIND_LABEL[a.kind]} · {fmtD(a.assessedOn)}{a.roleTitle ? ` · for ${a.roleTitle}` : ""}</span>
                  </div>
                  <Pill tone={a.status === "PENDING" ? "PENDING" : a.result ?? "INCONCLUSIVE"} />
                </div>
                <div style={{ fontSize: 12, color: MUTED, marginTop: 3 }}>
                  {[a.provider, a.score != null && a.maxScore != null ? `Score ${a.score} / ${a.maxScore}${a.percent != null ? ` (${a.percent}%)` : ""}` : null, a.recordedByName && `Recorded by ${a.recordedByName}`].filter(Boolean).join(" · ")}
                </div>
                {a.notes && <div style={{ fontSize: 12, color: INK, marginTop: 3, whiteSpace: "pre-wrap" }}>{a.notes}</div>}
                <div style={{ display: "flex", gap: 6, marginTop: 6 }}>
                  {a.hasFile && <button onClick={() => open(a)} style={btnSecondary}>Open {a.fileName ?? "file"}</button>}
                  {canEdit && <button onClick={() => setEditing(a)} style={btnSecondary}>Edit</button>}
                </div>
              </div>
            ))}
          </div>
        )}
      {editing && <AssessmentModal candidateId={candidateId} existing={editing === "new" ? null : editing} roles={roles}
        onClose={() => setEditing(null)} onSaved={() => { setEditing(null); load() }} />}
    </Card>
  )
}

function AssessmentModal({ candidateId, existing, roles, onClose, onSaved }: {
  candidateId: string; existing: Assessment | null; roles: { id: string; title: string }[]; onClose: () => void; onSaved: () => void
}) {
  const [kind, setKind] = useState<AssessmentKind>(existing?.kind ?? "SKILLS_TEST")
  const [title, setTitle] = useState(existing?.title ?? "")
  const [provider, setProvider] = useState(existing?.provider ?? "")
  const [on, setOn] = useState(existing?.assessedOn ?? today())
  const [status, setStatus] = useState<"PENDING" | "COMPLETED">(existing?.status ?? "COMPLETED")
  const [result, setResult] = useState<AssessmentResult | "">(existing?.result ?? "PASS")
  const [score, setScore] = useState(existing?.score != null ? String(existing.score) : "")
  const [max, setMax] = useState(existing?.maxScore != null ? String(existing.maxScore) : "")
  const [role, setRole] = useState(existing?.requisitionId ?? "")
  const [notes, setNotes] = useState(existing?.notes ?? "")
  const file = useRef<HTMLInputElement>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    setSaving(true); setError("")
    const done = status === "COMPLETED"
    const body: AssessmentInput = {
      requisitionId: role || null, kind, title, provider: provider || null, assessedOn: on, status,
      result: done ? (result || null) : null, score: done && score !== "" ? Number(score) : null, maxScore: done && max !== "" ? Number(max) : null, notes: notes || null,
    }
    try {
      const saved = existing ? await recruitmentAgencyApi.updateAssessment(existing.id, body) : await recruitmentAgencyApi.createAssessment(candidateId, body)
      const f = file.current?.files?.[0]
      if (f) {
        try { await recruitmentAgencyApi.uploadAssessmentFile(saved.id, f) }
        catch (e: any) { setError(`Saved, but the file was not attached: ${msg(e, "upload failed")}`); setSaving(false); return }
      }
      onSaved()
    } catch (e: any) { setError(msg(e, "Could not save")); setSaving(false) }
  }

  return (
    <Modal title={existing ? "Edit assessment" : "Record an assessment"} onClose={onClose}>
      {error && <ErrorBox text={error} />}
      <Field label="Kind"><select value={kind} onChange={e => setKind(e.target.value as AssessmentKind)} style={inputStyle}>
        {(Object.keys(ASSESSMENT_KIND_LABEL) as AssessmentKind[]).map(k => <option key={k} value={k}>{ASSESSMENT_KIND_LABEL[k]}</option>)}
      </select></Field>
      <Field label="Name"><input value={title} onChange={e => setTitle(e.target.value)} maxLength={120} placeholder={kind === "REFERENCE_CHECK" ? "Reference: previous manager" : "Excel test"} style={inputStyle} /></Field>
      <Field label={kind === "REFERENCE_CHECK" ? "Referee" : "Provider"}><input value={provider} onChange={e => setProvider(e.target.value)} maxLength={120} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Date"><input type="date" value={on} onChange={e => setOn(e.target.value)} style={inputStyle} /></Field>
        <Field label="Status"><select value={status} onChange={e => setStatus(e.target.value as "PENDING" | "COMPLETED")} style={inputStyle}>
          <option value="COMPLETED">Completed</option><option value="PENDING">Pending (booked)</option>
        </select></Field>
      </div>
      {status === "COMPLETED" && (
        <>
          <Field label="Result"><select value={result} onChange={e => setResult(e.target.value as AssessmentResult)} style={inputStyle}>
            <option value="PASS">Pass</option><option value="FAIL">Fail</option><option value="INCONCLUSIVE">Inconclusive</option>
          </select></Field>
          <div style={{ display: "flex", gap: 10 }}>
            <Field label="Score (optional)"><input type="number" min={0} value={score} onChange={e => setScore(e.target.value)} style={inputStyle} /></Field>
            <Field label="Out of"><input type="number" min={1} value={max} onChange={e => setMax(e.target.value)} style={inputStyle} /></Field>
          </div>
        </>
      )}
      {roles.length > 0 && (
        <Field label="For which role (optional)"><select value={role} onChange={e => setRole(e.target.value)} style={inputStyle}>
          <option value="">Not for a particular role</option>{roles.map(r => <option key={r.id} value={r.id}>{r.title}</option>)}
        </select></Field>
      )}
      <Field label="Notes"><textarea value={notes} onChange={e => setNotes(e.target.value)} rows={3} maxLength={2000} style={{ ...inputStyle, fontFamily: "inherit" }} /></Field>
      <Field label={existing?.hasFile ? "Replace the result file (PDF, Word or picture, 10 MB at most)" : "Result file (optional; PDF, Word or picture, 10 MB at most)"}>
        <input ref={file} type="file" accept=".pdf,.doc,.docx,.png,.jpg,.jpeg" style={{ fontSize: 12, color: FAINT }} />
      </Field>
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save" />
    </Modal>
  )
}
