// Fees the brokerage charges clients. A record only: nothing is invoiced or posted to the ledger, and no price is supplied.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick, money } from "../insurance/parts"
import { BASE, useLookups } from "./lookups"
import { STATUSES, STATUS_TONE, feeProblem, feeRequest, feesLine, moveProblem, moveRequest, nextMoves, statusLabel, type FeeForm } from "./fees.logic"

interface F { id: string; clientId: string; clientName: string; policyNumber: string | null; feeTypeName: string; amount: number; chargedOn: string; reference: string | null; note: string | null; status: string; paidOn: string | null; waiveReason: string | null }
interface Label { id: string; kind: string; name: string }
type Move = { f: F; to: string; label: string }

const todayIso = () => new Date().toISOString().slice(0, 10)

export default function FeesTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [status, setStatus] = useState(""), [editing, setEditing] = useState<F | "new" | null>(null), [moving, setMoving] = useState<Move | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-fees", status], queryFn: async () => (await apiClient.get(`${BASE}/client-fees`, { params: status ? { status } : {} })).data as F[] })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-fees"] })
  const rows = data ?? []
  return (
    <div>
      <SectionTitle right={<>
        <select aria-label="Show" value={status} onChange={e => setStatus(e.target.value)}>
          <option value="">All</option>
          {STATUSES.map(([c, l]) => <option key={c} value={c}>{l}</option>)}
        </select>{" "}
        {canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Record a fee</Btn>}
      </>}>Client fees</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>{isLoading || isError ? "" : feesLine(rows)} A record of fees you charge clients. Nothing here is invoiced or posted, and commission is not affected.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the fees. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No fees to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Client</th><th style={th}>Fee</th><th style={th}>Charged</th><th style={{ ...th, textAlign: "right" }}>Amount</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(f => (
              <tr key={f.id}>
                <td style={td}>{f.clientName}{f.policyNumber && <div style={muted}>Policy {f.policyNumber}</div>}</td>
                <td style={td}>{f.feeTypeName}{f.reference && <div style={muted}>Ref {f.reference}</div>}{f.note && <div style={muted}>{f.note}</div>}</td>
                <td style={td}>{day(f.chargedOn)}</td>
                <td style={{ ...td, textAlign: "right" }}>{money(f.amount)}</td>
                <td style={td}><Pill tone={STATUS_TONE[f.status] ?? "neutral"}>{statusLabel(f.status)}</Pill>{f.paidOn && <div style={muted}>On {day(f.paidOn)}</div>}{f.waiveReason && <div style={muted}>{f.waiveReason}</div>}</td>
                <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && f.status === "CHARGED" && <>
                  <Btn small onClick={() => setEditing(f)}>Edit</Btn>{" "}
                  {nextMoves(f.status).map(m => <span key={m.to}><Btn small onClick={() => setMoving({ f, ...m })}>{m.label}</Btn>{" "}</span>)}</>}</td>
              </tr>))}</tbody></table>)}
      </div>
      {editing && <FeeDialog f={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={refresh} />}
      {moving && <MoveDialog m={moving} onClose={() => setMoving(null)} onSaved={refresh} />}
    </div>
  )
}

export function FeeDialog({ f: fee, clientId, onClose, onSaved }: { f: F | null; clientId?: string; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const { clients } = useLookups()
  const [f, setF] = useState<FeeForm>(fee
    ? { clientId: fee.clientId, policyId: "", feeTypeId: "", amount: String(fee.amount), chargedOn: fee.chargedOn, reference: fee.reference ?? "", note: fee.note ?? "" }
    : { clientId: clientId ?? "", policyId: "", feeTypeId: "", amount: "", chargedOn: today, reference: "", note: "" })
  const [err, setErr] = useState("")
  const types = useQuery({ queryKey: ["ib-labels"], enabled: !fee, queryFn: async () => (await apiClient.get(`${BASE}/client-labels`)).data as Label[] })
  const policies = useQuery({ queryKey: ["ib-fee-policies", f.clientId], enabled: !fee && !!f.clientId, queryFn: async () => (await apiClient.get(`${BASE}/clients/${f.clientId}/fee-policies`)).data as { id: string; policyNumber: string | null }[] })
  const feeTypes = (types.data ?? []).filter(l => l.kind === "FEE_TYPE")
  const set = (key: keyof FeeForm) => (v: string) => setF(key === "clientId" ? { ...f, clientId: v, policyId: "" } : { ...f, [key]: v })
  const save = useMutation({
    mutationFn: () => fee ? apiClient.put(`${BASE}/client-fees/${fee.id}`, feeRequest(f)) : apiClient.post(`${BASE}/client-fees`, feeRequest(f)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = feeProblem(f, today, !fee)
  return (
    <Dialog title={fee ? "Edit fee" : "Record a fee"} onClose={onClose} width={540}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {!fee && <>
        <Pick label="Client" value={f.clientId} onChange={set("clientId")} blank="Choose a client" options={clients.filter(c => !clientId || c.id === clientId).map(c => [c.id, c.clientName] as const)} />
        <Pick label="Policy (optional)" value={f.policyId} onChange={set("policyId")} blank="Not tied to a policy" options={(policies.data ?? []).map(p => [p.id, p.policyNumber ?? "Bound"] as const)} />
        {types.isSuccess && feeTypes.length === 0
          ? <div style={muted}>No fee types are set up yet. An admin can add them under "Stages and segments" on the Clients tab.</div>
          : <Pick label="Fee type" value={f.feeTypeId} onChange={set("feeTypeId")} blank="Choose a fee type" options={feeTypes.map(l => [l.id, l.name] as const)} />}
      </>}
      <Input label="Amount" type="number" value={f.amount} onChange={set("amount")} />
      <Input label="Date charged" type="date" value={f.chargedOn} onChange={set("chargedOn")} />
      <Input label="Reference (optional)" value={f.reference} onChange={set("reference")} />
      <Input label="Note (optional)" value={f.note} onChange={set("note")} />
      <div style={muted}>You type the amount: no price is filled in. Do not record identity numbers here. Nothing is invoiced or posted.</div>
      {f.amount && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function MoveDialog({ m, onClose, onSaved }: { m: Move; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const [paidOn, setPaidOn] = useState(today), [reason, setReason] = useState(""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/client-fees/${m.f.id}/move`, moveRequest(m.to, paidOn, reason)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = moveProblem(m.to, paidOn, reason, m.f.chargedOn, today)
  return (
    <Dialog title={`${m.label}: ${m.f.feeTypeName}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {m.to === "PAID" ? <Input label="Date paid" type="date" value={paidOn} onChange={setPaidOn} /> : <Input label="Why is it waived?" value={reason} onChange={setReason} autoFocus />}
      <div style={muted}>A paid or waived fee cannot be edited afterwards. Nothing is invoiced or posted.</div>
      {m.to === "WAIVED" && reason && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
