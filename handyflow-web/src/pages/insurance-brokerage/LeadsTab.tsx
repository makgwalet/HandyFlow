// Possible clients and where each stands. Winning a lead creates a client from its name and contact details only: no policy, no invoice.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick, money } from "../insurance/parts"
import { BASE } from "./lookups"
import { LEAD_STATUS, LEAD_TYPES, STATUS_TONE, emptyLead, leadProblem, leadRequest, lostProblem, pipelineLine, statusLabel, type LeadForm } from "./leads.logic"

interface Lead {
  id: string; name: string; leadType: string; contactName: string | null; email: string | null; phone: string | null; source: string | null; interest: string | null
  expectedPremium: number | null; notes: string | null; status: string; lostReason: string | null; stageId: string | null; stageName: string | null
}
interface Label { id: string; kind: string; name: string }

export default function LeadsTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [status, setStatus] = useState("OPEN"), [editing, setEditing] = useState<Lead | "new" | null>(null), [losing, setLosing] = useState<Lead | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-leads", status], queryFn: async () => (await apiClient.get(`${BASE}/leads`, { params: status ? { status } : {} })).data as Lead[] })
  const labels = useQuery({ queryKey: ["ib-labels"], queryFn: async () => (await apiClient.get(`${BASE}/client-labels`)).data as Label[] })
  const stages = (labels.data ?? []).filter(l => l.kind === "LEAD_STAGE")
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ib-leads"] }); qc.invalidateQueries({ queryKey: ["ib-clients"] }); qc.invalidateQueries({ queryKey: ["ib-clients-all"] }) }
  const onError = async (e: unknown) => toast.error(await errorText(e, "That did not work"))
  const stage = useMutation({ mutationFn: (v: { id: string; labelId: string | null }) => apiClient.put(`${BASE}/leads/${v.id}/stage`, { labelId: v.labelId }), onSuccess: refresh, onError })
  const won = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/leads/${id}/won`), onSuccess: () => { toast.success("Lead won. A client was created from it."); refresh() }, onError })
  const rows = data ?? []
  return (
    <div>
      <SectionTitle right={<>
        <select aria-label="Show" value={status} onChange={e => setStatus(e.target.value)}>
          <option value="">All</option>
          {LEAD_STATUS.map(([c, l]) => <option key={c} value={c}>{l}</option>)}
        </select>{" "}
        {canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Add lead</Btn>}
      </>}>Leads</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>{isLoading || isError ? "" : pipelineLine(rows)} Winning a lead creates a client from its name and contact details only. No policy or invoice is created.</div>
      {stages.length === 0 && canWrite && <div style={{ ...muted, marginBottom: 8 }}>No pipeline stages are set up. An admin can add "Lead stage" names under "Stages and segments" on the Clients tab.</div>}
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the leads. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No leads to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Lead</th><th style={th}>Contact</th><th style={th}>Interested in</th><th style={{ ...th, textAlign: "right" }}>Expected premium</th><th style={th}>Stage</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(l => (
              <tr key={l.id}>
                <td style={td}>{l.name}<div style={muted}>{LEAD_TYPES.find(([c]) => c === l.leadType)?.[1]}{l.source ? ` · ${l.source}` : ""}</div></td>
                <td style={td}>{l.contactName}<div style={muted}>{[l.email, l.phone].filter(Boolean).join(" · ")}</div></td>
                <td style={td}>{l.interest}</td>
                <td style={{ ...td, textAlign: "right" }}>{l.expectedPremium == null ? "" : money(l.expectedPremium)}</td>
                <td style={td}>{canWrite && l.status === "OPEN" && stages.length > 0 ? (
                  <select aria-label={`Stage for ${l.name}`} value={l.stageId ?? ""} disabled={stage.isPending} onChange={e => stage.mutate({ id: l.id, labelId: e.target.value || null })}>
                    <option value="">No stage</option>
                    {l.stageId && !stages.some(s => s.id === l.stageId) && <option value={l.stageId}>{l.stageName}</option>}
                    {stages.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
                  </select>) : (l.stageName ?? "")}</td>
                <td style={td}><Pill tone={STATUS_TONE[l.status] ?? "info"}>{statusLabel(l.status)}</Pill>{l.lostReason && <div style={muted}>{l.lostReason}</div>}</td>
                <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && l.status === "OPEN" && <>
                  <Btn small onClick={() => setEditing(l)}>Edit</Btn>{" "}
                  <Btn small disabled={won.isPending} onClick={() => { if (window.confirm(`Mark ${l.name} as won and create a client?`)) won.mutate(l.id) }}>Won</Btn>{" "}
                  <Btn small onClick={() => setLosing(l)}>Lost</Btn></>}</td>
              </tr>))}</tbody></table>)}
      </div>
      {editing && <LeadDialog lead={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={refresh} />}
      {losing && <LostDialog lead={losing} onClose={() => setLosing(null)} onSaved={refresh} />}
    </div>
  )
}

function LeadDialog({ lead, onClose, onSaved }: { lead: Lead | null; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<LeadForm>(lead ? {
    name: lead.name, leadType: lead.leadType, contactName: lead.contactName ?? "", email: lead.email ?? "", phone: lead.phone ?? "", source: lead.source ?? "",
    interest: lead.interest ?? "", expectedPremium: lead.expectedPremium == null ? "" : String(lead.expectedPremium), notes: lead.notes ?? "",
  } : emptyLead)
  const [err, setErr] = useState("")
  const set = (k: keyof LeadForm) => (v: string) => setF({ ...f, [k]: v })
  const save = useMutation({
    mutationFn: () => lead ? apiClient.put(`${BASE}/leads/${lead.id}`, leadRequest(f)) : apiClient.post(`${BASE}/leads`, leadRequest(f)),
    onSuccess: () => { toast.success("Lead saved"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save the lead")),
  })
  const problem = leadProblem(f)
  return (
    <Dialog title={lead ? "Edit lead" : "Add a lead"} onClose={onClose} width={560}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label="Name" value={f.name} onChange={set("name")} autoFocus />
      <Pick label="Type" value={f.leadType} onChange={set("leadType")} options={LEAD_TYPES} />
      <Input label="Contact person" value={f.contactName} onChange={set("contactName")} />
      <Input label="Email" value={f.email} onChange={set("email")} />
      <Input label="Phone" value={f.phone} onChange={set("phone")} />
      <Input label="Where did it come from?" value={f.source} onChange={set("source")} />
      <Input label="Interested in" value={f.interest} onChange={set("interest")} />
      <Input label="Expected premium (optional)" type="number" value={f.expectedPremium} onChange={set("expectedPremium")} />
      <Input label="Notes" value={f.notes} onChange={set("notes")} />
      <div style={muted}>Do not record identity numbers here.</div>
      {f.name && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function LostDialog({ lead, onClose, onSaved }: { lead: Lead; onClose: () => void; onSaved: () => void }) {
  const [reason, setReason] = useState(""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/leads/${lead.id}/lost`, { reason }),
    onSuccess: () => { toast.success("Lead marked lost"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save")),
  })
  const problem = lostProblem(reason)
  return (
    <Dialog title={`Lost: ${lead.name}`} onClose={onClose} width={440}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Mark lost"}</Btn></>}>
      <Input label="Why was it lost?" value={reason} onChange={setReason} autoFocus />
      <div style={muted}>A closed lead cannot be changed. To pursue it again, add a new lead.</div>
      {reason && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
