// The people and businesses this brokerage places cover for. Opening one shows their policies and what they owe in commission.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, fail, muted, th, td } from "../projects/tabs/pmKit"
import { ASSET_TYPES, clientProblem, clientRequest, emptyClient, labelOf, type ClientForm } from "../insurance/insurance.logic"
import { ExpiryNote, Input, Pager, Pick, Row, StatusPill, money } from "../insurance/parts"
import { BASE, pageOf, useLookups, type BClient } from "./lookups"
import { adviserLabel, type Person } from "./adviser.logic"
import { LINES } from "./quotes.logic"
import { GroupsPanel, PeoplePanel } from "./ClientRelations"
import { ChecklistSetup, OnboardingPanel } from "./OnboardingPanel"
import { ClientProfilePanel, LabelSetup } from "./ClientProfilePanel"
import { ClientLinkPanel } from "./ClientLinkPanel"
import { BranchPanel } from "./BranchPanel"
import HistoryDialog from "./HistoryDialog"

const TYPES = [["COMMERCIAL", "Business"], ["INDIVIDUAL", "Individual"]] as const

export default function ClientsTab() {
  const qc = useQueryClient()
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const people = useQuery({ queryKey: ["ib-people"], enabled: isAdmin, retry: false, queryFn: async (): Promise<Person[]> => {
    const rows = (await apiClient.get("/api/v1/identity/users")).data as { id: string; firstName?: string; lastName?: string; email?: string }[]
    return (Array.isArray(rows) ? rows : []).map(u => ({ id: u.id, name: `${u.firstName ?? ""} ${u.lastName ?? ""}`.trim() + (u.email ? ` · ${u.email}` : "") }))
  } })
  const [adviserFor, setAdviserFor] = useState<BClient | null>(null), [setup, setSetup] = useState(false), [labelSetup, setLabelSetup] = useState(false), [branchSetup, setBranchSetup] = useState(false)
  const [page, setPage] = useState(0), [editing, setEditing] = useState<BClient | "new" | null>(null), [open, setOpen] = useState<BClient | null>(null), [historyFor, setHistoryFor] = useState<BClient | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-clients", page], queryFn: async () => pageOf<BClient>(await apiClient.get(`${BASE}/clients`, { params: { page, size: 24 } })) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ib-clients"] }); qc.invalidateQueries({ queryKey: ["ib-clients-all"] }) }
  const toggle = useMutation({
    mutationFn: (c: BClient) => apiClient.post(`${BASE}/clients/${c.id}/${c.active ? "deactivate" : "reactivate"}`),
    onSuccess: refresh, onError: e => { void fail(e, "That did not work") },
  })
  const rows = data?.content ?? []
  return (
    <div>
      <SectionTitle right={<>{isAdmin && <><Btn onClick={() => setLabelSetup(true)}>Stages and segments</Btn>{" "}<Btn onClick={() => setBranchSetup(true)}>Branches</Btn>{" "}<Btn onClick={() => setSetup(true)}>Onboarding checklist</Btn></>}{" "}{canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Add client</Btn>}</>}>Clients</SectionTitle>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the clients. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No clients yet.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Client</th><th style={th}>Contact</th><th style={{ ...th, textAlign: "right" }}>Usual commission</th><th style={th}>Adviser</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(c => (
              <tr key={c.id} onClick={() => setOpen(c)} style={{ cursor: "pointer", opacity: c.active ? 1 : 0.6 }}>
                <td style={td}><b>{c.clientName}</b><div style={muted}>{labelOf(TYPES, c.clientType)}{c.registrationOrIdNumber ? ` · ${c.registrationOrIdNumber}` : ""}</div></td>
                <td style={td}>{c.contactName ?? "—"}<div style={muted}>{[c.contactEmail, c.contactPhone].filter(Boolean).join(" · ")}</div></td>
                <td style={{ ...td, textAlign: "right" }}>{c.defaultCommissionRatePct != null ? `${c.defaultCommissionRatePct}%` : "—"}</td>
                <td style={td}>{adviserLabel(c.adviserUserId, people.data ?? [])}</td>
                <td style={td}><Pill tone={c.active ? "success" : "neutral"}>{c.active ? "Active" : "Inactive"}</Pill></td>
                <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }} onClick={e => e.stopPropagation()}>{canWrite && <>
                  <Btn small onClick={() => setEditing(c)}>Edit</Btn>{" "}
                  <Btn small onClick={() => setHistoryFor(c)}>History</Btn>{" "}
                  {isAdmin && <><Btn small onClick={() => setAdviserFor(c)}>Adviser</Btn>{" "}</>}
                  <Btn small disabled={toggle.isPending} onClick={() => toggle.mutate(c)}>{c.active ? "Deactivate" : "Reactivate"}</Btn></>}</td>
              </tr>))}</tbody>
          </table>)}
      </div>
      <Pager page={page} pages={data?.totalPages ?? 0} onPage={setPage} />
      {historyFor && <HistoryDialog entityType="CLIENT" entityId={historyFor.id} onClose={() => setHistoryFor(null)} />}
      {adviserFor && <AdviserDialog client={adviserFor} people={people.data ?? []} loadFailed={people.isError} onClose={() => setAdviserFor(null)} onSaved={refresh} />}
      {labelSetup && <LabelSetup onClose={() => setLabelSetup(false)} />}
      {branchSetup && <BranchPanel people={people.data ?? []} loadFailed={people.isError} onClose={() => setBranchSetup(false)} />}
      {setup && <ChecklistSetup onClose={() => setSetup(false)} />}
      {open && <ClientDetail client={open} onClose={() => setOpen(null)} />}
      {editing && <ClientDialog client={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={refresh} />}
    </div>
  )
}

interface P { id: string; policyNumber: string | null; quoteReference: string | null; insurerId: string; lineOfBusiness: string; assetType: string | null; assetReference: string | null; startDate: string | null; expiryDate: string | null; premiumAmount: number | null; status: string }
interface Inv { id: string; invoiceNumber: string; invoiceDate: string; dueDate: string | null; total: number; balance: number; status: string }

function ClientDetail({ client: c, onClose }: { client: BClient; onClose: () => void }) {
  const { insurerName } = useLookups()
  const policies = useQuery({ queryKey: ["ib-client-policies", c.id], queryFn: async () => pageOf<P>(await apiClient.get(`${BASE}/policies/clients/${c.id}`, { params: { size: 50 } })) })
  const invoices = useQuery({ queryKey: ["ib-client-invoices", c.id], queryFn: async () => pageOf<Inv>(await apiClient.get(`${BASE}/clients/${c.id}/commission-invoices`, { params: { size: 50 } })) })
  return (
    <Dialog title={c.clientName} onClose={onClose} width={720}>
      <Row k="Type">{labelOf(TYPES, c.clientType)}</Row>
      <Row k="Registration / ID">{c.registrationOrIdNumber ?? ""}</Row>
      <Row k="Contact">{[c.contactName, c.contactEmail, c.contactPhone].filter(Boolean).join(" · ")}</Row>
      <Row k="Address">{c.address ?? ""}</Row>
      {c.notes && <Row k="Notes">{c.notes}</Row>}
      <ClientProfilePanel clientId={c.id} />
      <OnboardingPanel clientId={c.id} />
      <ClientLinkPanel clientId={c.id} />
      <PeoplePanel clientId={c.id} />
      <GroupsPanel clientId={c.id} clientName={c.clientName} />
      <div style={{ fontSize: 13, fontWeight: 700, margin: "16px 0 6px" }}>Policies</div>
      {policies.isError ? <div style={muted}>Could not load the policies.</div> : (policies.data?.content ?? []).length === 0 ? <div style={muted}>{policies.isLoading ? "Loading…" : "No policies yet."}</div> : (
        <div style={{ overflowX: "auto" }}><table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Policy</th><th style={th}>Insurer</th><th style={th}>Term</th><th style={th}>Status</th></tr></thead>
          <tbody>{policies.data!.content.map(p => (
            <tr key={p.id}>
              <td style={td}><b>{p.policyNumber ?? p.quoteReference ?? "Quote"}</b><div style={muted}>{labelOf(LINES, p.lineOfBusiness)}{p.assetReference ? ` · ${p.assetReference}` : p.assetType ? ` · ${labelOf(ASSET_TYPES, p.assetType)}` : ""}</div></td>
              <td style={td}>{insurerName(p.insurerId)}</td>
              <td style={td}>{p.startDate ? `${day(p.startDate)} – ${day(p.expiryDate)}` : "Dates not set"}<ExpiryNote status={p.status} expiry={p.expiryDate} /></td>
              <td style={td}><StatusPill status={p.status} /></td>
            </tr>))}</tbody></table></div>)}
      <div style={{ fontSize: 13, fontWeight: 700, margin: "16px 0 6px" }}>Commission invoices</div>
      {invoices.isError ? <div style={muted}>Could not load the invoices.</div> : (invoices.data?.content ?? []).length === 0 ? <div style={muted}>{invoices.isLoading ? "Loading…" : "None yet. An invoice is raised when a policy is activated or renewed."}</div> : (
        <div style={{ overflowX: "auto" }}><table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Invoice</th><th style={th}>Date</th><th style={{ ...th, textAlign: "right" }}>Total</th><th style={{ ...th, textAlign: "right" }}>Balance</th></tr></thead>
          <tbody>{invoices.data!.content.map(i => (
            <tr key={i.id}><td style={td}>{i.invoiceNumber}</td><td style={td}>{day(i.invoiceDate)}</td><td style={{ ...td, textAlign: "right" }}>{money(i.total)}</td><td style={{ ...td, textAlign: "right" }}>{money(i.balance)}</td></tr>))}</tbody></table></div>)}
    </Dialog>
  )
}

function AdviserDialog({ client, people, loadFailed, onClose, onSaved }: { client: BClient; people: Person[]; loadFailed: boolean; onClose: () => void; onSaved: () => void }) {
  const [who, setWho] = useState(client.adviserUserId ?? ""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/clients/${client.id}/adviser`, { adviserUserId: who || null }),
    onSuccess: () => { toast.success("Adviser saved"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save the adviser")),
  })
  return (
    <Dialog title={`Adviser for ${client.clientName}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={loadFailed || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {loadFailed ? <div style={muted}>Could not load the people in your company. You may not have permission to see them.</div>
        : <Pick label="Looks after this client" value={who} onChange={setWho} blank="No adviser" options={people.map(p => [p.id, p.name] as const)} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function ClientDialog({ client, onClose, onSaved }: { client: BClient | null; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<ClientForm>(() => client ? {
    clientName: client.clientName, clientType: client.clientType, registrationOrIdNumber: client.registrationOrIdNumber ?? "", contactName: client.contactName ?? "", contactEmail: client.contactEmail ?? "",
    contactPhone: client.contactPhone ?? "", address: client.address ?? "", defaultCommissionRatePct: client.defaultCommissionRatePct != null ? String(client.defaultCommissionRatePct) : "", notes: client.notes ?? "",
  } : emptyClient())
  const [err, setErr] = useState("")
  const set = (k: keyof ClientForm) => (v: string) => setF(s => ({ ...s, [k]: v }))
  const problem = clientProblem(f)
  const save = useMutation({
    mutationFn: () => client ? apiClient.put(`${BASE}/clients/${client.id}`, clientRequest(f)) : apiClient.post(`${BASE}/clients`, clientRequest(f)),
    onSuccess: () => { toast.success(client ? "Client saved" : "Client added"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save the client")),
  })
  return (
    <Dialog title={client ? `Edit ${client.clientName}` : "Add a client"} onClose={onClose} width={600}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0 12px" }}>
        <Input label="Name" value={f.clientName} onChange={set("clientName")} autoFocus maxLength={255} />
        <Pick label="Type" value={f.clientType} onChange={set("clientType")} options={TYPES} />
        <Input label="Registration / ID number" value={f.registrationOrIdNumber} onChange={set("registrationOrIdNumber")} />
        <Input label="Usual commission (%)" type="number" min="0" max="100" step="0.01" value={f.defaultCommissionRatePct} onChange={set("defaultCommissionRatePct")} hint="Filled into new quotes for this client" />
        <Input label="Contact person" value={f.contactName} onChange={set("contactName")} />
        <Input label="Contact email" type="email" value={f.contactEmail} onChange={set("contactEmail")} />
        <Input label="Contact phone" value={f.contactPhone} onChange={set("contactPhone")} />
        <Input label="Address" value={f.address} onChange={set("address")} />
      </div>
      <Input label="Notes" value={f.notes} onChange={set("notes")} />
      {problem && f.clientName.trim() && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
