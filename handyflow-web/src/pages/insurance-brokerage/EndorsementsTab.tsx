// Mid-term changes to policies, from request to the insurer's answer. A record only: nothing here changes a policy, raises an invoice or posts.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import { STATUSES, STATUS_TONE, TYPES, endorsementProblem, endorsementRequest, labelOf, moveProblem, moveRequest, nextMoves, premiumNote, type EndorsementForm } from "./endorsements.logic"

interface E { id: string; policyId: string; policyNumber: string | null; clientName: string; endorsementType: string; effectiveDate: string; description: string; premiumChange: number | null; status: string; insurerReference: string | null; declineReason: string | null }
interface Opt { id: string; policyNumber: string | null; clientName: string }

export default function EndorsementsTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [status, setStatus] = useState(""), [editing, setEditing] = useState<E | "new" | null>(null)
  const [moving, setMoving] = useState<{ e: E; to: string; label: string; needs: "reference" | "reason" | null } | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-endorsements", status], queryFn: async () => (await apiClient.get(`${BASE}/endorsements`, { params: status ? { status } : {} })).data as E[] })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-endorsements"] })
  const plain = useMutation({
    mutationFn: (v: { id: string; to: string }) => apiClient.post(`${BASE}/endorsements/${v.id}/move`, moveRequest(v.to, null, "")),
    onSuccess: refresh, onError: async e => toast.error(await errorText(e, "That did not work")),
  })
  const rows = data ?? []
  return (
    <div>
      <SectionTitle right={<>
        <select aria-label="Show" value={status} onChange={e => setStatus(e.target.value)}>
          <option value="">All</option>
          {STATUSES.map(([c, l]) => <option key={c} value={c}>{l}</option>)}
        </select>{" "}
        {canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Record a change</Btn>}
      </>}>Endorsements</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>A record of mid-term changes and what the insurer said. Nothing here changes the policy, raises an invoice or posts to the ledger: update the policy separately.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the endorsements. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No endorsements to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>Change</th><th style={th}>Takes effect</th><th style={{ ...th, textAlign: "right" }}>Premium change</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(e => (
              <tr key={e.id}>
                <td style={td}>{e.policyNumber ?? "—"}<div style={muted}>{e.clientName}</div></td>
                <td style={td}>{labelOf(TYPES, e.endorsementType)}<div style={muted}>{e.description}</div></td>
                <td style={td}>{day(e.effectiveDate)}</td>
                <td style={{ ...td, textAlign: "right" }}>{premiumNote(e.premiumChange)}</td>
                <td style={td}><Pill tone={STATUS_TONE[e.status] ?? "neutral"}>{labelOf(STATUSES, e.status)}</Pill>{e.insurerReference && <div style={muted}>Ref {e.insurerReference}</div>}{e.declineReason && <div style={muted}>{e.declineReason}</div>}</td>
                <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && <>
                  {e.status === "REQUESTED" && <><Btn small onClick={() => setEditing(e)}>Edit</Btn>{" "}</>}
                  {nextMoves(e.status).map(m => <span key={m.to}><Btn small disabled={plain.isPending} onClick={() => m.needs ? setMoving({ e, ...m }) : plain.mutate({ id: e.id, to: m.to })}>{m.label}</Btn>{" "}</span>)}</>}</td>
              </tr>))}</tbody></table>)}
      </div>
      {editing && <EndorsementDialog e={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={refresh} />}
      {moving && <MoveDialog m={moving} onClose={() => setMoving(null)} onSaved={refresh} />}
    </div>
  )
}

function EndorsementDialog({ e, onClose, onSaved }: { e: E | null; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<EndorsementForm>(e
    ? { policyId: e.policyId, endorsementType: e.endorsementType, effectiveDate: e.effectiveDate, description: e.description, premiumChange: e.premiumChange == null ? "" : String(e.premiumChange) }
    : { policyId: "", endorsementType: "ADD_ASSET", effectiveDate: "", description: "", premiumChange: "" })
  const [err, setErr] = useState("")
  const options = useQuery({ queryKey: ["ib-endorsement-policies"], enabled: !e, queryFn: async () => (await apiClient.get(`${BASE}/endorsement-policies`)).data as Opt[] })
  const set = (k: keyof EndorsementForm) => (v: string) => setF({ ...f, [k]: v })
  const save = useMutation({
    mutationFn: () => e ? apiClient.put(`${BASE}/endorsements/${e.id}`, endorsementRequest(f)) : apiClient.post(`${BASE}/endorsements`, endorsementRequest(f)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = endorsementProblem(f, !e)
  return (
    <Dialog title={e ? "Edit request" : "Record a change"} onClose={onClose} width={540}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {!e && <Pick label="Policy" value={f.policyId} onChange={set("policyId")} blank="Choose a policy" options={(options.data ?? []).map(o => [o.id, `${o.policyNumber ?? "Bound"} · ${o.clientName}`] as const)} />}
      <Pick label="Kind of change" value={f.endorsementType} onChange={set("endorsementType")} options={TYPES} />
      <Input label="Takes effect on" type="date" value={f.effectiveDate} onChange={set("effectiveDate")} />
      <Input label="What is changing" value={f.description} onChange={set("description")} />
      <Input label="Premium change the insurer quoted (optional, negative for a reduction)" type="number" value={f.premiumChange} onChange={set("premiumChange")} />
      <div style={muted}>Do not record identity numbers here. This is a note of what was quoted: it is not applied to the policy.</div>
      {f.description && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function MoveDialog({ m, onClose, onSaved }: { m: { e: E; to: string; label: string; needs: "reference" | "reason" | null }; onClose: () => void; onSaved: () => void }) {
  const [text, setText] = useState(""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/endorsements/${m.e.id}/move`, moveRequest(m.to, m.needs, text)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = moveProblem(m.needs, text)
  return (
    <Dialog title={`${m.label}: ${m.e.policyNumber ?? "change"}`} onClose={onClose} width={460}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label={m.needs === "reference" ? "The insurer's reference" : "Why was it declined?"} value={text} onChange={setText} autoFocus />
      <div style={muted}>A confirmed or declined change cannot be edited afterwards.</div>
      {text && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
