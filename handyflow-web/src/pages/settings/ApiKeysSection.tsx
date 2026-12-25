// "API keys" (owner decision 0800): make, approve, replace and revoke the keys other systems use, and see how each has been used.
// The secret is shown once, in a window, and is dropped from memory when the window is closed.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import {
  API_KEYS_URL, EMPTY_FORM, KEYS_NOTE, SECRET_NOTE, SENSITIVE_NOTE, canApprove, chosenSensitive, filterGrantable, togglePermission, canRevoke, canRotate, createProblem, eventLabel, expiryInstant, keyState, outcomeLabel, outcomeOk,
  parsePermissions, reasonProblem, type CreateForm, type CreatedKey, type Grantable, type KeyAccess, type KeyEvent, type KeyView,
} from "./apiKeys.logic"

const unwrap = <T,>(r: any): T => r?.data?.data ?? r?.data
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", width: "100%", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, fontSize: 12.5, fontWeight: 600, cursor: "pointer", border: "1px solid var(--hf-border)", background: "var(--hf-surface)" }
const primary: React.CSSProperties = { ...btn, background: "var(--hf-primary)", color: "#fff", borderColor: "var(--hf-primary)" }
const TONE = { ok: "var(--hf-success-text-strong)", warn: "var(--hf-warning-text)", bad: "var(--hf-danger-text)", muted: "var(--hf-text-muted)" } as const
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback
const day = (iso?: string | null) => iso ? new Date(iso).toLocaleString("en-ZA", { timeZone: "Africa/Johannesburg", dateStyle: "medium", timeStyle: "short" }) : "—"

type Panel = { kind: "rotate" | "revoke" | "history"; key: KeyView } | null

export default function ApiKeysSection() {
  const canManage = usePermission("PLATFORM_API_KEYS_MANAGE")
  const canApproveRight = usePermission("PLATFORM_API_KEYS_APPROVE")
  const qc = useQueryClient()
  const listKey = ["platform-api-keys"]
  const list = useQuery<KeyView[]>({ queryKey: listKey, retry: false, enabled: canManage, queryFn: async () => unwrap<KeyView[]>(await apiClient.get(API_KEYS_URL)) })
  const [form, setForm] = useState<CreateForm | null>(null)
  const [permSearch, setPermSearch] = useState("")
  const grantableQ = useQuery<Grantable[]>({ queryKey: ["platform-api-key-grantable"], retry: false, enabled: canManage && form != null,
    queryFn: async () => unwrap<Grantable[]>(await apiClient.get(`${API_KEYS_URL}/permissions`)) })
  const grantable = Array.isArray(grantableQ.data) ? grantableQ.data : []
  const [panel, setPanel] = useState<Panel>(null)
  const [reason, setReason] = useState(""), [revokeOld, setRevokeOld] = useState(false)
  const [secret, setSecret] = useState<CreatedKey | null>(null)
  const [error, setError] = useState("")
  const refresh = () => qc.invalidateQueries({ queryKey: listKey })

  const create = useMutation({
    mutationFn: async (f: CreateForm) => unwrap<CreatedKey>(await apiClient.post(API_KEYS_URL, {
      name: f.name.trim(), integration: f.integration.trim(), environment: f.environment, permissions: parsePermissions(f.permissions), expiresAt: expiryInstant(f.expiresOn) ?? null })),
    onSuccess: c => { setError(""); setForm(null); setSecret(c); refresh() }, onError: e => setError(errText(e, "The key could not be made.")),
  })
  const approve = useMutation({
    mutationFn: async (k: KeyView) => apiClient.post(`${API_KEYS_URL}/${k.id}/approve`),
    onSuccess: () => { setError(""); refresh() }, onError: e => setError(errText(e, "The key could not be approved.")),
  })
  const rotate = useMutation({
    mutationFn: async (k: KeyView) => unwrap<CreatedKey>(await apiClient.post(`${API_KEYS_URL}/${k.id}/rotate`, { revokeOld, reason: revokeOld ? reason.trim() : undefined })),
    onSuccess: c => { setError(""); setPanel(null); setReason(""); setRevokeOld(false); setSecret(c); refresh() }, onError: e => setError(errText(e, "The key could not be replaced.")),
  })
  const revoke = useMutation({
    mutationFn: async (k: KeyView) => apiClient.post(`${API_KEYS_URL}/${k.id}/revoke`, { reason: reason.trim() }),
    onSuccess: () => { setError(""); setPanel(null); setReason(""); refresh() }, onError: e => setError(errText(e, "The key could not be revoked.")),
  })

  if (!canManage) return null
  const keys = Array.isArray(list.data) ? list.data : []
  const problem = form ? createProblem(form, Date.now(), grantable) : null
  return (
    <section aria-label="API keys">
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>{KEYS_NOTE}</div>
      {list.isError && <div role="alert" style={{ fontSize: 12, color: TONE.bad }}>The keys could not be loaded.</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: TONE.bad, marginBottom: 6 }}>{error}</div>}
      {keys.length === 0 && !list.isLoading && !list.isError && <div style={{ fontSize: 13 }}>No API keys yet.</div>}
      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
        {keys.map(k => { const st = keyState(k); return (
          <div key={k.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 12px", fontSize: 13 }}>
            <div style={{ display: "flex", justifyContent: "space-between", gap: 8, flexWrap: "wrap" }}>
              <span><strong>{k.name}</strong> · {k.integration} · {k.environment === "LIVE" ? "Live" : "Test"} · <code>{k.keyId}</code></span>
              <span style={{ color: TONE[st.tone], fontWeight: 600 }}>{st.label}</span>
            </div>
            <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "4px 0" }}>
              {k.permissions.length} permission{k.permissions.length === 1 ? "" : "s"}: {k.permissions.join(", ")}{k.highRisk ? " · sensitive" : ""}
              {" · "}Expires: {k.expiresAt ? day(k.expiresAt) : "never"} · Last used: {k.lastUsedAt ? day(k.lastUsedAt) : "never"}
              {k.status === "REVOKED" && k.revokeReason ? ` · Revoked: ${k.revokeReason}` : ""}
            </div>
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
              <button type="button" style={btn} aria-label={`History of ${k.name}`} onClick={() => { setPanel({ kind: "history", key: k }) }}>History and use</button>
              {canApproveRight && canApprove(k) && <button type="button" style={btn} disabled={approve.isPending} aria-label={`Approve ${k.name}`} onClick={() => approve.mutate(k)}>Approve</button>}
              {canRotate(k) && <button type="button" style={btn} aria-label={`Replace ${k.name}`} onClick={() => { setReason(""); setRevokeOld(false); setError(""); setPanel({ kind: "rotate", key: k }) }}>Replace</button>}
              {canRevoke(k) && <button type="button" style={btn} aria-label={`Revoke ${k.name}`} onClick={() => { setReason(""); setError(""); setPanel({ kind: "revoke", key: k }) }}>Revoke</button>}
            </div>
          </div>) })}
      </div>
      <div style={{ marginTop: 10 }}><button type="button" style={primary} onClick={() => { setError(""); setPermSearch(""); setForm({ ...EMPTY_FORM }) }}>Make a key</button></div>

      {form && (
        <div role="dialog" aria-label="Make a key" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 10 }}>
          <label htmlFor="ak-name" style={{ fontSize: 12 }}>Name</label>
          <input id="ak-name" style={field} value={form.name} onChange={e => setForm({ ...form, name: e.target.value })} />
          <label htmlFor="ak-int" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Integration</label>
          <input id="ak-int" style={field} value={form.integration} onChange={e => setForm({ ...form, integration: e.target.value })} />
          <label htmlFor="ak-env" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Environment</label>
          <select id="ak-env" style={field} value={form.environment} onChange={e => setForm({ ...form, environment: e.target.value })}><option value="LIVE">Live</option><option value="TEST">Test</option></select>
          {grantable.length > 0 ? (<>
            <div style={{ fontSize: 12, marginTop: 8 }}>Permissions (only ones you hold yourself)</div>
            <input aria-label="Search permissions" style={{ ...field, marginTop: 4 }} placeholder="Search" value={permSearch} onChange={e => setPermSearch(e.target.value)} />
            <div role="group" aria-label="Permissions" style={{ maxHeight: 180, overflowY: "auto", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 6, marginTop: 4 }}>
              {filterGrantable(grantable, permSearch).map(g => (
                <label key={g.name} style={{ display: "block", fontSize: 12.5, padding: "2px 0" }}>
                  <input type="checkbox" checked={parsePermissions(form.permissions).includes(g.name)} onChange={() => setForm({ ...form, permissions: togglePermission(form.permissions, g.name) })} />
                  {" "}{g.name}{g.highRisk ? " (sensitive)" : ""}{g.description ? <span style={{ color: "var(--hf-text-muted)" }}> · {g.description}</span> : null}
                </label>))}
            </div>
            <div style={{ fontSize: 12, marginTop: 4 }}>{parsePermissions(form.permissions).length} chosen</div>
            {chosenSensitive(form.permissions, grantable) && <div style={{ fontSize: 12, color: TONE.warn, marginTop: 4 }}>{SENSITIVE_NOTE}</div>}
          </>) : (<>
            <label htmlFor="ak-perms" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Permissions (names, one per line; you can only give ones you hold yourself)</label>
            <textarea id="ak-perms" style={{ ...field, minHeight: 70 }} value={form.permissions} onChange={e => setForm({ ...form, permissions: e.target.value })} />
          </>)}
          <label htmlFor="ak-exp" style={{ fontSize: 12, display: "block", marginTop: 8 }}>Expires on (needed for sensitive keys)</label>
          <input id="ak-exp" type="date" style={field} value={form.expiresOn} onChange={e => setForm({ ...form, expiresOn: e.target.value })} />
          {problem && <div style={{ fontSize: 12, color: TONE.bad, marginTop: 6 }}>{problem}</div>}
          <div style={{ display: "flex", gap: 6, marginTop: 10 }}>
            <button type="button" style={btn} onClick={() => setForm(null)}>Cancel</button>
            <button type="button" style={primary} disabled={!!problem || create.isPending} onClick={() => create.mutate(form)}>{create.isPending ? "Making…" : "Make the key"}</button>
          </div>
        </div>)}

      {panel && panel.kind !== "history" && (
        <div role="dialog" aria-label={panel.kind === "rotate" ? "Replace a key" : "Revoke a key"} style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 10 }}>
          <div style={{ fontSize: 13, marginBottom: 6 }}>{panel.kind === "rotate"
            ? `Make a replacement for ${panel.key.name} with the same permissions. The old key keeps working until it is revoked.`
            : `Revoke ${panel.key.name} for good. Anything using it stops working at once.`}</div>
          {panel.kind === "rotate" && <label style={{ fontSize: 12, display: "block", marginBottom: 6 }}><input type="checkbox" checked={revokeOld} onChange={e => setRevokeOld(e.target.checked)} /> Revoke the old key now</label>}
          {(panel.kind === "revoke" || revokeOld) && <><label htmlFor="ak-reason" style={{ fontSize: 12 }}>Reason</label>
            <input id="ak-reason" style={field} value={reason} onChange={e => setReason(e.target.value)} /></>}
          <div style={{ display: "flex", gap: 6, marginTop: 10 }}>
            <button type="button" style={btn} onClick={() => setPanel(null)}>Cancel</button>
            {panel.kind === "rotate"
              ? <button type="button" style={primary} disabled={(revokeOld && !!reasonProblem(reason)) || rotate.isPending} onClick={() => rotate.mutate(panel.key)}>Make the replacement</button>
              : <button type="button" style={primary} disabled={!!reasonProblem(reason) || revoke.isPending} onClick={() => revoke.mutate(panel.key)}>Revoke the key</button>}
          </div>
        </div>)}

      {panel?.kind === "history" && <HistoryPanel k={panel.key} onClose={() => setPanel(null)} />}

      {secret && (
        <div role="dialog" aria-label="Your new key" style={{ border: "2px solid var(--hf-warning-text)", borderRadius: 10, padding: 12, marginTop: 10 }}>
          <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 4 }}>{secret.key.name}: copy the key now</div>
          <div style={{ fontSize: 12, marginBottom: 6 }}>{SECRET_NOTE}</div>
          <input aria-label="The key" readOnly style={{ ...field, fontFamily: "monospace" }} value={secret.secret} onFocus={e => e.currentTarget.select()} />
          {secret.key.status === "PENDING_APPROVAL" && <div style={{ fontSize: 12, marginTop: 6 }}>This key waits for a second person to approve it before it works.</div>}
          <div style={{ marginTop: 10 }}><button type="button" style={primary} onClick={() => { setSecret(null); create.reset(); rotate.reset() }}>I have copied it</button></div>
        </div>)}
    </section>)
}

function HistoryPanel({ k, onClose }: { k: KeyView; onClose: () => void }) {
  const events = useQuery<KeyEvent[]>({ queryKey: ["platform-api-key-history", k.id], retry: false, queryFn: async () => unwrap<KeyEvent[]>(await apiClient.get(`${API_KEYS_URL}/${k.id}/history`)) })
  const access = useQuery<KeyAccess[]>({ queryKey: ["platform-api-key-access", k.id], retry: false, queryFn: async () => unwrap<KeyAccess[]>(await apiClient.get(`${API_KEYS_URL}/${k.id}/access`)) })
  const ev = Array.isArray(events.data) ? events.data : [], ac = Array.isArray(access.data) ? access.data : []
  return (
    <div role="dialog" aria-label={`History of ${k.name}`} style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 10 }}>
      <div style={{ fontWeight: 700, fontSize: 13 }}>{k.name}</div>
      <div style={{ fontSize: 12, fontWeight: 600, marginTop: 6 }}>What has happened to the key</div>
      {events.isError && <div role="alert" style={{ fontSize: 12, color: TONE.bad }}>The history could not be loaded.</div>}
      <ul style={{ margin: "4px 0 0", paddingLeft: 18, fontSize: 12 }}>{ev.map((e, i) => <li key={i}>{day(e.at)} · {eventLabel(e.event)}{e.detail ? ` · ${e.detail}` : ""}</li>)}</ul>
      <div style={{ fontSize: 12, fontWeight: 600, marginTop: 8 }}>Recent calls (newest first, up to 100)</div>
      {access.isError && <div role="alert" style={{ fontSize: 12, color: TONE.bad }}>The calls could not be loaded.</div>}
      {!access.isError && !access.isLoading && ac.length === 0 && <div style={{ fontSize: 12 }}>No calls yet.</div>}
      <ul style={{ margin: "4px 0 0", paddingLeft: 18, fontSize: 12 }}>{ac.map((a, i) => <li key={i} style={{ color: outcomeOk(a.outcome) ? undefined : TONE.bad }}>{day(a.at)} · {a.method} {a.path} · {outcomeLabel(a.outcome)}</li>)}</ul>
      <div style={{ marginTop: 10 }}><button type="button" style={btn} onClick={onClose}>Close</button></div>
    </div>)
}
