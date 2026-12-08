// src/pages/fleet/AccidentCase.tsx
//
// One accident case opened up: the insurance claim, the repair, and the files (photos, police report, quotes).
// The server decides what is allowed (a closed case is read-only, claim steps must follow in order); this panel shows its message.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { CLAIM_LABEL, EVIDENCE_TYPES, claimBody, claimChoices, claimFormOf, claimProblem, evidenceProblem, fileSize, repairBody, repairFormOf, repairProblem, type ClaimForm, type RepairForm } from "./accidentCase.logic"

export interface CaseAccident {
  id: string; referenceNumber: string; occurredAt: string; status: string
  claimStatus: string | null; claimInsurer?: string | null; claimNumber: string | null; claimExcess?: number | null; assessorName?: string | null
  assessmentDate?: string | null; claimSubmittedAt?: string | null; claimSettlementAmount?: number | null; claimSettledAt?: string | null
  repairer?: string | null; repairCost?: number | null; returnedToServiceAt?: string | null; evidenceCount: number
}
interface Evidence { id: string; type: string; description: string | null; fileName: string; sizeBytes: number; uploadedAt: string }

const errorOf = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Something went wrong. Try again."
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 12 }
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-2, #eef2f6)", color: "var(--hf-text)" }
const row: React.CSSProperties = { display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 10 }
const H = ({ children }: { children: React.ReactNode }) => <p style={{ fontSize: 12, fontWeight: 800, textTransform: "uppercase", letterSpacing: 0.5, color: "var(--hf-text-faint)", margin: "14px 0 6px" }}>{children}</p>
const L = ({ label, children }: { label: string; children: React.ReactNode }) => <div style={{ display: "flex", flexDirection: "column", gap: 3, fontSize: 11.5, color: "var(--hf-text-muted)" }}><span>{label}</span>{children}</div>
const Err = ({ text }: { text: string | null }) => (text ? <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5, marginTop: 6 }}>{text}</div> : null)

function ClaimSection({ a, canManage, onSaved }: { a: CaseAccident; canManage: boolean; onSaved: () => void }) {
  const [f, setF] = useState<ClaimForm>(claimFormOf(a))
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)
  const set = (k: keyof ClaimForm) => (v: string) => { setF(p => ({ ...p, [k]: v })); setError(null); setSaved(false) }
  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/fleet/accidents/${a.id}/claim`, claimBody(f)),
    onSuccess: () => { setSaved(true); onSaved() }, onError: e => setError(errorOf(e)),
  })
  const problem = claimProblem(f)
  const inp = (label: string, k: keyof ClaimForm, type = "text", w = 160) => (
    <L label={label}><input aria-label={label} type={type} disabled={!canManage} style={{ ...field, width: w }} value={f[k]} onChange={e => set(k)(e.target.value)} /></L>
  )
  return (
    <div>
      <H>Insurance claim</H>
      <div style={row}>
        <L label="Claim status"><select aria-label="Claim status" disabled={!canManage} style={field} value={f.status} onChange={e => set("status")(e.target.value)}>
          {claimChoices(a.claimStatus).map(s => <option key={s} value={s}>{CLAIM_LABEL[s]}</option>)}
        </select></L>
        {inp("Insurer", "insurer", "text", 200)}{inp("Claim number", "claimNumber")}{inp("Excess (R)", "excess", "number", 110)}
      </div>
      <div style={row}>
        {inp("Assessor", "assessorName", "text", 200)}{inp("Assessment date", "assessmentDate", "date")}{inp("Submitted on", "submittedAt", "date")}
        {f.status === "SETTLED" && <>{inp("Settlement amount (R)", "settlementAmount", "number", 150)}{inp("Settled on", "settledAt", "date")}</>}
      </div>
      {canManage && <button type="button" style={{ ...btn, opacity: problem || save.isPending ? 0.5 : 1 }} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save claim</button>}
      {canManage && problem && <span style={{ marginLeft: 10, fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
      {saved && <span role="status" style={{ marginLeft: 10, fontSize: 12.5 }}>Claim saved.</span>}
      <Err text={error} />
    </div>
  )
}

function RepairSection({ a, canManage, onSaved }: { a: CaseAccident; canManage: boolean; onSaved: () => void }) {
  const [f, setF] = useState<RepairForm>(repairFormOf(a))
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)
  const set = (k: keyof RepairForm) => (v: string) => { setF(p => ({ ...p, [k]: v })); setError(null); setSaved(false) }
  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/fleet/accidents/${a.id}/repair`, repairBody(f)),
    onSuccess: () => { setSaved(true); onSaved() }, onError: e => setError(errorOf(e)),
  })
  const problem = repairProblem(f, a.occurredAt.slice(0, 10))
  return (
    <div>
      <H>Repair</H>
      <div style={row}>
        <L label="Repairer"><input aria-label="Repairer" disabled={!canManage} style={{ ...field, width: 220 }} value={f.repairer} onChange={e => set("repairer")(e.target.value)} /></L>
        <L label="Repair cost (R)"><input aria-label="Repair cost" type="number" min="0" disabled={!canManage} style={{ ...field, width: 130 }} value={f.repairCost} onChange={e => set("repairCost")(e.target.value)} /></L>
        <L label="Back in service on"><input aria-label="Back in service on" type="date" disabled={!canManage} style={field} value={f.returnedToServiceAt} onChange={e => set("returnedToServiceAt")(e.target.value)} /></L>
      </div>
      {canManage && <button type="button" style={{ ...btn, opacity: problem || save.isPending ? 0.5 : 1 }} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save repair</button>}
      {canManage && problem && <span style={{ marginLeft: 10, fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
      {saved && <span role="status" style={{ marginLeft: 10, fontSize: 12.5 }}>Repair saved.</span>}
      <Err text={error} />
    </div>
  )
}

function EvidenceSection({ a, canManage, canAdmin, onChanged }: { a: CaseAccident; canManage: boolean; canAdmin: boolean; onChanged: () => void }) {
  const qc = useQueryClient()
  const base = `/api/v1/fleet/accidents/${a.id}/evidence`
  const [type, setType] = useState("PHOTO"), [description, setDescription] = useState(""), [file, setFile] = useState<File | null>(null)
  const [error, setError] = useState<string | null>(null)
  const { data, isLoading, isError, refetch } = useQuery<Evidence[]>({
    queryKey: ["fleet", "accident-evidence", a.id],
    queryFn: async () => { const d = (await apiClient.get(base)).data?.data; return Array.isArray(d) ? d : [] },
  })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["fleet", "accident-evidence", a.id] }); onChanged() }
  const upload = useMutation({
    mutationFn: () => {
      const f = new FormData(); f.append("file", file as File); f.append("type", type)
      if (description.trim()) f.append("description", description.trim())
      return apiClient.post(base, f)
    },
    onSuccess: () => { setError(null); setFile(null); setDescription(""); refresh() }, onError: e => setError(errorOf(e)),
  })
  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`${base}/${id}`),
    onSuccess: () => { setError(null); refresh() }, onError: e => setError(errorOf(e)),
  })
  const download = async (e: Evidence) => {
    try {
      const res = await apiClient.get(`${base}/${e.id}/download`, { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data]))
      const link = document.createElement("a"); link.href = url; link.download = e.fileName; link.click(); URL.revokeObjectURL(url)
    } catch (err) { setError(errorOf(err)) }
  }
  const rows = data ?? []
  const problem = evidenceProblem(file, rows.length)
  const label = (t: string) => EVIDENCE_TYPES.find(([k]) => k === t)?.[1] ?? t
  return (
    <div>
      <H>Files</H>
      {isLoading && <p style={{ fontSize: 13 }}>Loading…</p>}
      {isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>We couldn't load the files. <button type="button" style={ghost} onClick={() => refetch()}>Try again</button></p>}
      {data && rows.length === 0 && <p role="status" style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No files attached yet.</p>}
      <ul style={{ listStyle: "none", margin: 0, padding: 0 }}>{rows.map(e => (
        <li key={e.id} aria-label={e.fileName} style={{ display: "flex", justifyContent: "space-between", gap: 10, flexWrap: "wrap", padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <div><strong>{e.fileName}</strong> · {label(e.type)} · {fileSize(e.sizeBytes)}{e.description && <div style={{ fontSize: 11.5, color: "var(--hf-text-muted)" }}>{e.description}</div>}</div>
          <div style={{ display: "flex", gap: 6 }}>
            <button type="button" style={ghost} aria-label={`Download ${e.fileName}`} onClick={() => download(e)}>Download</button>
            {canAdmin && <button type="button" style={ghost} aria-label={`Remove ${e.fileName}`} disabled={remove.isPending} onClick={() => { if (window.confirm(`Remove ${e.fileName} from this case?`)) remove.mutate(e.id) }}>Remove</button>}
          </div>
        </li>))}
      </ul>
      {canManage && (
        <div style={{ ...row, marginTop: 10, alignItems: "flex-end" }}>
          <L label="Type"><select aria-label="File type" style={field} value={type} onChange={e => setType(e.target.value)}>{EVIDENCE_TYPES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></L>
          <L label="Note"><input aria-label="File note" style={{ ...field, width: 200 }} value={description} onChange={e => setDescription(e.target.value)} /></L>
          <L label="File (PDF, image or Word, up to 15 MB)"><input aria-label="Choose file" type="file" accept=".pdf,.png,.jpg,.jpeg,.webp,.docx" onChange={e => { setFile(e.target.files?.[0] ?? null); setError(null) }} /></L>
          <button type="button" style={{ ...btn, opacity: problem || upload.isPending ? 0.5 : 1 }} disabled={!!problem || upload.isPending} onClick={() => upload.mutate()}>Attach file</button>
        </div>
      )}
      <Err text={error} />
    </div>
  )
}

export default function AccidentCase({ accident, canManage, onClose, onChanged }: { accident: CaseAccident; canManage: boolean; onClose: () => void; onChanged: () => void }) {
  const canAdmin = usePermission("FLEET_ADMIN")
  const closed = accident.status === "CLOSED" || accident.status === "WRITTEN_OFF"
  const editable = canManage && !closed
  return (
    <section aria-label={`Case ${accident.referenceNumber}`} style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <h3 style={{ margin: 0 }}>{accident.referenceNumber}</h3>
        <button type="button" style={ghost} onClick={onClose}>Close</button>
      </div>
      {closed && <p role="status" style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>This case is {accident.status === "CLOSED" ? "closed" : "written off"}. Reopen it to change the claim or repair. Files can still be added.</p>}
      <ClaimSection a={accident} canManage={editable} onSaved={onChanged} />
      <RepairSection a={accident} canManage={editable} onSaved={onChanged} />
      <EvidenceSection a={accident} canManage={canManage} canAdmin={canAdmin} onChanged={onChanged} />
    </section>
  )
}
