// Manager banner: closed sessions whose sales did not reach the ledger. Shows nothing when all is well, and nothing
// for people without POS_MANAGE (the server answers 403 and the banner stays hidden). Posting again is safe to repeat.
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

export interface AttentionSession { id: string; sessionNumber: string; closedAt?: string | null; journalError?: string | null; journalStatus?: string | null }

export function attentionText(n: number): string {
  if (n <= 0) return ""
  return n === 1 ? "1 closed session was not posted to the ledger." : `${n} closed sessions were not posted to the ledger.`
}

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "That did not work."
}

export default function PosAttentionBanner() {
  const qc = useQueryClient()
  const [open, setOpen] = useState(false)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const { data: rows = [] } = useQuery<AttentionSession[]>({
    queryKey: ["pos-attention"],
    retry: false,
    queryFn: async () => {
      try {
        const r = await apiClient.get("/api/v1/pos/attention")
        return r.data?.data ?? r.data ?? []
      } catch { return [] }
    },
  })

  if (rows.length === 0) return null

  async function again(s: AttentionSession) {
    setBusyId(s.id); setError(null)
    try {
      await apiClient.post(`/api/v1/pos/cash-sessions/${s.id}/repost-journal`)
      await qc.invalidateQueries({ queryKey: ["pos-attention"] })
    } catch (e) { setError(message(e)) } finally { setBusyId(null) }
  }

  return (
    <div role="alert" style={{ border: "1px solid #f59e0b", background: "#fffbeb", color: "#78350f", borderRadius: 10, padding: "10px 14px", marginBottom: 14, fontSize: 13 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
        <span>{attentionText(rows.length)}</span>
        <button type="button" onClick={() => setOpen((o) => !o)} aria-expanded={open}>{open ? "Hide" : "Review"}</button>
      </div>
      {open && (
        <ul style={{ listStyle: "none", padding: 0, margin: "10px 0 0" }}>
          {rows.map((s) => (
            <li key={s.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, padding: "6px 0", borderTop: "1px solid #fde68a" }}>
              <span>
                <strong>{s.sessionNumber}</strong>
                {s.journalError ? <span style={{ display: "block", fontSize: 12 }}>{s.journalError}</span> : null}
                {!s.journalStatus && !s.journalError ? <span style={{ display: "block", fontSize: 12 }}>No record that this session was ever posted.</span> : null}
              </span>
              <button type="button" disabled={busyId !== null} onClick={() => again(s)}>
                {busyId === s.id ? "Posting…" : "Post again"}
              </button>
            </li>
          ))}
          <li style={{ fontSize: 11, opacity: 0.8, paddingTop: 6 }}>
            Fix the cause first (for example add the missing account), then post again. The same session is never posted twice.
          </li>
        </ul>
      )}
      {error && <p style={{ color: "#b91c1c", fontSize: 12, margin: "6px 0 0" }}>{error}</p>}
    </div>
  )
}
