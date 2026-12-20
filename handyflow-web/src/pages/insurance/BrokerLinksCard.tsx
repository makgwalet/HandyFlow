// Settings card: private links for a broker. The secret is shown once, when the link is made.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { BROKER_DAYS, BROKER_STATE_LABEL, brokerLinkProblem, brokerLinkRequest, brokerLinkUrl } from "./insurance.logic"
import { Input, Pick } from "./parts"

interface LinkRow { id: string; label: string; brokerEmail: string | null; canWrite: boolean; legalEntityName: string | null; state: string; expiresAt: string; lastUsedAt: string | null; useCount: number }
const BASE = "/api/v1/insurance/broker-links"
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export function BrokerLinksCard() {
  const qc = useQueryClient()
  const links = useQuery<LinkRow[]>({ queryKey: ["ins-broker-links"], queryFn: async () => { const d = unwrap<LinkRow[]>(await apiClient.get(BASE)); return Array.isArray(d) ? d : [] } })
  const [making, setMaking] = useState(false), [shown, setShown] = useState<string | null>(null)
  const revoke = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/${id}/revoke`),
    onSuccess: () => { toast.success("Link switched off"); qc.invalidateQueries({ queryKey: ["ins-broker-links"] }) },
    onError: async e => toast.error(await errorText(e, "That did not work")),
  })
  return (
    <div style={{ ...card, marginBottom: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 6 }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>Broker access</div>
        <Btn small kind="primary" onClick={() => setMaking(true)}>New link</Btn>
      </div>
      <div style={{ ...muted, marginBottom: 8 }}>A private link lets your broker see policies, claims and premiums without a login, and (if you allow it) add documents and claim notes. Anyone with the link can use it, so send it only to the broker. It stops working on its expiry date, or sooner if you switch it off.</div>
      {links.isLoading ? <Empty>Loading…</Empty> : (links.data ?? []).length === 0 ? <Empty>No broker links yet.</Empty> : (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Broker</th><th style={th}>Can</th><th style={th}>Expires</th><th style={th}>Last used</th><th style={th}>Status</th><th style={th} /></tr></thead>
          <tbody>{(links.data ?? []).map(l => (
            <tr key={l.id}>
              <td style={td}><b>{l.label}</b><div style={muted}>{[l.brokerEmail, l.legalEntityName].filter(Boolean).join(" · ")}</div></td>
              <td style={td}>{l.canWrite ? "View and add" : "View only"}</td>
              <td style={td}>{day(l.expiresAt)}</td>
              <td style={td}>{l.lastUsedAt ? `${day(l.lastUsedAt)} (${l.useCount})` : "Never"}</td>
              <td style={td}>{BROKER_STATE_LABEL[l.state] ?? l.state}</td>
              <td style={{ ...td, textAlign: "right" }}>{l.state === "ACTIVE" && <Btn small kind="danger" disabled={revoke.isPending} onClick={() => revoke.mutate(l.id)}>Switch off</Btn>}</td>
            </tr>))}</tbody>
        </table>)}
      {making && <NewLink onClose={() => setMaking(false)} onMade={url => { setMaking(false); setShown(url); qc.invalidateQueries({ queryKey: ["ins-broker-links"] }) }} />}
      {shown && (
        <Dialog title="Send this link to your broker" onClose={() => setShown(null)} width={560} footer={<Btn kind="primary" onClick={() => setShown(null)}>Done</Btn>}>
          <div style={{ ...muted, marginBottom: 8 }}>This is the only time the link is shown. Copy it now. If you lose it, switch it off and make a new one.</div>
          <input readOnly value={shown} aria-label="Broker link" onFocus={e => e.currentTarget.select()} style={{ width: "100%", padding: 8, fontSize: 12 }} />
          <div style={{ marginTop: 8 }}><Btn onClick={() => { navigator.clipboard?.writeText(shown).then(() => toast.success("Link copied"), () => toast.error("Could not copy. Select it and copy by hand.")) }}>Copy</Btn></div>
        </Dialog>)}
    </div>
  )
}

function NewLink({ onClose, onMade }: { onClose: () => void; onMade: (url: string) => void }) {
  const [label, setLabel] = useState(""), [email, setEmail] = useState(""), [days, setDays] = useState("30"), [canWrite, setCanWrite] = useState(true), [entity, setEntity] = useState(""), [err, setErr] = useState("")
  const entities = useQuery<{ id: string; name: string }[]>({ queryKey: ["ins-entities"], queryFn: async () => { const d = unwrap<{ id: string; name: string }[]>(await apiClient.get("/api/v1/insurance/policies/entities")); return Array.isArray(d) ? d : [] } })
  const problem = brokerLinkProblem(label, email)
  const make = useMutation({
    mutationFn: async () => unwrap<{ path: string }>(await apiClient.post(BASE, brokerLinkRequest(label, email, days, canWrite, entity))),
    onSuccess: r => onMade(brokerLinkUrl(window.location.origin, r.path)),
    onError: async e => setErr(await errorText(e, "Could not make the link")),
  })
  return (
    <Dialog title="New broker link" onClose={onClose} width={520}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || make.isPending} onClick={() => { setErr(""); make.mutate() }}>{make.isPending ? "Making…" : "Make link"}</Btn></>}>
      <Input label="Name (the broker's company)" value={label} onChange={setLabel} maxLength={150} autoFocus />
      <Input label="Broker's email (optional, for your records)" value={email} onChange={setEmail} maxLength={255} />
      <Pick label="Lasts" value={days} onChange={setDays} options={BROKER_DAYS} />
      {(entities.data ?? []).length > 0 && <Pick label="Show only this entity" value={entity} onChange={setEntity} options={(entities.data ?? []).map(e => [e.id, e.name] as [string, string])} blank="All entities" />}
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, margin: "8px 0" }}>
        <input type="checkbox" checked={canWrite} onChange={e => setCanWrite(e.target.checked)} aria-label="Allow the broker to add documents and claim notes" /> Allow the broker to add documents and claim notes
      </label>
      {problem && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
