// A client's onboarding checklist, and (for admins) setting up the checklist the company asks for.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, Pill, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import { DECISIONS, ITEM_STATUS, ONBOARDING_STATUS, ONBOARDING_TONE, labelOf, nextSteps, readinessNote } from "./onboarding.logic"

interface Item { id: string; itemName: string; required: boolean; status: string; evidenceReference: string | null; waiveReason: string | null; verifiedOn: string | null }
interface Onboarding { status: string; missingRequired: number; items: Item[]; decisions: { decision: string; note: string | null; decidedAt: string }[] }

export function OnboardingPanel({ clientId }: { clientId: string }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const key = ["ib-onboarding", clientId]
  const { data, isError, isLoading } = useQuery({ queryKey: key, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/onboarding`)).data as Onboarding })
  const refresh = () => qc.invalidateQueries({ queryKey: key })
  const [step, setStep] = useState<{ item: Item; to: string; needs: "evidence" | "reason" | null } | null>(null)
  const [deciding, setDeciding] = useState(false), [adding, setAdding] = useState(false)
  const start = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/clients/${clientId}/onboarding/start`),
    onSuccess: () => { toast.success("Onboarding started"); refresh() },
    onError: async e => toast.error(await errorText(e, "Could not start onboarding")),
  })
  const change = useMutation({
    mutationFn: (v: { id: string; status: string; evidenceReference?: string; reason?: string }) => apiClient.post(`${BASE}/onboarding-items/${v.id}/status`, v),
    onSuccess: () => { refresh(); setStep(null) },
    onError: async e => toast.error(await errorText(e, "Could not change that item")),
  })
  const o = data
  return (
    <>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "16px 0 6px" }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>Onboarding {o && <Pill tone={ONBOARDING_TONE[o.status] ?? "neutral"}>{labelOf(ONBOARDING_STATUS, o.status)}</Pill>}</div>
        <div>
          {canWrite && o?.status === "NOT_STARTED" && <Btn small disabled={start.isPending} onClick={() => start.mutate()}>Start onboarding</Btn>}
          {canWrite && o && o.status !== "NOT_STARTED" && <><Btn small onClick={() => setAdding(true)}>Add item</Btn>{" "}</>}
          {isAdmin && o && o.status !== "NOT_STARTED" && <Btn small onClick={() => setDeciding(true)}>Decide</Btn>}
        </div>
      </div>
      {isError ? <div style={muted}>Could not load the checklist.</div> : isLoading || !o ? <div style={muted}>Loading…</div> : (
        <>
          <div style={{ ...muted, marginBottom: 6 }}>{readinessNote(o.status, o.missingRequired)}</div>
          {o.items.length > 0 && (
            <div style={{ overflowX: "auto" }}><table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>Item</th><th style={th}>Status</th><th style={th}>Evidence kept at</th><th /></tr></thead>
              <tbody>{o.items.map(i => (
                <tr key={i.id}>
                  <td style={td}>{i.itemName}{!i.required && <div style={muted}>Optional</div>}</td>
                  <td style={td}>{labelOf(ITEM_STATUS, i.status)}{i.verifiedOn && <div style={muted}>{day(i.verifiedOn)}</div>}{i.waiveReason && <div style={muted}>{i.waiveReason}</div>}</td>
                  <td style={td}>{i.evidenceReference ?? ""}</td>
                  <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && nextSteps(i.status, isAdmin).map(n => (
                    <span key={n.label}><Btn small disabled={change.isPending} onClick={() => n.needs ? setStep({ item: i, to: n.to, needs: n.needs }) : change.mutate({ id: i.id, status: n.to })}>{n.label}</Btn>{" "}</span>))}</td>
                </tr>))}</tbody></table></div>)}
          {o.decisions.length > 0 && <div style={{ ...muted, marginTop: 6 }}>Latest decision: {labelOf(DECISIONS, o.decisions[0].decision)} on {day(o.decisions[0].decidedAt)}{o.decisions[0].note ? ` — ${o.decisions[0].note}` : ""}</div>}
        </>)}
      {step && <StepDialog step={step} busy={change.isPending} onClose={() => setStep(null)} onSave={(text) => change.mutate({ id: step.item.id, status: step.to, ...(step.needs === "evidence" ? { evidenceReference: text } : { reason: text }) })} />}
      {deciding && <DecisionDialog clientId={clientId} onClose={() => setDeciding(false)} onSaved={refresh} />}
      {adding && <AddItemDialog clientId={clientId} onClose={() => setAdding(false)} onSaved={refresh} />}
    </>
  )
}

function StepDialog({ step, busy, onClose, onSave }: { step: { item: Item; to: string; needs: "evidence" | "reason" | null }; busy: boolean; onClose: () => void; onSave: (text: string) => void }) {
  const [text, setText] = useState("")
  const evidence = step.needs === "evidence"
  return (
    <Dialog title={`${step.item.itemName}: ${labelOf(ITEM_STATUS, step.to).toLowerCase()}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={text.trim().length < (evidence ? 1 : 3) || busy} onClick={() => onSave(text)}>{busy ? "Saving…" : "Save"}</Btn></>}>
      <Input label={evidence ? "Where is the evidence kept? (a folder or file reference, not the document number)" : "Why is this item waived?"} value={text} onChange={setText} autoFocus />
    </Dialog>
  )
}

function DecisionDialog({ clientId, onClose, onSaved }: { clientId: string; onClose: () => void; onSaved: () => void }) {
  const [decision, setDecision] = useState("APPROVED"), [note, setNote] = useState(""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/clients/${clientId}/onboarding/decision`, { decision, note }),
    onSuccess: () => { toast.success("Decision recorded"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not record the decision")),
  })
  return (
    <Dialog title="Decide on onboarding" onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Record decision"}</Btn></>}>
      <Pick label="Decision" value={decision} onChange={setDecision} options={DECISIONS} />
      <Input label={decision === "APPROVED" ? "Note (optional)" : "Reason"} value={note} onChange={setNote} />
      <div style={muted}>A decision is kept on record and is never edited. To change it, record a new one.</div>
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function AddItemDialog({ clientId, onClose, onSaved }: { clientId: string; onClose: () => void; onSaved: () => void }) {
  const [name, setName] = useState(""), [required, setRequired] = useState(true), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/clients/${clientId}/onboarding/items`, { itemName: name, required }),
    onSuccess: () => { toast.success("Item added"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not add the item")),
  })
  return (
    <Dialog title="Add a checklist item for this client" onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!name.trim() || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Add"}</Btn></>}>
      <Input label="Item" value={name} onChange={setName} autoFocus />
      <label style={{ display: "flex", gap: 8, fontSize: 13, margin: "8px 0" }}><input type="checkbox" checked={required} onChange={e => setRequired(e.target.checked)} />Required before approval</label>
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

interface Template { id: string; clientType: string; itemName: string; description: string | null; required: boolean }

/** Admins list what the company asks for when it onboards a client. Nothing is pre-filled. */
export function ChecklistSetup({ onClose }: { onClose: () => void }) {
  const qc = useQueryClient()
  const { data, isError } = useQuery({ queryKey: ["ib-onb-templates"], queryFn: async () => (await apiClient.get(`${BASE}/onboarding-templates`)).data as Template[] })
  const [type, setType] = useState("INDIVIDUAL"), [name, setName] = useState(""), [required, setRequired] = useState(true), [err, setErr] = useState("")
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-onb-templates"] })
  const add = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/onboarding-templates`, { clientType: type, itemName: name, required }),
    onSuccess: () => { setName(""); refresh() }, onError: async e => setErr(await errorText(e, "Could not add the item")),
  })
  const retire = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/onboarding-templates/${id}/retire`),
    onSuccess: refresh, onError: async e => toast.error(await errorText(e, "Could not retire that item")),
  })
  const TYPES = [["INDIVIDUAL", "Individual"], ["COMMERCIAL", "Business"]] as const
  return (
    <Dialog title="Onboarding checklist setup" onClose={onClose} width={600} footer={<Btn onClick={onClose}>Close</Btn>}>
      <div style={{ ...muted, marginBottom: 10 }}>List what your brokerage asks for when it onboards a client. Nothing is filled in for you: the list is yours to decide. New items apply to clients whose onboarding starts after you add them.</div>
      {isError ? <div style={muted}>Could not load the list.</div> : TYPES.map(([code, label]) => (
        <div key={code} style={{ marginBottom: 10 }}>
          <div style={{ fontSize: 13, fontWeight: 700 }}>{label}</div>
          {(data ?? []).filter(t => t.clientType === code).length === 0 ? <div style={muted}>No items yet.</div> : (data ?? []).filter(t => t.clientType === code).map(t => (
            <div key={t.id} style={{ display: "flex", justifyContent: "space-between", padding: "4px 0", fontSize: 13 }}>
              <span>{t.itemName}{!t.required && <span style={muted}> (optional)</span>}</span><Btn small disabled={retire.isPending} onClick={() => retire.mutate(t.id)}>Retire</Btn>
            </div>))}
        </div>))}
      <div style={{ borderTop: "1px solid var(--border, #e5e7eb)", paddingTop: 10 }}>
        <Pick label="For" value={type} onChange={setType} options={TYPES} />
        <Input label="Item" value={name} onChange={setName} />
        <label style={{ display: "flex", gap: 8, fontSize: 13, margin: "8px 0" }}><input type="checkbox" checked={required} onChange={e => setRequired(e.target.checked)} />Required before approval</label>
        <Btn kind="primary" disabled={!name.trim() || add.isPending} onClick={() => { setErr(""); add.mutate() }}>{add.isPending ? "Adding…" : "Add item"}</Btn>
        {err && <ErrorLine text={err} />}
      </div>
    </Dialog>
  )
}
