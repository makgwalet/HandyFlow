// A closed Internal Audit finding stays private to the business unless someone with the right role chooses to show it to its
// external auditors, with a reason. It can be withdrawn later; the record of the share stays.
import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const btn: React.CSSProperties = { padding: "3px 9px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", fontSize: 10, fontWeight: 600, cursor: "pointer" }
const inp: React.CSSProperties = { padding: "5px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 6, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)", minWidth: 240 }

export function FindingExternalShare({ findingId, engagementId, status, visibility, sharingReason, canShare, canWithdraw }: {
  findingId: string; engagementId: string; status: string; visibility?: string | null; sharingReason?: string | null; canShare: boolean; canWithdraw: boolean
}) {
  const qc = useQueryClient()
  const [asking, setAsking] = useState(false)
  const [reason, setReason] = useState("")
  const [error, setError] = useState<string | null>(null)
  const done = () => { setError(null); setAsking(false); setReason(""); qc.invalidateQueries({ queryKey: ["ia-findings", engagementId] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const share = useMutation({ mutationFn: () => apiClient.post(`/api/v1/internal-audit/findings/${findingId}/share-externally`, { reason: reason.trim() }), onSuccess: done, onError: fail })
  const withdraw = useMutation({ mutationFn: () => apiClient.post(`/api/v1/internal-audit/findings/${findingId}/withdraw-sharing`), onSuccess: done, onError: fail })
  if (status !== "CLOSED") return null
  const shared = visibility === "SHARED"
  return (
    <div style={{ marginTop: 6, fontSize: 11, color: "var(--hf-text-faint)" }}>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
      {shared ? (
        <>Shown to external auditors{sharingReason ? `: ${sharingReason}` : ""}. {canWithdraw && <button style={btn} disabled={withdraw.isPending} onClick={() => withdraw.mutate()}>Stop showing to external auditors</button>}</>
      ) : (
        <>{visibility === "WITHDRAWN" ? "Was shown to external auditors; now withdrawn. " : "Private to your business. "}
          {canShare && !asking && <button style={btn} onClick={() => setAsking(true)}>Share with external auditors</button>}
          {asking && (
            <span style={{ display: "inline-flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>
              <input aria-label="Why it is shared with external auditors" style={inp} placeholder="Why is it being shared?" value={reason} onChange={e => setReason(e.target.value)} />
              <button style={btn} disabled={!reason.trim() || share.isPending} onClick={() => share.mutate()}>Confirm: share</button>
              <button style={btn} onClick={() => setAsking(false)}>Cancel</button>
            </span>
          )}</>
      )}
    </div>
  )
}
