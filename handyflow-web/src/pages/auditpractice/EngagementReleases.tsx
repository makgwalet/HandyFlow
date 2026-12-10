// Release to client: send a copy of an issued document to the client's linked business. The copy is fixed at the moment of release; workpapers are never sent.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

interface Released { id: string; kind: string; title: string; sourceVersion: number; releasedAt: string; acknowledgedAt: string | null; acknowledgedNote: string | null }
interface Available { kind: string; label: string; sourceId: string; version: number; status: string }
interface Overview { released: Released[]; available: Available[]; notReleasableBecause: string | null }

export function ReleaseSection({ id, manage }: { id: string; status?: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-releases", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/releases`)) })
  const send = useMutation({
    mutationFn: async (a: Available) => unwrap(await apiClient.post(`${BASE}/${id}/releases`, { kind: a.kind, sourceId: a.sourceId })),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-releases", id] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not send. Please try again."),
  })
  const d = q.data && Array.isArray(q.data.released) ? q.data : null
  return (
    <section style={{ marginTop: 20 }}>
      <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Send to the client</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>Sends a copy of an issued document to the client's linked business, where it appears under "From your auditors". What is sent is fixed at the moment you send it; a later version is sent separately. Workpapers are never sent.</p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load what has been sent. Please try again.</p>}
      {d?.notReleasableBecause && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>{d.notReleasableBecause}.</p>}
      {d && !d.notReleasableBecause && d.available.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Nothing is ready to send. An engagement letter must be issued, a representation letter requested, or a report issued first.</p>}
      {d?.available.map(a => (
        <div key={`${a.kind}-${a.sourceId}`} style={{ fontSize: 13, padding: "4px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
          <strong>{a.label}</strong> · version {a.version} · {a.status.toLowerCase()}
          {manage && <> <button style={btn} disabled={send.isPending} onClick={() => send.mutate(a)}>Send {a.label.toLowerCase()} v{a.version}</button></>}
        </div>))}
      {d && d.released.length > 0 && <h4 style={{ fontSize: 13, margin: "10px 0 4px" }}>Sent</h4>}
      {d?.released.map(r => (
        <div key={r.id} style={{ fontSize: 13, padding: "3px 0" }}>
          {r.title} · sent {r.releasedAt.slice(0, 10)} · {r.acknowledgedAt ? <>receipt acknowledged {r.acknowledgedAt.slice(0, 10)}{r.acknowledgedNote ? `: ${r.acknowledgedNote}` : ""}</> : "not yet acknowledged"}
        </div>))}
    </section>
  )
}
