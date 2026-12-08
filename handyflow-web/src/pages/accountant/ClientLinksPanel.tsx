// src/pages/accountant/ClientLinksPanel.tsx
// Who owns, directs or benefits from this client, and what it holds in others. Holders are other clients or people
// who are not clients (name only; no ID numbers are stored here).
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { inpAuto as inp, btn, Notice, btnPrimary } from "./ui"
import { fetchAllClients } from "./allClients"
const unwrap = (r: any) => r.data?.data ?? r.data

const KIND: Record<string, string> = { SHAREHOLDER: "Shareholder", DIRECTOR: "Director", TRUSTEE: "Trustee", BENEFICIARY: "Beneficiary", MEMBER: "Member", PARTNER: "Partner" }
const WITH_PERCENT = ["SHAREHOLDER", "MEMBER", "PARTNER"]

export default function ClientLinksPanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canWrite = usePermission("ACCOUNTANT_CLIENT_WRITE") || usePermission("ACCOUNTANT_WRITE")
  const key = ["acc-client-links", clientId]
  const [kind, setKind] = useState("SHAREHOLDER")
  const [holder, setHolder] = useState("")      // a client id, or "" to type a name
  const [name, setName] = useState("")
  const [percent, setPercent] = useState("")
  const [error, setError] = useState("")

  const { data } = useQuery<any>({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${clientId}/links`)) })
  const { data: clients = [] } = useQuery<any[]>({ queryKey: ["acc-clients"], queryFn: async () => await fetchAllClients() })
  const done = () => { setError(""); setName(""); setPercent(""); setHolder(""); qc.invalidateQueries({ queryKey: key }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const add = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accountant/clients/${clientId}/links`, {
      holderClientId: holder || null, holderName: holder ? null : name, kind, percent: WITH_PERCENT.includes(kind) ? Number(percent) : null }),
    onSuccess: done, onError: fail,
  })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/accountant/client-links/${id}`), onSuccess: done, onError: fail })
  const ready = (holder || name.trim()) && (!WITH_PERCENT.includes(kind) || percent)

  const row = (l: any) => (
    <li key={l.id} style={{ fontSize: 13, marginBottom: 3 }}>
      {l.otherName} <span style={{ color: "var(--hf-text-secondary)" }}>({KIND[l.kind] ?? l.kind}{l.percent != null ? `, ${l.percent}%` : ""})</span>
      {canWrite && <button style={{ ...btn, marginLeft: 8, padding: "1px 8px" }} onClick={() => remove.mutate(l.id)}>Remove</button>}
    </li>)

  return (
    <div>
      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 6 }}>Ownership and directors</div>
      {error && <Notice tone="bad">{error}</Notice>}
      {!data ? <div style={{ fontSize: 12 }}>Loading…</div> : (
        <>
          {data.holders.length === 0 ? <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No shareholders, directors or trustees recorded.</div> : <ul className="hf-acc-list" style={{ margin: "0 0 6px", paddingLeft: 18 }}>{data.holders.map(row)}</ul>}
          {data.holders.some((l: any) => l.kind === "SHAREHOLDER") && Number(data.shareholdingUnallocated) > 0 &&
            <div style={{ fontSize: 12, color: "var(--hf-warning-text, #92400e)" }}>{Number(data.shareholdingUnallocated)}% of the shares are not accounted for.</div>}
          {data.holdings.length > 0 && <>
            <div style={{ fontSize: 12, fontWeight: 600, margin: "8px 0 2px" }}>This client holds or directs</div>
            <ul className="hf-acc-list" style={{ margin: 0, paddingLeft: 18 }}>{data.holdings.map(row)}</ul></>}
          {(data.ended ?? []).length > 0 && <>
            <div style={{ fontSize: 12, fontWeight: 600, margin: "8px 0 2px", color: "var(--hf-text-secondary)" }}>Ended (kept for the FICA record)</div>
            <ul className="hf-acc-list" style={{ margin: 0, paddingLeft: 18 }}>
              {data.ended.map((l: any) => (
                <li key={l.id} style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 3 }}>
                  {l.name} ({KIND[l.kind] ?? l.kind}{l.percent != null ? `, ${l.percent}%` : ""}) — ended {l.endedOn}
                </li>))}
            </ul></>}
        </>
      )}
      {canWrite && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 8 }}>
          <select aria-label="Link kind" value={kind} onChange={e => setKind(e.target.value)} style={inp}>{Object.entries(KIND).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
          <select aria-label="Holder client" value={holder} onChange={e => setHolder(e.target.value)} style={{ ...inp, minWidth: 180 }}>
            <option value="">A person who is not a client…</option>
            {clients.filter((c: any) => c.id !== clientId).map((c: any) => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
          </select>
          {!holder && <input aria-label="Person's name" placeholder="Full name" value={name} maxLength={200} onChange={e => setName(e.target.value)} style={inp} />}
          {WITH_PERCENT.includes(kind) && <input aria-label="Percentage" placeholder="%" type="number" min={0} max={100} step="0.01" value={percent} onChange={e => setPercent(e.target.value)} style={{ ...inp, width: 70 }} />}
          <button style={btnPrimary} disabled={!ready || add.isPending} onClick={() => add.mutate()}>Add</button>
        </div>
      )}
    </div>
  )
}
