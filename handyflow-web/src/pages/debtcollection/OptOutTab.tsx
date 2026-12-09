// Do-not-contact register: people who asked not to be contacted. Recording stops sending on that channel; lifting needs a supervisor and a reason, and the history stays.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { CHANNELS, channelLabel, entryProblem, filterOptOuts, revokeProblem, type OptOut } from "./optout.logic"

const BASE = "/api/v1/debtcollection/communication-opt-outs"
const unwrap = (r: any) => r.data?.data ?? r.data
const btn: React.CSSProperties = { padding: "7px 14px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", fontSize: 13, fontWeight: 600, cursor: "pointer" }
const input: React.CSSProperties = { padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, fontFamily: "inherit" }
const th: React.CSSProperties = { textAlign: "left", padding: "6px 8px", fontSize: 12, color: "var(--hf-text-muted)", borderBottom: "1px solid var(--hf-border)" }
const td: React.CSSProperties = { padding: "7px 8px", fontSize: 13, borderBottom: "1px solid var(--hf-border)" }

export default function OptOutTab() {
  const qc = useQueryClient()
  const canManage = usePermission("DEBTCOLLECTION_MANAGE") || usePermission("DEBTCOLLECTION_ADMIN")
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const [contact, setContact] = useState(""), [channel, setChannel] = useState(""), [reason, setReason] = useState("")
  const [search, setSearch] = useState("")
  const [lifting, setLifting] = useState<string | null>(null), [liftReason, setLiftReason] = useState("")
  const [error, setError] = useState<string | null>(null)
  const list = useQuery<OptOut[]>({ queryKey: ["dc-optouts"], queryFn: async () => unwrap(await apiClient.get(BASE)) ?? [], enabled: canManage })
  const done = () => { setError(null); setLifting(null); setLiftReason(""); qc.invalidateQueries({ queryKey: ["dc-optouts"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const add = useMutation({ mutationFn: () => apiClient.post(BASE, { contact: contact.trim(), channel: channel || null, reason: reason.trim() }), onSuccess: () => { setContact(""); setReason(""); setChannel(""); done() }, onError: fail })
  const lift = useMutation({ mutationFn: (v: { id: string; reason: string }) => apiClient.post(`${BASE}/${v.id}/revoke`, { reason: v.reason }), onSuccess: done, onError: fail })

  if (!canManage) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>You do not have access to the do-not-contact register.</p>
  const problem = entryProblem(contact, reason)
  const rows = filterOptOuts(list.data ?? [], search)

  return (
    <div style={{ maxWidth: 960 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Do not contact</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>An email address or phone number added here is not sent messages on the chosen channel. Phone numbers match however they are written. Only a supervisor can lift an entry, and the history is kept.</p>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center", marginBottom: 6 }}>
        <input aria-label="Email or phone" placeholder="Email or phone" value={contact} onChange={e => setContact(e.target.value)} style={{ ...input, width: 220 }} />
        <select aria-label="Channel" value={channel} onChange={e => setChannel(e.target.value)} style={input}>{CHANNELS.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}</select>
        <input aria-label="Reason" placeholder="Reason" value={reason} onChange={e => setReason(e.target.value)} style={{ ...input, flex: 1, minWidth: 200 }} />
        <button style={btn} disabled={!!problem || add.isPending} onClick={() => add.mutate()}>Add</button>
      </div>
      {(contact || reason) && problem && <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>{problem}</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      <div style={{ margin: "14px 0 8px" }}><input aria-label="Search" placeholder="Search the register" value={search} onChange={e => setSearch(e.target.value)} style={{ ...input, width: 260 }} /></div>
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the register. Please try again.</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>{search ? "Nothing matches your search." : "Nobody is on the register."}</p>}
      {rows.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Contact</th><th style={th}>Channel</th><th style={th}>Reason</th><th style={th}>Added</th><th style={th} /></tr></thead>
          <tbody>{rows.map(o => (
            <tr key={o.id}>
              <td style={td}>{o.contactValue}</td><td style={td}>{channelLabel(o.channel)}</td><td style={td}>{o.reason}</td>
              <td style={td}>{(o.createdAt ?? "").slice(0, 10)}{o.recordedByUserName ? ` · ${o.recordedByUserName}` : ""}</td>
              <td style={td}>
                {canAdmin && lifting !== o.id && <button style={{ ...btn, padding: "4px 10px", fontSize: 12 }} onClick={() => { setLifting(o.id); setLiftReason("") }}>Lift</button>}
                {lifting === o.id && (
                  <span style={{ display: "inline-flex", gap: 6 }}>
                    <input aria-label="Reason for lifting" value={liftReason} onChange={e => setLiftReason(e.target.value)} style={{ ...input, padding: "5px 8px", fontSize: 12 }} />
                    <button style={{ ...btn, padding: "4px 10px", fontSize: 12 }} disabled={!!revokeProblem(liftReason) || lift.isPending} onClick={() => lift.mutate({ id: o.id, reason: liftReason.trim() })}>Confirm</button>
                  </span>
                )}
              </td>
            </tr>
          ))}</tbody>
        </table>
      )}
    </div>
  )
}
