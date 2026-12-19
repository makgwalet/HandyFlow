// Claims the brokerage helps clients with, from report to the insurer's answer. The brokerage does not decide claims.
// Amounts are notes only: nothing is paid, posted or counted towards commission.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick, money } from "../insurance/parts"
import { BASE } from "./lookups"
import { STATUSES, STATUS_TONE, claimLine, claimProblem, claimRequest, moveProblem, moveRequest, nextMoves, statusLabel, type ClaimForm, type MoveForm, type Needs } from "./claims.logic"

interface K { id: string; policyId: string; policyNumber: string | null; clientName: string; incidentDate: string; reportedOn: string; description: string; amountClaimed: number | null; amountSettled: number | null; status: string; insurerReference: string | null; outcomeNote: string | null }
interface Opt { id: string; policyNumber: string | null; clientName: string }
type Move = { k: K; to: string; label: string; needs: Needs }

const todayIso = () => new Date().toISOString().slice(0, 10)

export default function ClaimsTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [status, setStatus] = useState(""), [editing, setEditing] = useState<K | "new" | null>(null), [moving, setMoving] = useState<Move | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-claims", status], queryFn: async () => (await apiClient.get(`${BASE}/claims`, { params: status ? { status } : {} })).data as K[] })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-claims"] })
  const plain = useMutation({
    mutationFn: (v: { id: string; to: string }) => apiClient.post(`${BASE}/claims/${v.id}/move`, moveRequest(v.to, null, { reference: "", amount: "", note: "" })),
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
        {canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Log a claim</Btn>}
      </>}>Claims</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>{isLoading || isError ? "" : claimLine(rows)} A log of claims you help clients with. The insurer decides each claim. Amounts here are notes: nothing is paid or posted.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the claims. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No claims to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>What happened</th><th style={th}>Reported</th><th style={{ ...th, textAlign: "right" }}>Claimed</th><th style={{ ...th, textAlign: "right" }}>Settled</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(k => (
              <tr key={k.id}>
                <td style={td}>{k.policyNumber ?? "—"}<div style={muted}>{k.clientName}</div></td>
                <td style={td}>{k.description}<div style={muted}>On {day(k.incidentDate)}</div></td>
                <td style={td}>{day(k.reportedOn)}</td>
                <td style={{ ...td, textAlign: "right" }}>{k.amountClaimed == null ? "" : money(k.amountClaimed)}</td>
                <td style={{ ...td, textAlign: "right" }}>{k.amountSettled == null ? "" : money(k.amountSettled)}</td>
                <td style={td}><Pill tone={STATUS_TONE[k.status] ?? "neutral"}>{statusLabel(k.status)}</Pill>{k.insurerReference && <div style={muted}>Ref {k.insurerReference}</div>}{k.outcomeNote && <div style={muted}>{k.outcomeNote}</div>}</td>
                <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && <>
                  {k.status === "REPORTED" && <><Btn small onClick={() => setEditing(k)}>Edit</Btn>{" "}</>}
                  {nextMoves(k.status).map(m => <span key={m.to}><Btn small disabled={plain.isPending} onClick={() => m.needs ? setMoving({ k, ...m }) : plain.mutate({ id: k.id, to: m.to })}>{m.label}</Btn>{" "}</span>)}</>}</td>
              </tr>))}</tbody></table>)}
      </div>
      {editing && <ClaimDialog k={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={refresh} />}
      {moving && <MoveDialog m={moving} onClose={() => setMoving(null)} onSaved={refresh} />}
    </div>
  )
}

function ClaimDialog({ k, onClose, onSaved }: { k: K | null; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const [f, setF] = useState<ClaimForm>(k
    ? { policyId: k.policyId, incidentDate: k.incidentDate, description: k.description, amountClaimed: k.amountClaimed == null ? "" : String(k.amountClaimed) }
    : { policyId: "", incidentDate: "", description: "", amountClaimed: "" })
  const [err, setErr] = useState("")
  const options = useQuery({ queryKey: ["ib-claim-policies"], enabled: !k, queryFn: async () => (await apiClient.get(`${BASE}/claim-policies`)).data as Opt[] })
  const set = (key: keyof ClaimForm) => (v: string) => setF({ ...f, [key]: v })
  const save = useMutation({
    mutationFn: () => k ? apiClient.put(`${BASE}/claims/${k.id}`, claimRequest(f)) : apiClient.post(`${BASE}/claims`, claimRequest(f)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = claimProblem(f, today, !k)
  return (
    <Dialog title={k ? "Edit claim" : "Log a claim"} onClose={onClose} width={540}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {!k && <Pick label="Policy" value={f.policyId} onChange={set("policyId")} blank="Choose a policy" options={(options.data ?? []).map(o => [o.id, `${o.policyNumber ?? "Bound"} · ${o.clientName}`] as const)} />}
      <Input label="Date it happened" type="date" value={f.incidentDate} onChange={set("incidentDate")} />
      <Input label="What happened" value={f.description} onChange={set("description")} />
      <Input label="Amount claimed (optional)" type="number" value={f.amountClaimed} onChange={set("amountClaimed")} />
      <div style={muted}>Do not record identity numbers here. The amount is a note: nothing is paid or posted.</div>
      {f.description && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function MoveDialog({ m, onClose, onSaved }: { m: Move; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<MoveForm>({ reference: "", amount: "", note: "" }), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/claims/${m.k.id}/move`, moveRequest(m.to, m.needs, f)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = moveProblem(m.needs, f)
  return (
    <Dialog title={`${m.label}: ${m.k.policyNumber ?? "claim"}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label="The insurer's claim reference (optional)" value={f.reference} onChange={v => setF({ ...f, reference: v })} />
      {m.needs === "amount" && <Input label="Amount settled" type="number" value={f.amount} onChange={v => setF({ ...f, amount: v })} autoFocus />}
      <Input label={m.needs === "note" ? "Why?" : "Note (optional)"} value={f.note} onChange={v => setF({ ...f, note: v })} />
      <div style={muted}>A closed claim cannot be edited afterwards. The amount is a note: nothing is paid or posted.</div>
      {problem && (f.note || f.amount || f.reference) && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
