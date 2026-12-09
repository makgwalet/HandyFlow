// Lets someone with finding rights change the root-cause category or the "repeats" link of a finding that already exists.

import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { cancelBtn as btn, submitBtn } from "./auditShared"
import { FindingInsightFields } from "./FindingInsightFields"
import { type Insight, insightEdit } from "./findingInsight.logic"

interface Props { engagementId: string; findingId: string; title: string; saved: Insight | undefined }

export function FindingInsightEditor({ engagementId, findingId, title, saved }: Props) {
  const qc = useQueryClient()
  const [open, setOpen] = useState(false)
  const [category, setCategory] = useState("")
  const [repeatOf, setRepeatOf] = useState("")
  const [error, setError] = useState("")
  const change = insightEdit(saved, category, repeatOf)
  const save = useMutation({
    mutationFn: (body: NonNullable<typeof change>) => apiClient.put(`/api/v1/internal-audit/findings/${findingId}/insight`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["ia-finding-insights", engagementId] }); setOpen(false); setError("") },
    onError: (e: unknown) => setError((e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Could not save the classification."),
  })
  if (!open) {
    return <button type="button" style={{ ...btn, fontSize: 12, padding: "4px 10px", marginTop: 4 }}
      onClick={() => { setCategory(saved?.rootCauseCategory ?? ""); setRepeatOf(saved?.repeatOf?.id ?? ""); setError(""); setOpen(true) }}>Edit category and repeat link</button>
  }
  return (
    <div style={{ marginTop: 8, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 8 }}>
      <FindingInsightFields engagementId={engagementId} title={title} category={category} repeatOf={repeatOf} excludeId={findingId} onCategory={setCategory} onRepeatOf={setRepeatOf} />
      {saved?.repeatOf && !repeatOf && <p style={{ margin: "0 0 8px", fontSize: 11, color: "var(--hf-text-faint)" }}>The link to "{saved.repeatOf.title}" will be removed when you save.</p>}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, marginBottom: 8 }}>{error}</div>}
      <div style={{ display: "flex", gap: 8 }}>
        <button type="button" style={{ ...submitBtn, padding: "6px 14px", fontSize: 13 }} disabled={!change || save.isPending} onClick={() => change && save.mutate(change)}>{save.isPending ? "Saving…" : "Save"}</button>
        <button type="button" style={btn} onClick={() => setOpen(false)}>Cancel</button>
      </div>
    </div>
  )
}
