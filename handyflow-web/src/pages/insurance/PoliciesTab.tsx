// The business's own insurance policies on its assets: find one, add one, correct it, lapse / reinstate / cancel it, and renew it.
import { useEffect, useMemo, useState } from "react"
import { useNavigate, useSearchParams } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, ReasonDialog, SectionTitle, card, day, fail, inp, muted, th, td } from "../projects/tabs/pmKit"
import {
  ASSET_TYPES, FREQUENCIES, LINES, STATUS_LABEL, entityOptions, entityProblem, actionsFor, canCompareRenewal, canProveCover, daysToExpiry, emptyPolicy, labelOf, policyProblem, policyRequest, wasSentForApproval, EXPIRY_WINDOW, type PolicyForm,
} from "./insurance.logic"
import { ContactsPanel, DocumentsPanel, ItemsPanel } from "./policyParts"
import { downloadPdf } from "./pdfDownload"
import { PendingApprovals } from "./ApprovalsTab"
import { EmailPdfButton } from "./EmailPdfButton"
import { ExpiryNote, Input, Pager, Pick, PolicyHistory, RenewDialog, RenewalHistory, Row, StatusPill, isDuplicate, money, pageOf } from "./parts"
import { errorText } from "../../api/projectDocs"

interface Policy {
  id: string; policyNumber: string; insurerName: string; lineOfBusiness: string; assetType: string | null; assetReference: string | null; sumInsured: number | null
  premiumAmount: number; premiumFrequency: string; excessAmount: number | null; brokerOrInsurerContact: string | null; startDate: string; expiryDate: string
  status: string; renewalOfPolicyId: string | null; cancelledDate: string | null; cancelReason: string | null; notes: string | null
  legalEntityId?: string | null; legalEntityName?: string | null
}
const BASE = "/api/v1/insurance/policies"
const STATUSES = ["SCHEDULED", "ACTIVE", "LAPSED", "CANCELLED", "EXPIRED", "RENEWED"]

export default function PoliciesTab() {
  const canWrite = usePermissions(["INSURANCE_POLICY_MANAGE", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const [status, setStatus] = useState(""), [line, setLine] = useState(""), [search, setSearch] = useState(""), [page, setPage] = useState(0), [due, setDue] = useState(false)
  const [open, setOpen] = useState<Policy | null>(null), [editing, setEditing] = useState<Policy | "new" | null>(null)
  // A notification link lands here as ?open=<policy id>: fetch that policy and show it, then drop the parameter when it is closed.
  const [search2, setSearch2] = useSearchParams()
  const openId = search2.get("open")
  const linked = useQuery({ queryKey: ["ins-policy", openId], enabled: !!openId, queryFn: async () => { const r = await apiClient.get(`${BASE}/${openId}`); return ((r.data as any)?.data ?? r.data) as Policy } })
  useEffect(() => { if (linked.data) setOpen(linked.data) }, [linked.data])
  const closeOpen = () => { setOpen(null); if (openId) { const n = new URLSearchParams(search2); n.delete("open"); setSearch2(n, { replace: true }) } }
  const params = due ? { status: "ACTIVE", size: 200 } : { status: status || undefined, lineOfBusiness: line || undefined, search: search.trim() || undefined, page, size: 20 }
  const { data, isLoading, isError } = useQuery({ queryKey: ["ins-policies", params], queryFn: async () => pageOf<Policy>(await apiClient.get(BASE, { params })) })
  const rows = useMemo(() => {
    const all = data?.content ?? []
    return due ? all.filter(p => (daysToExpiry(p.expiryDate) ?? 999) <= EXPIRY_WINDOW).sort((a, b) => a.expiryDate.localeCompare(b.expiryDate)) : all
  }, [data, due])
  const capped = due && (data?.totalElements ?? 0) > (data?.content.length ?? 0)

  return (
    <div>
      <SectionTitle right={canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Add policy</Btn>}>Policies</SectionTitle>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12, alignItems: "center" }}>
        <input aria-label="Search policies" placeholder="Search number, insurer or asset" value={search} disabled={due} onChange={e => { setSearch(e.target.value); setPage(0) }} style={{ ...inp, width: 240 }} />
        <select aria-label="Status" value={status} disabled={due} onChange={e => { setStatus(e.target.value); setPage(0) }} style={{ ...inp, width: 150 }}>
          <option value="">Any status</option>{STATUSES.map(s => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
        </select>
        <select aria-label="Type of cover" value={line} disabled={due} onChange={e => { setLine(e.target.value); setPage(0) }} style={{ ...inp, width: 150 }}>
          <option value="">Any cover</option>{LINES.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
        </select>
        <label style={{ display: "flex", gap: 6, alignItems: "center", fontSize: 13 }}>
          <input type="checkbox" checked={due} onChange={e => { setDue(e.target.checked); setPage(0) }} /> Renewals due in {EXPIRY_WINDOW} days
        </label>
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the policies. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>{due ? "Nothing runs out in the next 60 days." : "No policies match."}</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>Insurer</th><th style={th}>Cover</th><th style={th}>Term</th><th style={{ ...th, textAlign: "right" }}>Premium</th><th style={th}>Status</th></tr></thead>
            <tbody>{rows.map(p => (
              <tr key={p.id} onClick={() => setOpen(p)} style={{ cursor: "pointer" }}>
                <td style={td}><b>{p.policyNumber}</b>{p.assetReference && <div style={muted}>{p.assetReference}</div>}</td>
                <td style={td}>{p.insurerName}</td>
                <td style={td}>{labelOf(LINES, p.lineOfBusiness)}</td>
                <td style={td}>{day(p.startDate)} – {day(p.expiryDate)}<ExpiryNote status={p.status} expiry={p.expiryDate} /></td>
                <td style={{ ...td, textAlign: "right" }}>{money(p.premiumAmount)}<div style={muted}>{labelOf(FREQUENCIES, p.premiumFrequency).toLowerCase()}</div></td>
                <td style={td}><StatusPill status={p.status} /></td>
              </tr>))}</tbody>
          </table>)}
      </div>
      {capped && <div style={{ ...muted, marginTop: 8 }}>Showing the first {data?.content.length} active policies only.</div>}
      {!due && <Pager page={page} pages={data?.totalPages ?? 0} onPage={setPage} />}
      {open && <Detail policy={open} canWrite={canWrite} onClose={closeOpen} onEdit={() => { setEditing(open); setOpen(null) }} onChanged={p => setOpen(p)} />}
      {openId && linked.isError && <div style={{ ...muted, marginTop: 8 }}>That policy could not be found.</div>}
      {editing && <PolicyDialog policy={editing === "new" ? null : editing} onClose={() => setEditing(null)} />}
    </div>
  )
}

function useRefresh() { const qc = useQueryClient(); return () => { qc.invalidateQueries({ queryKey: ["ins-policies"] }); qc.invalidateQueries({ queryKey: ["ins-chain"] }); qc.invalidateQueries({ queryKey: ["ins-events"] }); qc.invalidateQueries({ queryKey: ["ins-policy"] }) } }

function Detail({ policy: p, canWrite, onClose, onEdit, onChanged }: { policy: Policy; canWrite: boolean; onClose: () => void; onEdit: () => void; onChanged: (p: Policy) => void }) {
  const refresh = useRefresh()
  const qc = useQueryClient()
  const [dialog, setDialog] = useState<"cancel" | "renew" | null>(null)
  const actions = canWrite ? actionsFor(p.status, false) : []
  const nav = useNavigate()
  const canClaim = usePermissions(["INSURANCE_CLAIM_MANAGE", "INSURANCE_MANAGE", "INSURANCE_ADMIN"]) && ["ACTIVE", "LAPSED", "EXPIRED", "RENEWED"].includes(p.status)
  const act = useMutation({
    mutationFn: async (path: "lapse" | "reinstate") => (await apiClient.post(`${BASE}/${p.id}/${path}`)).data as Policy,
    onSuccess: (np, path) => { toast.success(path === "lapse" ? "Marked as lapsed" : "Policy reinstated"); refresh(); onChanged(np) },
    onError: e => { void fail(e, "That did not work") },
  })
  return (
    <Dialog title={<>{p.policyNumber} <StatusPill status={p.status} /></>} onClose={onClose} width={760}
      footer={<>
        {actions.includes("edit") && <Btn onClick={onEdit}>Edit</Btn>}
        <Btn onClick={() => void downloadPdf(`${BASE}/${p.id}/pdf/schedule`, "policy-schedule.pdf")}>Schedule PDF</Btn>
        {canProveCover(p.status, p.startDate, p.expiryDate) && <Btn onClick={() => void downloadPdf(`${BASE}/${p.id}/pdf/proof-of-cover`, "proof-of-cover.pdf")}>Proof of cover</Btn>}
        {canCompareRenewal(p.status, p.renewalOfPolicyId) && <Btn onClick={() => void downloadPdf(`${BASE}/${p.id}/pdf/renewal-comparison`, "renewal-comparison.pdf")}>Compare with renewal</Btn>}
        <EmailPdfButton base={`${BASE}/${p.id}/pdf`} docs={[
          { path: "/schedule/email", label: "Policy schedule" },
          ...(canProveCover(p.status, p.startDate, p.expiryDate) ? [{ path: "/proof-of-cover/email", label: "Proof of cover" }] : []),
          ...(canCompareRenewal(p.status, p.renewalOfPolicyId) ? [{ path: "/renewal-comparison/email", label: "Renewal comparison" }] : []),
        ]} />
        {canClaim && <Btn onClick={() => nav(`/insurance/claims?new=${p.id}`)}>Report a claim</Btn>}
        {actions.includes("lapse") && <Btn disabled={act.isPending} onClick={() => act.mutate("lapse")}>Mark lapsed</Btn>}
        {actions.includes("reinstate") && <Btn disabled={act.isPending} onClick={() => act.mutate("reinstate")}>Reinstate</Btn>}
        {actions.includes("renew") && <Btn kind="primary" onClick={() => setDialog("renew")}>Renew</Btn>}
        {actions.includes("cancel") && <Btn kind="danger" onClick={() => setDialog("cancel")}>Cancel policy</Btn>}
      </>}>
      <PendingApprovals policyId={p.id} />
      <Row k="Insurer">{p.insurerName}</Row>
      <Row k="Cover">{labelOf(LINES, p.lineOfBusiness)}</Row>
      {p.legalEntityName && <Row k="Entity">{p.legalEntityName}</Row>}
      <Row k="Asset">{[p.assetType && labelOf(ASSET_TYPES, p.assetType), p.assetReference].filter(Boolean).join(" · ")}</Row>
      <Row k="Term">{day(p.startDate)} – {day(p.expiryDate)}<ExpiryNote status={p.status} expiry={p.expiryDate} /></Row>
      <Row k="Premium">{money(p.premiumAmount)} {labelOf(FREQUENCIES, p.premiumFrequency).toLowerCase()}</Row>
      <Row k="Sum insured">{p.sumInsured != null ? money(p.sumInsured) : ""}</Row>
      <Row k="Excess">{p.excessAmount != null ? money(p.excessAmount) : ""}</Row>
      <Row k="Broker / contact">{p.brokerOrInsurerContact ?? ""}</Row>
      {p.status === "CANCELLED" && <Row k="Cancelled">{day(p.cancelledDate)}{p.cancelReason ? ` — ${p.cancelReason}` : ""}</Row>}
      {p.notes && <Row k="Notes">{p.notes}</Row>}
      <ItemsPanel policyId={p.id} policySum={p.sumInsured} canWrite={canWrite} open={["SCHEDULED", "ACTIVE", "LAPSED"].includes(p.status)} />
      <ContactsPanel policyId={p.id} canWrite={canWrite} open={["SCHEDULED", "ACTIVE", "LAPSED"].includes(p.status)} />
      <DocumentsPanel policyId={p.id} canWrite={canWrite} />
      <div style={{ fontSize: 13, fontWeight: 700, margin: "16px 0 6px" }}>Renewal history</div>
      <RenewalHistory url={`${BASE}/${p.id}/renewal-chain`} currentId={p.id} />
      <div style={{ fontSize: 13, fontWeight: 700, margin: "16px 0 6px" }}>History</div>
      <PolicyHistory url={`${BASE}/${p.id}/events`} />
      {dialog === "cancel" && (
        <ReasonDialog title={`Cancel ${p.policyNumber}`} confirm="Cancel policy" danger required={false} label="Reason" intro="Cover ends today. A cancelled policy cannot be edited or renewed. If your business asks for a second person, this sends a request instead and a reason is needed."
          onSubmit={async reason => {
            const r = await apiClient.post(`${BASE}/${p.id}/cancel`, { reason: reason || null })
            if (wasSentForApproval(r)) toast.success("Sent for approval. The policy stays as it is until a second person approves.")
            else toast.success("Policy cancelled")
            refresh(); qc.invalidateQueries({ queryKey: ["ins-approvals"] }); if (!wasSentForApproval(r)) onChanged(r.data as Policy)
          }} onClose={() => setDialog(null)} />)}
      {dialog === "renew" && (
        <RenewDialog policy={p} onClose={() => setDialog(null)}
          onSubmit={async req => { const r = await apiClient.post(`${BASE}/${p.id}/renew`, req); toast.success("Policy renewed"); refresh(); onChanged(r.data as Policy) }} />)}
    </Dialog>
  )
}

function PolicyDialog({ policy, onClose }: { policy: Policy | null; onClose: () => void }) {
  const creating = !policy
  const refresh = useRefresh()
  const qc = useQueryClient()
  const [f, setF] = useState<PolicyForm>(() => policy ? {
    policyNumber: policy.policyNumber, insurerName: policy.insurerName, lineOfBusiness: policy.lineOfBusiness, assetType: policy.assetType ?? "", assetReference: policy.assetReference ?? "",
    sumInsured: policy.sumInsured != null ? String(policy.sumInsured) : "", premiumAmount: String(policy.premiumAmount), premiumFrequency: policy.premiumFrequency,
    excessAmount: policy.excessAmount != null ? String(policy.excessAmount) : "", brokerOrInsurerContact: policy.brokerOrInsurerContact ?? "", startDate: policy.startDate, expiryDate: policy.expiryDate, notes: policy.notes ?? "",
  } : emptyPolicy())
  const [err, setErr] = useState(""), [dup, setDup] = useState(false)
  const [entityId, setEntityId] = useState(policy?.legalEntityId ?? "")
  const entityList = useQuery<{ id: string; name: string }[]>({ queryKey: ["ins-entities"], queryFn: async () => { const d = ((await apiClient.get(`${BASE}/entities`)).data as any)?.data; return Array.isArray(d) ? d : [] } })
  const entityChoices = entityOptions(entityList.data)
  const set = (k: keyof PolicyForm) => (v: string) => setF(s => ({ ...s, [k]: v }))
  const problem = policyProblem(f, creating) ?? entityProblem(entityId, entityChoices, entityList.data !== undefined && entityList.data.length > 0 && !!policy?.legalEntityId)
  const save = useMutation({
    mutationFn: async () => {
      if (creating) return apiClient.post(BASE, { ...policyRequest(f, true), ...(dup ? { allowDuplicate: true } : {}), ...(entityId ? { legalEntityId: entityId } : {}) })
      const r = await apiClient.put(`${BASE}/${policy!.id}`, policyRequest(f, false))
      if (entityChoices.length > 0 && entityId !== (policy!.legalEntityId ?? "")) await apiClient.put(`${BASE}/${policy!.id}/entity`, { legalEntityId: entityId || null })
      return r
    },
    onSuccess: r => { toast.success(!creating && wasSentForApproval(r) ? "Saved. The lower sum insured is waiting for approval; everything else was changed." : creating ? "Policy added" : "Policy saved"); refresh(); qc.invalidateQueries({ queryKey: ["ins-approvals"] }); onClose() },
    onError: async e => { setErr(await errorText(e, "Could not save the policy")); setDup(isDuplicate(e)) },
  })
  return (
    <Dialog title={creating ? "Add a policy" : `Edit ${policy!.policyNumber}`} onClose={onClose} width={620}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : dup ? "Save anyway" : "Save"}</Btn></>}>
      <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0 12px" }}>
        {creating ? <Input label="Policy number" value={f.policyNumber} onChange={set("policyNumber")} autoFocus maxLength={100} /> : <Row k="Policy number">{f.policyNumber}</Row>}
        <Input label="Insurer" value={f.insurerName} onChange={set("insurerName")} maxLength={200} />
        {creating ? <Pick label="Type of cover" value={f.lineOfBusiness} onChange={set("lineOfBusiness")} options={LINES} /> : <Row k="Cover">{labelOf(LINES, f.lineOfBusiness)}</Row>}
        {entityChoices.length > 0 && <Pick label="Entity" value={entityId} onChange={setEntityId} options={entityChoices} blank="Not set" />}
        <Pick label="Asset type" value={f.assetType} onChange={set("assetType")} options={ASSET_TYPES} blank="Not specified" />
        <Input label="Asset (registration, address…)" value={f.assetReference} onChange={set("assetReference")} />
        <Input label="Broker / insurer contact" value={f.brokerOrInsurerContact} onChange={set("brokerOrInsurerContact")} />
        <Input label="Premium (R)" type="number" min="0" step="0.01" value={f.premiumAmount} onChange={set("premiumAmount")} />
        <Pick label="Paid" value={f.premiumFrequency} onChange={set("premiumFrequency")} options={FREQUENCIES} />
        <Input label="Sum insured (R)" type="number" min="0" step="0.01" value={f.sumInsured} onChange={set("sumInsured")} />
        <Input label="Excess (R)" type="number" min="0" step="0.01" value={f.excessAmount} onChange={set("excessAmount")} />
        <Input label="Starts" type="date" value={f.startDate} onChange={set("startDate")} />
        <Input label="Ends" type="date" value={f.expiryDate} onChange={set("expiryDate")} />
      </div>
      <Input label="Notes" value={f.notes} onChange={set("notes")} />
      {problem && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
