// The firm's side of linking a client to the client's own HandyFlow business. The firm creates a one-time code and gives it to the business; nothing is linked until the business accepts.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice/clients"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const day = (iso?: string | null) => (iso ? iso.slice(0, 10) : "")
const STATE: Record<string, string> = { PENDING: "Waiting for the business", ACTIVE: "Linked", EXPIRED: "Access period over", ENDED: "Ended" }

interface Link { id: string; status: string; codeExpiresAt: string; consentedAt: string | null; expiresAt: string | null; scopeNote: string | null; endedAt: string | null; endedBySide: string | null; endedReason: string | null }

interface Shared { linked: boolean; accessUntil: string | null
  evidence: { id: string; fileName: string; evidenceType: string; sizeBytes: number; reason: string; sharedAt: string }[]
  exceptions: { id: string; controlType: string; severity: string; description: string; status: string; reason: string; sharedAt: string }[]
  findings: { id: string; title: string; severity: string; status: string; recommendation: string | null; managementResponse: string | null; sharedAt: string | null }[] }

/** What the linked client has chosen to share. Reading it is recorded on the link, so it is only fetched when asked for. */
function SharedByClient({ clientId }: { clientId: string }) {
  const [on, setOn] = useState(false)
  const q = useQuery<Shared>({ queryKey: ["ap-shared", clientId], enabled: on, queryFn: async () => unwrap(await apiClient.get(`${BASE}/${clientId}/shared`)) })
  const d = q.data
  const kb = (n: number) => (n >= 1048576 ? `${(n / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(n / 1024))} KB`)
  return (
    <div style={{ marginTop: 10 }}>
      {!on && <button style={btn} onClick={() => setOn(true)}>See what the client has shared</button>}
      {on && <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 6px" }}>You see only what the client has chosen to share with its auditors. Each time you open this, the client can see that you did.</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load what the client has shared. Please try again.</p>}
      {d && !d.linked && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>The link is not active, so nothing can be read.</p>}
      {d && d.linked && (<>
        <h4 style={{ fontSize: 13, margin: "8px 0 4px" }}>Evidence ({d.evidence.length})</h4>
        {d.evidence.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No evidence shared.</p>}
        {d.evidence.map(e => <div key={e.id} style={{ fontSize: 13, padding: "3px 0" }}><strong>{e.fileName}</strong> · {e.evidenceType} · {kb(e.sizeBytes)} · shared {e.sharedAt.slice(0, 10)}: {e.reason}</div>)}
        <h4 style={{ fontSize: 13, margin: "8px 0 4px" }}>Control exceptions ({d.exceptions.length})</h4>
        {d.exceptions.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No control exceptions shared.</p>}
        {d.exceptions.map(x => <div key={x.id} style={{ fontSize: 13, padding: "3px 0" }}><strong>{x.controlType}</strong> · {x.severity} · {x.status}: {x.description} <span style={{ color: "var(--hf-text-muted)" }}>(shared {x.sharedAt.slice(0, 10)}: {x.reason})</span></div>)}
        <h4 style={{ fontSize: 13, margin: "8px 0 4px" }}>Findings ({d.findings.length})</h4>
        {d.findings.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No findings shared.</p>}
        {d.findings.map(f => <div key={f.id} style={{ fontSize: 13, padding: "3px 0" }}><strong>{f.title}</strong> · {f.severity} · {f.status}{f.recommendation ? ` · Recommendation: ${f.recommendation}` : ""}{f.managementResponse ? ` · Management: ${f.managementResponse}` : ""}</div>)}
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Details only: files are not downloaded here. Items the client shared for a particular engagement of its own are not shown.</p>
      </>)}
    </div>
  )
}

export function ClientLinkSection({ clientId, canManage, active }: { clientId: string; canManage: boolean; active: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [code, setCode] = useState<string | null>(null)
  const [ending, setEnding] = useState<{ id: string; reason: string } | null>(null)
  const [theirCode, setTheirCode] = useState("")
  const [offer, setOffer] = useState<{ businessName: string; accessDays: number; scopeNote: string | null } | null>(null)
  const q = useQuery<Link[]>({ queryKey: ["ap-links", clientId], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${clientId}/links`)) ?? [] })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const refresh = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-links", clientId] }) }
  const invite = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${clientId}/links`, {})), onSuccess: (d: any) => { setCode(d?.code ?? null); refresh() }, onError: fail })
  const cancel = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/${clientId}/links/${id}/cancel`, {}), onSuccess: () => { setCode(null); refresh() }, onError: fail })
  const end = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${clientId}/links/${ending!.id}/end`, { reason: ending!.reason.trim() }), onSuccess: () => { setEnding(null); refresh() }, onError: fail })
  const check = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${clientId}/links/redeem/lookup`, { code: theirCode.trim() })), onSuccess: (d: any) => { setError(null); setOffer(d) }, onError: (e: any) => { setOffer(null); fail(e) } })
  const redeem = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${clientId}/links/redeem`, { code: theirCode.trim() })), onSuccess: () => { setOffer(null); setTheirCode(""); refresh() }, onError: fail })
  const links = Array.isArray(q.data) ? q.data : []
  const open = links.some(l => l.status === "PENDING" || l.status === "ACTIVE")
  return (
    <section style={{ marginTop: 20 }}>
      <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Link to the client's HandyFlow business</h3>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>If this client uses HandyFlow, they can link their business to you with a one-time code. Nothing is linked until the client accepts, they choose for how long, and they can end it at any time. A link shares nothing by itself.</p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the links. Please try again.</p>}
      {code && (
        <p role="status" style={{ fontSize: 13, background: "var(--hf-surface-muted)", padding: 10, borderRadius: 7 }}>
          Give this code to the client: <strong style={{ fontSize: 15, letterSpacing: 1 }}>{code}</strong>. It is shown only now and works for 7 days, once.
        </p>)}
      {links.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Not linked.</p>}
      {links.map(l => (
        <div key={l.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{STATE[l.status] ?? l.status}</strong>
          {l.status === "PENDING" && <> · code works until {day(l.codeExpiresAt)}</>}
          {(l.status === "ACTIVE" || l.status === "EXPIRED") && <> · since {day(l.consentedAt)}, until {day(l.expiresAt)}</>}
          {l.scopeNote && <div style={{ color: "var(--hf-text-secondary)" }}>Scope given by the client: {l.scopeNote}</div>}
          {l.status === "ENDED" && <div style={{ color: "var(--hf-text-secondary)" }}>Ended {day(l.endedAt)} by {l.endedBySide === "BUSINESS" ? "the client" : "the firm"}: {l.endedReason}</div>}
          {canManage && l.status === "PENDING" && <div style={{ marginTop: 3 }}><button style={btn} onClick={() => cancel.mutate(l.id)}>Cancel the code</button></div>}
          {canManage && l.status === "ACTIVE" && ending?.id !== l.id && <div style={{ marginTop: 3 }}><button style={btn} onClick={() => setEnding({ id: l.id, reason: "" })}>End the link</button></div>}
          {ending?.id === l.id && (
            <div style={{ display: "flex", gap: 6, marginTop: 4, flexWrap: "wrap" }}>
              <input aria-label="Reason for ending the link" style={{ ...inp, minWidth: 280 }} placeholder="Why the link is being ended" value={ending.reason} onChange={e => setEnding({ ...ending, reason: e.target.value })} />
              <button style={btn} disabled={!ending.reason.trim() || end.isPending} onClick={() => end.mutate()}>Confirm end</button>
              <button style={btn} onClick={() => setEnding(null)}>Keep the link</button>
            </div>)}
        </div>))}
      {links.some(l => l.status === "ACTIVE") && <SharedByClient clientId={clientId} />}
      {canManage && active && !open && <div style={{ marginTop: 8 }}><button style={btn} disabled={invite.isPending} onClick={() => invite.mutate()}>Create a code for the client</button></div>}
      {canManage && active && !open && (
        <div style={{ marginTop: 10 }}>
          <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 4px" }}>Or, if the client has already made a code in its own HandyFlow, enter it here.</p>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
            <input aria-label="Code from the client" style={{ ...inp, width: 200 }} placeholder="Code from the client" value={theirCode} onChange={e => { setTheirCode(e.target.value); setOffer(null) }} />
            <button style={btn} disabled={!theirCode.trim() || check.isPending} onClick={() => check.mutate()}>Check the code</button>
          </div>
          {offer && (
            <p style={{ fontSize: 13 }}>
              <strong>{offer.businessName}</strong> offers to link its business to this client for {offer.accessDays} days{offer.scopeNote ? <>, scope: {offer.scopeNote}</> : null}. Check that this is the right client before you link.{" "}
              <button style={btn} disabled={redeem.isPending} onClick={() => redeem.mutate()}>Link this client to {offer.businessName}</button>
            </p>)}
        </div>)}
      {canManage && !active && <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Only an active client can be linked.</p>}
    </section>
  )
}
