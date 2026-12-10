// What the business has chosen to show its auditors. The auditor portal shows evidence and control exceptions only when they are
// shared here, one item at a time, with a reason. A withdrawn share stays on record.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { controlExceptionsApi, type ControlExceptionDetail, type ExceptionEvidence } from "../../api/controlExceptions.api"
import { auditorApi, type AuditEngagement } from "../../api/auditor.api"
import { usePermissions } from "../../hooks/usePermission"

const unwrap = (r: any) => r?.data?.data ?? r?.data
const BASE = "/api/v1/auditors/shares"
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "5px 11px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const day = (s?: string | null) => (s ? s.slice(0, 10) : "")

export interface Share { id: string; itemType: string; itemId: string; reason: string; sharedByName: string | null; sharedAt: string; withdrawnAt: string | null; withdrawnByName: string | null; withdrawnReason: string | null; live: boolean; engagementId: string | null }
const TYPE: Record<string, string> = { EVIDENCE: "Evidence file", CONTROL_EXCEPTION: "Control exception", FINDING: "Internal Audit finding" }

export function SharedWithAuditorsPanel() {
  const qc = useQueryClient()
  const canShare = usePermissions(["EXTERNAL_AUDIT_SHARE", "AUDIT_EXTERNAL_SHARE", "AUDIT_ADMIN"])
  const [error, setError] = useState<string | null>(null)
  const [picking, setPicking] = useState<{ type: "CONTROL_EXCEPTION" | "EVIDENCE"; id: string; label: string; reason: string; engagementId: string } | null>(null)
  const [withdrawing, setWithdrawing] = useState<{ id: string; reason: string } | null>(null)
  const [openEx, setOpenEx] = useState<string | null>(null)

  const shares = useQuery<Share[]>({ queryKey: ["aud-shares"], queryFn: async () => { const d = unwrap(await apiClient.get(BASE)); return Array.isArray(d) ? d : [] } })
  const exceptions = useQuery<ControlExceptionDetail[]>({ queryKey: ["aud-share-exceptions"], queryFn: async () => { const d = await controlExceptionsApi.detailed("all"); return Array.isArray(d) ? d : [] } })
  const evidence = useQuery<ExceptionEvidence[]>({ queryKey: ["aud-share-evidence", openEx], enabled: !!openEx, queryFn: async () => { const d = await controlExceptionsApi.evidence(openEx!); return Array.isArray(d) ? d : [] } })

  const engagements = useQuery<AuditEngagement[]>({ queryKey: ["aud-share-engagements"], queryFn: async () => { const d: any = await auditorApi.engagements(); const a = Array.isArray(d) ? d : d?.data; return Array.isArray(a) ? a : [] } })
  const engName = (id: string | null) => { if (!id) return null; const e = (engagements.data ?? []).find(x => x.id === id); return e ? `${e.name} (${e.firmName})` : "one engagement" }

  const refresh = () => { setError(null); setPicking(null); setWithdrawing(null); qc.invalidateQueries({ queryKey: ["aud-shares"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const share = useMutation({ mutationFn: () => apiClient.post(BASE, { itemType: picking!.type, itemId: picking!.id, reason: picking!.reason.trim(), engagementId: picking!.engagementId || null }), onSuccess: refresh, onError: fail })
  const withdraw = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${withdrawing!.id}/withdraw`, { reason: withdrawing!.reason.trim() }), onSuccess: refresh, onError: fail })

  const all = shares.data ?? []
  const liveIds = new Set(all.filter(s => s.live).map(s => s.itemId))
  const label = (s: Share) => {
    if (s.itemType === "CONTROL_EXCEPTION") { const e = (exceptions.data ?? []).find(x => x.id === s.itemId); if (e) return e.description }
    return `${TYPE[s.itemType] ?? s.itemType} ${s.itemId.slice(0, 8)}`
  }
  const candidates = (exceptions.data ?? []).filter(e => !liveIds.has(e.id))

  return (
    <div style={{ fontSize: 13 }}>
      {error && <p role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</p>}
      {shares.isError && <p role="alert" style={{ color: "var(--hf-danger-text)" }}>Could not load what is shared. Please try again.</p>}
      {shares.data && all.length === 0 && <p style={{ color: "var(--hf-text-muted)" }}>Nothing is shared with your auditors yet. They see no evidence or control exceptions until you share them here.</p>}
      {all.map(s => (
        <div key={s.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
          <strong>{TYPE[s.itemType] ?? s.itemType}</strong>: {label(s)}
          <div style={{ color: "var(--hf-text-secondary)" }}>
            {s.live ? "Shared" : "Withdrawn"} · shared {day(s.sharedAt)}{s.sharedByName ? ` by ${s.sharedByName}` : ""} · reason: {s.reason}
            {!s.live && <> · withdrawn {day(s.withdrawnAt)}{s.withdrawnByName ? ` by ${s.withdrawnByName}` : ""}{s.withdrawnReason ? `: ${s.withdrawnReason}` : ""}</>}
            {s.engagementId ? ` · only auditors on ${engName(s.engagementId)}` : " · every auditor of this business"}
          </div>
          {s.live && canShare && withdrawing?.id !== s.id && <button style={{ ...btn, marginTop: 3 }} onClick={() => setWithdrawing({ id: s.id, reason: "" })}>Withdraw {TYPE[s.itemType] ?? "item"} {s.itemId.slice(0, 8)}</button>}
          {withdrawing?.id === s.id && (
            <div style={{ display: "flex", gap: 6, marginTop: 4, flexWrap: "wrap", alignItems: "center" }}>
              <input aria-label="Why it is withdrawn" style={{ ...inp, minWidth: 260 }} placeholder="Why is it being withdrawn?" value={withdrawing.reason} onChange={e => setWithdrawing({ ...withdrawing, reason: e.target.value })} />
              <button style={btn} disabled={!withdrawing.reason.trim() || withdraw.isPending} onClick={() => withdraw.mutate()}>Confirm: withdraw</button>
              <button style={btn} onClick={() => setWithdrawing(null)}>Cancel</button>
            </div>
          )}
        </div>
      ))}

      {canShare && (
        <div style={{ marginTop: 12 }}>
          <div style={{ fontWeight: 700, marginBottom: 4 }}>Share a control exception or its evidence</div>
          {exceptions.isError && <p role="alert" style={{ color: "var(--hf-danger-text)" }}>Could not load your control exceptions.</p>}
          {exceptions.data && candidates.length === 0 && <p style={{ color: "var(--hf-text-muted)" }}>Every control exception is already shared, or there are none.</p>}
          {candidates.map(e => (
            <div key={e.id} style={{ padding: "5px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
              {e.description} <span style={{ color: "var(--hf-text-muted)" }}>· {e.status.toLowerCase()} · {day(e.detectedAt)}</span>{" "}
              <button style={btn} onClick={() => setPicking({ type: "CONTROL_EXCEPTION", id: e.id, label: e.description, reason: "", engagementId: "" })}>Share exception {e.id.slice(0, 8)}</button>{" "}
              <button style={btn} onClick={() => setOpenEx(openEx === e.id ? null : e.id)}>{openEx === e.id ? "Hide files" : "Files"} {e.id.slice(0, 8)}</button>
              {openEx === e.id && (
                <div style={{ marginLeft: 14, marginTop: 3 }}>
                  {evidence.isLoading && <span>Loading files…</span>}
                  {evidence.data && evidence.data.length === 0 && <span style={{ color: "var(--hf-text-muted)" }}>No files attached.</span>}
                  {(evidence.data ?? []).filter(f => !liveIds.has(f.id)).map(f => (
                    <div key={f.id}>{f.fileName} <button style={btn} onClick={() => setPicking({ type: "EVIDENCE", id: f.id, label: f.fileName, reason: "", engagementId: "" })}>Share file {f.fileName}</button></div>
                  ))}
                </div>
              )}
            </div>
          ))}
          {picking && (
            <div style={{ display: "flex", gap: 6, marginTop: 8, flexWrap: "wrap", alignItems: "center" }}>
              <span>Sharing <strong>{picking.label}</strong> with</span>
              <select aria-label="Who sees it" style={inp} value={picking.engagementId} onChange={e => setPicking({ ...picking, engagementId: e.target.value })}>
                <option value="">Every auditor of this business</option>
                {(engagements.data ?? []).filter(e => e.status !== "ARCHIVED").map(e => <option key={e.id} value={e.id}>Only auditors on {e.name} ({e.firmName})</option>)}
              </select>
              <input aria-label="Why it is shared" style={{ ...inp, minWidth: 260 }} placeholder="Why is it being shared?" value={picking.reason} onChange={e => setPicking({ ...picking, reason: e.target.value })} />
              <button style={btn} disabled={!picking.reason.trim() || share.isPending} onClick={() => share.mutate()}>Confirm: share</button>
              <button style={btn} onClick={() => setPicking(null)}>Cancel</button>
            </div>
          )}
        </div>
      )}
      {!canShare && <p style={{ color: "var(--hf-text-muted)" }}>You can see what is shared, but you do not have permission to change it.</p>}
    </div>
  )
}
