// Files kept against an evidence item: each upload is a new version with a SHA-256 fingerprint; nothing is overwritten.
import { useRef, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { attachProblem, fileSizeText, shortHash, type EvidenceFileInfo } from "./auditPractice.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const BASE = "/api/v1/audit-practice/engagements"
const btn: React.CSSProperties = { padding: "4px 10px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export function useEvidenceFiles(engagementId: string) {
  return useQuery<EvidenceFileInfo[]>({
    queryKey: ["ap-evidence-files", engagementId],
    queryFn: async () => {
      const d = unwrap(await apiClient.get(`${BASE}/${engagementId}/evidence-files`))
      return Array.isArray(d) ? d.filter((x: any) => x && typeof x.evidenceId === "string") : []
    },
  })
}

export function EvidenceFileList({ engagementId, evidenceId, files, canAttach }: { engagementId: string; evidenceId: string; files: EvidenceFileInfo[]; canAttach: boolean }) {
  const qc = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [error, setError] = useState<string | null>(null)
  const mine = files.filter(f => f.evidenceId === evidenceId)
  const upload = useMutation({
    mutationFn: (file: File) => {
      const fd = new FormData(); fd.append("evidenceId", evidenceId); fd.append("file", file)
      return apiClient.post(`${BASE}/${engagementId}/evidence-files`, fd)
    },
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-evidence-files", engagementId] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not store the file. Please try again."),
  })
  const pick = (file: File | undefined) => {
    if (!file) return
    const p = attachProblem(file.name, file.size)
    if (p) { setError(p); return }
    setError(null); upload.mutate(file)
  }
  const download = async (f: EvidenceFileInfo) => {
    try {
      const r: any = await apiClient.get(`${BASE}/${engagementId}/evidence-files/${f.id}/download`, { responseType: "blob" })
      const url = URL.createObjectURL(r.data instanceof Blob ? r.data : new Blob([r.data]))
      const a = document.createElement("a"); a.href = url; a.download = f.fileName; a.click(); URL.revokeObjectURL(url)
      qc.invalidateQueries({ queryKey: ["ap-access-log"] })
    } catch (e: any) {
      setError("The file was not released. " + (e?.response?.status === 409 ? "It no longer matches the fingerprint recorded when it was stored; tell your administrator." : "Please try again."))
    }
  }
  if (mine.length === 0 && !canAttach) return null
  return (
    <div style={{ margin: "2px 0 6px 12px", fontSize: 12, color: "var(--hf-text-secondary)" }}>
      {mine.map(f => (
        <div key={f.id} style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          <span>Version {f.version} · {f.fileName} · {fileSizeText(f.sizeBytes)} · <span title={f.sha256}>SHA-256 {shortHash(f.sha256)}…</span> · {f.uploadedByName || "Unknown user"} · {new Date(f.uploadedAt).toLocaleDateString()}</span>
          <button style={btn} onClick={() => download(f)}>Download version {f.version} of {f.fileName}</button>
        </div>
      ))}
      {canAttach && (
        <div>
          <input ref={input} type="file" aria-label="Attach a file" style={{ display: "none" }} onChange={e => { pick(e.target.files?.[0]); e.target.value = "" }} />
          <button style={btn} disabled={upload.isPending} onClick={() => input.current?.click()}>{mine.length ? "Attach a new version" : "Attach a file"}</button>
        </div>
      )}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
    </div>
  )
}
