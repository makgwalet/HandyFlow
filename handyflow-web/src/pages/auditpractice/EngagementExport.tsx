// Downloads one engagement's records as a zip. The server writes the download to the access log before it hands the file over.
import { useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export function EngagementExport({ id, reference }: { id: string; reference?: string }) {
  const qc = useQueryClient()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const run = async () => {
    setBusy(true); setError(null)
    try {
      const r: any = await apiClient.get(`/api/v1/audit-practice/engagements/${id}/export`, { responseType: "blob" })
      const url = URL.createObjectURL(r.data instanceof Blob ? r.data : new Blob([r.data], { type: "application/zip" }))
      const a = document.createElement("a"); a.href = url; a.download = `engagement-file-${reference ?? id}.zip`; a.click(); URL.revokeObjectURL(url)
      qc.invalidateQueries({ queryKey: ["ap-access-log"] })
    } catch {
      setError("Could not build the engagement file. Nothing was downloaded. Please try again.")
    } finally { setBusy(false) }
  }
  return (
    <section style={{ margin: "22px 0 0" }}>
      <h3 style={{ fontSize: 14, margin: "0 0 4px" }}>Engagement file export</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>
        A zip of this engagement's records held here (engagement, profile, planning, workpapers, misstatements, report, file assembly, communications and irregularity matters), with an index.
        It does not include files kept outside the platform, and it is not proof that the file is complete. Each download is recorded in the access log.
      </p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      <button style={btn} disabled={busy} onClick={run}>{busy ? "Building…" : "Download engagement file (zip)"}</button>
    </section>
  )
}
