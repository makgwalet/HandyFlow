// Workpaper files linked to one methodology requirement. Used inside the engagement's Methodology tab.

import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { type EvidenceRow, type FileOption, countText, evidenceFor, evidenceText, linkable } from "./methodologyEvidence.logic"

const MUTED = "var(--hf-text-muted)"
const btn: React.CSSProperties = { padding: "2px 8px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 11, fontWeight: 600, cursor: "pointer", color: MUTED }
const field: React.CSSProperties = { padding: "3px 6px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", maxWidth: 320 }
const data = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T

interface Props { engagementId: string; itemId: string; rows: EvidenceRow[] | undefined; canManage: boolean; busy: boolean; onLink: (itemId: string, workpaperId: string) => void; onUnlink: (itemId: string, workpaperId: string) => void }

export function RequirementEvidence({ engagementId, itemId, rows, canManage, busy, onLink, onUnlink }: Props) {
  const [picking, setPicking] = useState(false)
  const [pick, setPick] = useState("")
  const mine = evidenceFor(rows, itemId)
  // Every file of the engagement, loaded only when someone starts linking.
  const files = useQuery<FileOption[]>({
    queryKey: ["ia-eng-methodology-files", engagementId], enabled: picking,
    queryFn: async () => {
      const base = `/api/v1/internal-audit/engagements/${engagementId}/workpaper-folders`
      const folders = data<{ id: string }[]>(await apiClient.get(base))
      const lists = await Promise.all(folders.map(async f => data<FileOption[]>(await apiClient.get(`${base}/${f.id}/files`))))
      return lists.flat()
    },
  })
  return (
    <div style={{ marginTop: 4, fontSize: 11 }}>
      <span style={{ color: MUTED }}>{countText(mine.length)}</span>
      {mine.map(r => (
        <span key={r.workpaperId} style={{ marginLeft: 8 }}>
          {evidenceText(r)}
          {canManage && <button aria-label={`Unlink ${r.fileName}`} style={{ ...btn, marginLeft: 4 }} disabled={busy} onClick={() => onUnlink(itemId, r.workpaperId)}>Unlink</button>}
        </span>
      ))}
      {canManage && !picking && <button style={{ ...btn, marginLeft: 8 }} onClick={() => setPicking(true)}>Link a workpaper</button>}
      {canManage && picking && (
        <span style={{ marginLeft: 8, display: "inline-flex", gap: 4, alignItems: "center" }}>
          {files.isLoading && <span style={{ color: MUTED }}>Loading files…</span>}
          {files.isError && <span role="alert" style={{ color: "var(--hf-danger-text)" }}>The files could not be loaded.</span>}
          {files.data && (
            <>
              <select aria-label="Workpaper file to link" style={field} value={pick} onChange={e => setPick(e.target.value)}>
                <option value="">{linkable(files.data, rows, itemId).length === 0 ? "No files to link" : "Choose a file…"}</option>
                {linkable(files.data, rows, itemId).map(f => <option key={f.id} value={f.id}>{f.fileName}</option>)}
              </select>
              <button style={btn} disabled={!pick || busy} onClick={() => { onLink(itemId, pick); setPick(""); setPicking(false) }}>Link</button>
            </>
          )}
          <button style={btn} onClick={() => { setPicking(false); setPick("") }}>Cancel</button>
        </span>
      )}
    </div>
  )
}
