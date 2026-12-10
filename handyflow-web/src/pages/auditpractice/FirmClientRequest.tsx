import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice/engagements"
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const unwrap = (r: any) => r?.data?.data ?? r?.data

export interface BridgeRow { pbcItemId: string; requestId: string; reference: string; status: string; dueDate: string | null; timesRejected: number; overdue: boolean; sentAt: string }
interface FileV { id: string; fileName: string }
interface RoundV { roundNo: number; kind: string; note: string | null; submittedAt: string; decision: string | null; decisionNote: string | null; files: FileV[] }
interface CommentV { id: string; authorKind: string; authorLabel: string; body: string; createdAt: string }
interface ReqView { reference: string; status: string; rounds: RoundV[]; comments: CommentV[] }

export const BRIDGE_STATUS: Record<string, string> = {
  OPEN: "Waiting for the company", IN_PROGRESS: "Company is working on it", SUBMITTED: "Submitted by the company — ready for you to review",
  APPROVED: "Approved", REJECTED: "Sent back to the company", CANCELLED: "Cancelled",
}

/** The firm's view of what it has sent to the company over an active link. */
export function useBridgeRows(engagementId: string) {
  return useQuery<BridgeRow[]>({
    queryKey: ["ap-client-requests", engagementId],
    queryFn: async () => { const d = unwrap(await apiClient.get(`${BASE}/${engagementId}/client-requests`)); return Array.isArray(d) ? d : [] },
  })
}

export function SendToClient({ engagementId, itemId, reference, onSent }: { engagementId: string; itemId: string; reference: string; onSent?: () => void }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const send = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/${engagementId}/client-requests/${itemId}`, {}),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-client-requests", engagementId] }); onSent?.() },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not send. Please try again."),
  })
  return (
    <>
      <button style={btn} disabled={send.isPending} onClick={() => send.mutate()}>Send {reference} to the client</button>
      {error && <span role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</span>}
    </>
  )
}

export function BridgeReview({ engagementId, row, manage }: { engagementId: string; row: BridgeRow; manage: boolean }) {
  const qc = useQueryClient()
  const url = `${BASE}/${engagementId}/client-requests/${row.pbcItemId}`
  const [openIt, setOpenIt] = useState(false)
  const [text, setText] = useState("")
  const [error, setError] = useState<string | null>(null)
  const q = useQuery<ReqView>({ queryKey: ["ap-client-request", row.pbcItemId], enabled: openIt, queryFn: async () => unwrap(await apiClient.get(url)) })
  const refresh = () => { setError(null); setText(""); qc.invalidateQueries({ queryKey: ["ap-client-request", row.pbcItemId] }); qc.invalidateQueries({ queryKey: ["ap-client-requests", engagementId] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const act = useMutation({ mutationFn: (kind: "approve" | "send-back" | "comments") => apiClient.post(`${url}/${kind}`, { text: text.trim() }), onSuccess: refresh, onError: fail })
  const download = async (f: FileV) => {
    try {
      const r = await apiClient.get(`${url}/files/${f.id}`, { responseType: "blob" })
      const href = URL.createObjectURL(r.data as Blob)
      const a = document.createElement("a"); a.href = href; a.download = f.fileName; a.click(); URL.revokeObjectURL(href)
    } catch (e) { fail(e) }
  }
  const v = q.data
  const rounds = Array.isArray(v?.rounds) ? v!.rounds : []
  const comments = Array.isArray(v?.comments) ? v!.comments : []
  const canDecide = manage && v?.status === "SUBMITTED"
  return (
    <div style={{ marginTop: 4, fontSize: 13 }}>
      <div style={{ color: "var(--hf-text-secondary)" }}>
        Sent to the company as {row.reference}: {BRIDGE_STATUS[row.status] ?? row.status}{row.overdue ? " · Overdue" : ""}{row.dueDate ? ` · due ${row.dueDate}` : ""}{row.timesRejected > 0 ? ` · sent back ${row.timesRejected} ${row.timesRejected === 1 ? "time" : "times"}` : ""}{" "}
        <button style={btn} onClick={() => setOpenIt(!openIt)}>{openIt ? `Hide ${row.reference}` : `Review ${row.reference}`}</button>
      </div>
      {openIt && (
        <div style={{ marginTop: 4, paddingLeft: 10, borderLeft: "2px solid var(--hf-border-subtle)" }}>
          {q.isError && <p role="alert" style={{ color: "var(--hf-danger-text)" }}>Could not load the request. Please try again.</p>}
          {error && <p role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</p>}
          {v && rounds.length === 0 && <p style={{ color: "var(--hf-text-muted)" }}>The company has not submitted anything yet.</p>}
          {rounds.map(r => (
            <div key={r.roundNo} style={{ marginBottom: 4 }}>
              <strong>Round {r.roundNo}</strong>{r.decision ? ` · ${r.decision === "APPROVED" ? "approved" : "sent back"}` : " · awaiting your decision"}
              {r.note && <div>Company note: {r.note}</div>}
              {r.decisionNote && <div style={{ color: "var(--hf-text-secondary)" }}>Your note: {r.decisionNote}</div>}
              {(r.files ?? []).map(f => <div key={f.id}><button style={btn} onClick={() => download(f)}>Download {f.fileName}</button></div>)}
            </div>
          ))}
          {comments.map(c => <div key={c.id} style={{ color: "var(--hf-text-secondary)" }}>{c.authorLabel}: {c.body}</div>)}
          {manage && v && v.status !== "APPROVED" && v.status !== "CANCELLED" && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              <input aria-label={`Note for ${row.reference}`} style={{ ...inp, minWidth: 260 }} placeholder="Comment, or the reason when sending back" value={text} onChange={e => setText(e.target.value)} />
              <button style={btn} disabled={!text.trim() || act.isPending} onClick={() => act.mutate("comments")}>Comment on {row.reference}</button>
              {canDecide && <button style={btn} disabled={act.isPending} onClick={() => act.mutate("approve")}>Approve {row.reference}</button>}
              {canDecide && <button style={btn} disabled={!text.trim() || act.isPending} onClick={() => act.mutate("send-back")}>Send {row.reference} back</button>}
            </div>
          )}
        </div>
      )}
    </div>
  )
}
