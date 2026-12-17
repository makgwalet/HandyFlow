// src/pages/agriculture/AgEvidenceTab.tsx
//
// Shared animal/group evidence (scouting/treatment/harvest photos) —
// confirmed via AgAnimalController/AgGroupController: attach (multipart
// POST), list, download, detach, all mirroring EvidenceFacade's standard
// shape already established across this codebase (e.g.
// TrainingSessionController's own evidence endpoints).
import type React from "react"
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { useAgToastMutation } from "./agMutation"
import { Upload, Download, Trash2, FileImage } from "lucide-react"
import { apiClient } from "../../api/client"
import { AG_ACCENT_TEXT, fmtDateTime, type AgEvidenceTarget, inp, btnPrimary } from "./constants"
import { agConfirm } from "./agConfirm"
import { Field, QueryError } from "./agUi"
import { useAgAccess } from "./useAgAccess"

interface EvidenceResponse {
  id: string; fileName: string; evidenceType: string; contentType: string
  uploadedByName: string | null; uploadedAt: string
}

const EVIDENCE_TYPES = ["PHOTO", "DOCUMENT", "OTHER"]

export default function AgEvidenceTab({ targetType, targetId }: { targetType: AgEvidenceTarget; targetId: string }) {
  // attaching is a field-recording action; detaching is a change to the animal, group or crop cycle itself
  const forCrop = targetType === "crop-cycle"
  const canAttach = useAgAccess(forCrop ? "cropCapture" : "livestockCapture")
  const canDetach = useAgAccess(forCrop ? "crop" : "livestock")
  const qc = useQueryClient()
  const segment = targetType === "animal" ? "animals" : targetType === "group" ? "groups" : "crop-cycles"
  const [evidenceType, setEvidenceType] = useState("PHOTO")
  const [file, setFile] = useState<File | null>(null)

  const queryKey = ["ag-evidence", targetType, targetId]
  const { data, isLoading, isError, refetch } = useQuery<EvidenceResponse[]>({
    queryKey,
    queryFn: async () => (await apiClient.get(`/api/v1/agriculture/${segment}/${targetId}/evidence`)).data,
  })

  const uploadMut = useAgToastMutation({
    mutationFn: () => {
      const form = new FormData()
      form.append("file", file!)
      return apiClient.post(`/api/v1/agriculture/${segment}/${targetId}/evidence`, form, {
        headers: { "Content-Type": "multipart/form-data" }, params: { evidenceType },
      })
    },
    onSuccess: () => { qc.invalidateQueries({ queryKey }); setFile(null) },
  })
  const detachMut = useAgToastMutation({
    mutationFn: (evidenceId: string) => apiClient.post(`/api/v1/agriculture/${segment}/evidence/${evidenceId}/detach`),
    onSuccess: () => qc.invalidateQueries({ queryKey }),
  })

  const download = async (evidenceId: string, fileName: string) => {
    const res = await apiClient.get(`/api/v1/agriculture/${segment}/evidence/${evidenceId}/download`, { responseType: "blob" })
    const url = window.URL.createObjectURL(new Blob([res.data]))
    const a = document.createElement("a"); a.href = url; a.download = fileName; a.click()
    window.URL.revokeObjectURL(url)
  }

  const evidence = data ?? []

  return (
    <div>
      {canAttach && <div style={{ display: "flex", alignItems: "flex-end", gap: 8, marginBottom: 14, background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 10, padding: 14 }}>
        <Field label="Type"><select value={evidenceType} onChange={e => setEvidenceType(e.target.value)} style={inp}>{EVIDENCE_TYPES.map(t => <option key={t} value={t}>{t}</option>)}</select></Field>
        <div style={{ flex: 1 }}>
          <Field label="File"><input type="file" onChange={e => setFile(e.target.files?.[0] ?? null)} style={{ fontSize: 12 }} /></Field>
        </div>
        <button disabled={!file || uploadMut.isPending} onClick={() => uploadMut.mutate()}
          style={{ ...btnPrimary, opacity: !file || uploadMut.isPending ? 0.6 : 1 }}>
          <Upload size={13} style={{ marginRight: 4, verticalAlign: -2 }} />{uploadMut.isPending ? "Uploading…" : "Upload"}
        </button>
      </div>}

      {isLoading ? <p style={{ color: "var(--hf-text-faint)", fontSize: 12.5 }}>Loading…</p> : isError ? <QueryError onRetry={() => void refetch()} /> :
        evidence.length === 0 ? <p style={{ color: "var(--hf-text-faint)", fontSize: 12.5 }}>No evidence attached yet.</p> : (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, overflow: "hidden" }}>
          {evidence.map((e, i) => (
            <div key={e.id} style={{ display: "flex", alignItems: "center", justifyContent: "space-between", padding: "10px 14px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)" }}>
              <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                <FileImage size={13} style={{ color: AG_ACCENT_TEXT }} />
                <div>
                  <p style={{ fontSize: 12.5, color: "var(--hf-text)", fontWeight: 600, margin: 0 }}>{e.fileName}</p>
                  <p style={{ fontSize: 11, color: "var(--hf-text-faint)", margin: 0 }}>{e.evidenceType} · {fmtDateTime(e.uploadedAt)}{e.uploadedByName ? ` · ${e.uploadedByName}` : ""}</p>
                </div>
              </div>
              <div style={{ display: "flex", gap: 6 }}>
                <button onClick={() => download(e.id, e.fileName)} title="Download" style={iconBtn}><Download size={12} /></button>
                {canDetach && <button onClick={async () => { if (await agConfirm({ title: "Detach this evidence?", confirmLabel: "Detach", danger: true })) detachMut.mutate(e.id) }} title="Detach" style={{ ...iconBtn, color: "var(--hf-danger-text)" }}><Trash2 size={12} /></button>}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

const iconBtn: React.CSSProperties = { display: "flex", alignItems: "center", justifyContent: "center", width: 24, height: 24, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", cursor: "pointer" }
