// Staff side of a client's private link: make one (shown once), see the ones made, switch one off.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, Pill, day, inp, muted } from "../projects/tabs/pmKit"
import { BASE } from "./lookups"
import { LINK_DAYS, LINK_NOTE, SHOW_FEES_NOTE, STATE_LABEL, linkAddress, linkProblem, linkRequest, type LinkRow } from "./clientlink.logic"

const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export function ClientLinkPanel({ clientId }: { clientId: string }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [making, setMaking] = useState(false)
  const key = ["ib-client-links", clientId]
  const links = useQuery({ queryKey: key, enabled: canWrite, retry: false, queryFn: async () => unwrap<LinkRow[]>(await apiClient.get(`${BASE}/clients/${clientId}/portal-links`)) ?? [] })
  const revoke = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/portal-links/${id}/revoke`),
    onSuccess: () => { toast.success("Link switched off"); qc.invalidateQueries({ queryKey: key }) },
    onError: async e => toast.error(await errorText(e, "Could not switch the link off")),
  })
  if (!canWrite) return null
  return (
    <div style={{ margin: "14px 0 4px" }}>
      <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>Client link</div>
        <Btn small onClick={() => setMaking(true)}>Make a link</Btn>
      </div>
      {links.isError ? <ErrorLine text="Could not load the links." />
        : (links.data ?? []).length === 0 ? <div style={{ ...muted, padding: "5px 0" }}>No link made yet.</div>
        : (links.data ?? []).map(l => (
          <div key={l.id} style={{ display: "flex", gap: 8, alignItems: "center", padding: "4px 0", fontSize: 13, flexWrap: "wrap" }}>
            <Pill tone={l.state === "ACTIVE" ? "success" : "neutral"}>{STATE_LABEL[l.state]}</Pill>
            <span>{l.label ?? "Link"}</span>
            {l.showFees && <Pill tone="info">Fees shown</Pill>}
            <span style={muted}>until {day(l.expiresAt)} · opened {l.useCount} {l.useCount === 1 ? "time" : "times"}{l.lastUsedAt ? `, last ${day(l.lastUsedAt)}` : ""}</span>
            {l.state === "ACTIVE" && <Btn small disabled={revoke.isPending} onClick={() => revoke.mutate(l.id)}>Switch off</Btn>}
          </div>))}
      {making && <MakeDialog clientId={clientId} onDone={() => qc.invalidateQueries({ queryKey: key })} onClose={() => setMaking(false)} />}
    </div>
  )
}

function MakeDialog({ clientId, onDone, onClose }: { clientId: string; onDone: () => void; onClose: () => void }) {
  const [label, setLabel] = useState(""), [days, setDays] = useState<number>(30), [fees, setFees] = useState(false), [err, setErr] = useState(""), [address, setAddress] = useState("")
  const problem = linkProblem(label, days)
  const make = useMutation({
    mutationFn: async () => unwrap<{ path: string }>(await apiClient.post(`${BASE}/clients/${clientId}/portal-links`, linkRequest(label, days, fees))),
    onSuccess: r => { setAddress(linkAddress(window.location.origin, r.path)); onDone() },
    onError: async e => setErr(await errorText(e, "Could not make the link")),
  })
  return (
    <Dialog title="Client link" onClose={onClose} width={560}
      footer={address ? <Btn kind="primary" onClick={onClose}>Done</Btn> : <><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || make.isPending} onClick={() => { setErr(""); make.mutate() }}>{make.isPending ? "Making…" : "Make link"}</Btn></>}>
      <div style={{ ...muted, marginBottom: 10 }}>{LINK_NOTE}</div>
      {address ? (
        <div>
          <input readOnly value={address} aria-label="The client link" style={inp} onFocus={e => e.currentTarget.select()} />
          <div style={{ marginTop: 8 }}><Btn small onClick={async () => { try { await navigator.clipboard.writeText(address); toast.success("Copied") } catch { toast.error("Could not copy. Select the address and copy it.") } }}>Copy</Btn></div>
        </div>
      ) : (
        <>
          <label style={{ fontSize: 12, display: "block", marginBottom: 8 }}>Name (optional, only for you)
            <input value={label} onChange={e => setLabel(e.target.value)} maxLength={100} style={inp} />
          </label>
          <label style={{ fontSize: 12, display: "block" }}>Lasts
            <select value={days} onChange={e => setDays(Number(e.target.value))} style={inp}>{LINK_DAYS.map(d => <option key={d} value={d}>{d} days</option>)}</select>
          </label>
          <label style={{ fontSize: 12, display: "flex", gap: 6, alignItems: "flex-start", marginTop: 8 }}>
            <input type="checkbox" checked={fees} onChange={e => setFees(e.target.checked)} aria-label="Show fees" />
            <span>{SHOW_FEES_NOTE}</span>
          </label>
          {problem && <ErrorLine text={problem} />}
          {err && <ErrorLine text={err} />}
        </>)}
    </Dialog>
  )
}
