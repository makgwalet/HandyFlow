// Claims: report an incident, follow it through the insurer's stages, keep the evidence and record what was paid.
import { useEffect, useMemo, useState } from "react"
import { useSearchParams } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, ReasonDialog, SectionTitle, card, day, fail, inp, muted, th, td, when } from "../projects/tabs/pmKit"
import {
  ATTENTION_TEXT, CLAIM_DOC_TYPES, CLAIM_STAGES, CLAIM_STATUS_LABEL, CLAIM_TYPES, claimProblem, claimRequest, claimStage, claimTone, emptyClaim, emptyStep, isClaimOpen,
  labelOf, netSettlement, stepFields, stepProblem, stepRequest,
} from "./insurance.logic"
import type { ClaimForm, StepForm } from "./insurance.logic"
import { Input, Pick, money, pageOf } from "./parts"
import { DocumentsPanel } from "./policyParts"
import { downloadPdf } from "./pdfDownload"
import { EmailPdfButton } from "./EmailPdfButton"

interface Summary { id: string; claimNumber: string; status: string; incidentType: string; incidentDate: string; policyId: string; policyNumber: string; insurerName: string; insurerReference: string | null; estimatedLoss: number | null; submittedAmount: number | null; reserve: number; attention: string; assetNames: string | null }
interface ClaimAsset { id: string; assetSource: string | null; assetId: string | null; assetName: string; description: string | null }
interface Claim {
  id: string; claimNumber: string; status: string; nextStatuses: string[]; incidentType: string; incidentDate: string; incidentTime: string | null; location: string | null; description: string; reporterName: string | null
  estimatedLoss: number | null; notifyBy: string | null; nextActionOn: string | null; nextActionNote: string | null; attention: string; policyId: string; policyNumber: string; insurerName: string; lineOfBusiness: string
  policyStart: string; policyExpiry: string; incidentOutsideTerm: boolean; policyExcess: number | null; insurerReference: string | null; submittedOn: string | null; submittedAmount: number | null
  assessorName: string | null; assessorContact: string | null; decisionOn: string | null; decisionReason: string | null; approvedAmount: number | null; excessAmount: number | null; settlementAmount: number | null
  settledOn: string | null; repairCost: number | null; recoveryAmount: number | null; closedOn: string | null; closureNotes: string | null; reserve: number; detailsEditable: boolean; assets: ClaimAsset[]
}
interface Ev { id: string; eventType: string; fromStatus: string | null; toStatus: string | null; summary: string | null; actorName: string | null; createdAt: string }
interface PolicyLite { id: string; policyNumber: string; insurerName: string; lineOfBusiness: string; status: string }
interface Totals { openClaims: number; openReserve: number; needAttention: number }

const BASE = "/api/v1/insurance/claims"
const FILTERS = [["open", "Open"], ["closed", "Closed"], ["", "All"]] as const
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T
const useRefreshClaims = () => { const qc = useQueryClient(); return () => { for (const k of ["ins-claims", "ins-claim", "ins-claim-events", "ins-claim-totals"]) qc.invalidateQueries({ queryKey: [k] }) } }

const STEP_LABEL: Record<keyof StepForm, string> = {
  insurerReference: "Insurer's claim reference", submittedOn: "Date submitted", submittedAmount: "Amount claimed", assessorName: "Assessor", assessorContact: "Assessor's contact",
  decisionOn: "Decision date", approvedAmount: "Amount approved", excessAmount: "Excess to deduct", settlementAmount: "Amount the insurer pays", settledOn: "Date paid",
  repairCost: "Actual repair cost", recoveryAmount: "Recovered from others", reason: "Reason", note: "Note",
}
const AMOUNT_FIELDS: (keyof StepForm)[] = ["submittedAmount", "approvedAmount", "excessAmount", "settlementAmount", "repairCost", "recoveryAmount"]
const DATE_FIELDS: (keyof StepForm)[] = ["submittedOn", "decisionOn", "settledOn"]

export default function ClaimsTab() {
  const canWrite = usePermissions(["INSURANCE_CLAIM_MANAGE", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const [params, setParams] = useSearchParams()
  const [filter, setFilter] = useState<string>("open")
  const [search, setSearch] = useState("")
  const [openId, setOpenId] = useState<string | null>(params.get("open"))
  const [reporting, setReporting] = useState<string | null>(params.get("new"))
  useEffect(() => { if (params.get("new") || params.get("open")) { const p = new URLSearchParams(params); p.delete("new"); p.delete("open"); setParams(p, { replace: true }) } }, []) // eslint-disable-line react-hooks/exhaustive-deps
  const { data = [], isLoading, isError } = useQuery<Summary[]>({
    queryKey: ["ins-claims", filter, search],
    queryFn: async () => { const r = await apiClient.get(BASE, { params: { status: filter || undefined, search: search.trim() || undefined } }); return unwrap<Summary[]>(r) ?? [] },
  })
  const totals = useQuery<Totals>({ queryKey: ["ins-claim-totals"], queryFn: async () => unwrap<Totals>(await apiClient.get(`${BASE}/totals`)) })
  return (
    <div>
      <SectionTitle right={canWrite ? <Btn kind="primary" onClick={() => setReporting("")}>Report a claim</Btn> : undefined}>Claims</SectionTitle>
      {totals.data && (
        <div style={{ ...muted, marginBottom: 10 }}>
          {totals.data.openClaims} open · {money(totals.data.openReserve)} still expected from insurers{totals.data.needAttention > 0 && <> · <b style={{ color: "var(--hf-danger-text)" }}>{totals.data.needAttention} need attention</b></>}
        </div>)}
      <div style={{ display: "flex", gap: 8, marginBottom: 12, flexWrap: "wrap", alignItems: "center" }}>
        {FILTERS.map(([id, label]) => <Btn key={label} small kind={filter === id ? "primary" : "secondary"} onClick={() => setFilter(id)}>{label}</Btn>)}
        <input placeholder="Search claim, policy or reference" value={search} onChange={e => setSearch(e.target.value)} style={{ ...inp, maxWidth: 280 }} aria-label="Search claims" />
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isLoading ? <Empty>Loading…</Empty> : isError ? <Empty>Could not load claims. Please try again.</Empty> : data.length === 0 ? <Empty>{filter === "open" ? "No open claims." : "No claims found."}</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Claim</th><th style={th}>Policy</th><th style={th}>Incident</th><th style={th}>Status</th><th style={{ ...th, textAlign: "right" }}>Claimed</th><th style={{ ...th, textAlign: "right" }}>Expected</th></tr></thead>
            <tbody>{data.map(c => (
              <tr key={c.id} onClick={() => setOpenId(c.id)} style={{ cursor: "pointer" }}>
                <td style={td}><b>{c.claimNumber}</b>{c.insurerReference && <div style={muted}>Insurer ref {c.insurerReference}</div>}</td>
                <td style={td}>{c.policyNumber}<div style={muted}>{c.insurerName}</div></td>
                <td style={td}>{labelOf(CLAIM_TYPES, c.incidentType)} · {day(c.incidentDate)}{c.assetNames && <div style={muted}>{c.assetNames}</div>}</td>
                <td style={td}><Pill tone={claimTone(c.status)}>{CLAIM_STATUS_LABEL[c.status] ?? c.status}</Pill>{ATTENTION_TEXT[c.attention] && <div style={{ marginTop: 3 }}><Pill tone={ATTENTION_TEXT[c.attention].tone}>{ATTENTION_TEXT[c.attention].text}</Pill></div>}</td>
                <td style={{ ...td, textAlign: "right" }}>{money(c.submittedAmount ?? c.estimatedLoss)}</td>
                <td style={{ ...td, textAlign: "right" }}>{isClaimOpen(c.status) ? money(c.reserve) : "—"}</td>
              </tr>))}</tbody>
          </table>)}
      </div>
      {reporting !== null && <ReportDialog policyId={reporting} onClose={() => setReporting(null)} onDone={id => { setReporting(null); setOpenId(id) }} />}
      {openId && <ClaimDialog id={openId} canWrite={canWrite} onClose={() => setOpenId(null)} />}
    </div>
  )
}

function ReportDialog({ policyId, onClose, onDone }: { policyId: string; onClose: () => void; onDone: (id: string) => void }) {
  const refresh = useRefreshClaims()
  const [f, setF] = useState<ClaimForm>(emptyClaim(policyId))
  const [assets, setAssets] = useState("")
  const [err, setErr] = useState("")
  const set = (k: keyof ClaimForm) => (v: string) => setF(s => ({ ...s, [k]: v }))
  const pol = useQuery<PolicyLite[]>({ queryKey: ["ins-policies-pick"], queryFn: async () => pageOf<PolicyLite>(await apiClient.get("/api/v1/insurance/policies", { params: { size: 200 } })).content ?? [] })
  const options = useMemo(() => (pol.data ?? []).filter(p => ["ACTIVE", "LAPSED", "EXPIRED", "RENEWED"].includes(p.status) || p.id === policyId).map(p => [p.id, `${p.policyNumber} · ${p.insurerName}`] as const), [pol.data, policyId])
  const save = useMutation({
    mutationFn: async (draft: boolean) => {
      const names = assets.split("\n").map(s => s.trim()).filter(Boolean).map(assetName => ({ assetSource: null, assetId: null, assetName }))
      return unwrap<{ id: string }>(await apiClient.post(BASE, claimRequest(f, draft, names)))
    },
    onSuccess: c => { toast.success("Claim opened"); refresh(); onDone(c.id) },
    onError: async e => setErr(await errorText(e, "The claim could not be saved")),
  })
  const problem = claimProblem(f)
  const go = (draft: boolean) => { if (problem) { setErr(problem); return } setErr(""); save.mutate(draft) }
  return (
    <Dialog title="Report a claim" onClose={onClose} width={620}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn disabled={save.isPending} onClick={() => go(true)}>Save as draft</Btn><Btn kind="primary" disabled={save.isPending} onClick={() => go(false)}>{save.isPending ? "Saving…" : "Report claim"}</Btn></>}>
      <Pick label="Policy" value={f.policyId} onChange={set("policyId")} options={options} blank="Choose the policy" />
      <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
        <Pick label="What happened" value={f.incidentType} onChange={set("incidentType")} options={CLAIM_TYPES} />
        <Input label="Date of incident" type="date" value={f.incidentDate} onChange={set("incidentDate")} />
        <Input label="Where" value={f.location} onChange={set("location")} />
        <Input label="Estimated loss (R)" type="number" min="0" value={f.estimatedLoss} onChange={set("estimatedLoss")} />
      </div>
      <label style={{ display: "block", fontSize: 12, fontWeight: 600, margin: "10px 0 4px" }}>Describe what happened</label>
      <textarea rows={4} maxLength={4000} value={f.description} onChange={e => setF(s => ({ ...s, description: e.target.value }))} style={{ ...inp, resize: "vertical" }} />
      <label style={{ display: "block", fontSize: 12, fontWeight: 600, margin: "10px 0 4px" }}>Items affected (one per line)</label>
      <textarea rows={3} value={assets} onChange={e => setAssets(e.target.value)} style={{ ...inp, resize: "vertical" }} />
      <Input label="Insurer must be told by" hint="Most policies set a deadline. Check your policy wording." type="date" value={f.notifyBy} onChange={set("notifyBy")} />
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function Stages({ status }: { status: string }) {
  const at = claimStage(status)
  if (status === "WITHDRAWN") return <div style={muted}>This claim was withdrawn.</div>
  return (
    <div style={{ display: "flex", gap: 4, flexWrap: "wrap", margin: "8px 0 12px" }} aria-label="Claim progress">
      {CLAIM_STAGES.map((s, i) => (
        <span key={s} style={{ fontSize: 11, padding: "3px 8px", borderRadius: 999, border: "1px solid var(--hf-border)", fontWeight: i === at ? 700 : 400,
          background: i === at ? "var(--hf-primary)" : i < at ? "var(--hf-surface-alt, var(--hf-surface))" : "transparent", color: i === at ? "var(--hf-text-on-solid)" : i < at ? "var(--hf-text)" : "var(--hf-text-muted)" }}>{s}</span>))}
    </div>
  )
}

function Fact({ label, children }: { label: string; children: React.ReactNode }) {
  return <div><div style={{ fontSize: 11, color: "var(--hf-text-muted)", textTransform: "uppercase", fontWeight: 700 }}>{label}</div><div style={{ fontSize: 13 }}>{children}</div></div>
}

function ClaimDialog({ id, canWrite, onClose }: { id: string; canWrite: boolean; onClose: () => void }) {
  const refresh = useRefreshClaims()
  const [moving, setMoving] = useState<string | null>(null)
  const [noting, setNoting] = useState(false)
  const { data: c, isLoading, isError } = useQuery<Claim>({ queryKey: ["ins-claim", id], queryFn: async () => unwrap<Claim>(await apiClient.get(`${BASE}/${id}`)) })
  const events = useQuery<Ev[]>({ queryKey: ["ins-claim-events", id], queryFn: async () => unwrap<Ev[]>(await apiClient.get(`${BASE}/${id}/events`)) ?? [] })
  const addAsset = useMutation({
    mutationFn: (assetName: string) => apiClient.post(`${BASE}/${id}/assets`, { assetSource: null, assetId: null, assetName }),
    onSuccess: refresh, onError: e => { void fail(e, "That did not work") },
  })
  const [newAsset, setNewAsset] = useState("")
  return (
    <Dialog title={c ? `Claim ${c.claimNumber}` : "Claim"} onClose={onClose} width={760}>
      {isLoading ? <Empty>Loading…</Empty> : isError || !c ? <Empty>Could not load this claim.</Empty> : (
        <div>
          <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            <Pill tone={claimTone(c.status)}>{CLAIM_STATUS_LABEL[c.status] ?? c.status}</Pill>
            {ATTENTION_TEXT[c.attention] && <Pill tone={ATTENTION_TEXT[c.attention].tone}>{ATTENTION_TEXT[c.attention].text}{c.notifyBy && c.attention !== "ACTION_DUE" ? ` (${day(c.notifyBy)})` : c.nextActionNote ? `: ${c.nextActionNote}` : ""}</Pill>}
            <span style={muted}>Policy {c.policyNumber} · {c.insurerName}</span>
          </div>
          <div style={{ margin: "6px 0" }}><Btn small onClick={() => void downloadPdf(`${BASE}/${c.id}/pdf`, "claim-pack.pdf")}>Claim pack PDF</Btn> <EmailPdfButton base={`${BASE}/${c.id}/pdf`} docs={[{ path: "/email", label: "Claim pack" }]} label="Email claim pack…" /></div>
          <Stages status={c.status} />
          {c.incidentOutsideTerm && <div role="alert" style={{ background: "var(--hf-warning-soft, #fef3c7)", padding: "8px 10px", borderRadius: 8, fontSize: 12, marginBottom: 10 }}>The incident date ({day(c.incidentDate)}) is outside this policy's dates ({day(c.policyStart)} to {day(c.policyExpiry)}). The insurer may decline it. Check you chose the right policy.</div>}
          {canWrite && isClaimOpen(c.status) && c.nextStatuses.length > 0 && (
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12 }}>
              {c.nextStatuses.map(s => <Btn key={s} small kind={s === "REJECTED" || s === "WITHDRAWN" ? "danger" : "secondary"} onClick={() => setMoving(s)}>{`→ ${CLAIM_STATUS_LABEL[s] ?? s}`}</Btn>)}
              <Btn small onClick={() => setNoting(true)}>Add a note</Btn>
            </div>)}
          {canWrite && !isClaimOpen(c.status) && c.nextStatuses.includes("REOPENED") && <div style={{ marginBottom: 12 }}><Btn small onClick={() => setMoving("REOPENED")}>Reopen claim</Btn></div>}
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(170px, 1fr))", gap: 12, marginBottom: 12 }}>
            <Fact label="Type">{labelOf(CLAIM_TYPES, c.incidentType)}</Fact>
            <Fact label="Incident">{day(c.incidentDate)}{c.location ? ` · ${c.location}` : ""}</Fact>
            <Fact label="Reported by">{c.reporterName ?? "—"}</Fact>
            <Fact label="Estimated loss">{money(c.estimatedLoss)}</Fact>
            <Fact label="Insurer ref">{c.insurerReference ?? "—"}</Fact>
            <Fact label="Claimed">{money(c.submittedAmount)}{c.submittedOn ? ` on ${day(c.submittedOn)}` : ""}</Fact>
            {c.assessorName && <Fact label="Assessor">{c.assessorName}{c.assessorContact ? ` · ${c.assessorContact}` : ""}</Fact>}
            {c.approvedAmount != null && <Fact label="Approved">{money(c.approvedAmount)}{c.decisionOn ? ` on ${day(c.decisionOn)}` : ""}</Fact>}
            {c.excessAmount != null && <Fact label="Excess">{money(c.excessAmount)}</Fact>}
            {c.settlementAmount != null && <Fact label="Paid by insurer">{money(c.settlementAmount)}{c.settledOn ? ` on ${day(c.settledOn)}` : ""}</Fact>}
            {c.repairCost != null && <Fact label="Repair cost">{money(c.repairCost)}</Fact>}
            {c.recoveryAmount != null && <Fact label="Recovered">{money(c.recoveryAmount)}</Fact>}
            {isClaimOpen(c.status) && <Fact label="Still expected">{money(c.reserve)}</Fact>}
          </div>
          <div style={{ marginBottom: 12, fontSize: 13, whiteSpace: "pre-wrap" }}>{c.description}</div>
          {c.decisionReason && <div style={{ ...muted, marginBottom: 12 }}>Insurer's reason: {c.decisionReason}</div>}
          {c.closureNotes && <div style={{ ...muted, marginBottom: 12 }}>Closing note: {c.closureNotes}</div>}

          <div style={{ fontSize: 13, fontWeight: 700, margin: "10px 0 4px" }}>Items affected</div>
          {c.assets.length === 0 ? <div style={muted}>None listed.</div> : <ul style={{ margin: 0, paddingLeft: 18, fontSize: 13 }}>{c.assets.map(a => <li key={a.id}>{a.assetName}{a.description ? ` — ${a.description}` : ""}</li>)}</ul>}
          {canWrite && isClaimOpen(c.status) && (
            <form style={{ display: "flex", gap: 8, marginTop: 6 }} onSubmit={e => { e.preventDefault(); if (newAsset.trim()) { addAsset.mutate(newAsset.trim()); setNewAsset("") } }}>
              <input aria-label="Add an affected item" placeholder="Add an item" value={newAsset} onChange={e => setNewAsset(e.target.value)} style={inp} />
              <Btn small type="submit" disabled={!newAsset.trim()}>Add</Btn>
            </form>)}

          <DocumentsPanel policyId={c.id} base={`${BASE}/${c.id}`} canWrite={canWrite && isClaimOpen(c.status)} types={CLAIM_DOC_TYPES} defaultType="PHOTO" />

          <div style={{ fontSize: 13, fontWeight: 700, margin: "14px 0 4px" }}>History</div>
          {(events.data ?? []).length === 0 ? <div style={muted}>Nothing yet.</div> : (
            <div style={{ display: "grid", gap: 6 }}>{(events.data ?? []).map(e => (
              <div key={e.id} style={{ fontSize: 12 }}><span style={muted}>{when(e.createdAt)}{e.actorName ? ` · ${e.actorName}` : ""}</span><div>{e.summary}</div></div>))}</div>)}
        </div>)}
      {moving && c && <StepDialog claim={c} to={moving} onClose={() => setMoving(null)} onDone={() => { setMoving(null); refresh() }} />}
      {noting && <ReasonDialog title="Add a note" label="Note" confirm="Save note" max={1000} onClose={() => setNoting(false)}
        onSubmit={async t => { await apiClient.post(`${BASE}/${id}/notes`, { text: t }); refresh() }} />}
    </Dialog>
  )
}

function StepDialog({ claim, to, onClose, onDone }: { claim: Claim; to: string; onClose: () => void; onDone: () => void }) {
  const [f, setF] = useState<StepForm>(() => {
    const s = emptyStep()
    if (to === "APPROVED" || to === "PARTIALLY_APPROVED") s.excessAmount = String(claim.excessAmount ?? claim.policyExcess ?? "")
    if (to === "APPROVED" && claim.submittedAmount != null) s.approvedAmount = String(claim.submittedAmount)
    if (to === "SETTLED") s.settlementAmount = String(netSettlement(claim.approvedAmount, claim.excessAmount))
    return s
  })
  const [err, setErr] = useState("")
  const fields = stepFields(to)
  const set = (k: keyof StepForm) => (v: string) => setF(s => ({ ...s, [k]: v }))
  const go = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/${claim.id}/transition`, stepRequest(to, f)),
    onSuccess: () => { toast.success(`Moved to ${CLAIM_STATUS_LABEL[to] ?? to}`); onDone() },
    onError: async e => setErr(await errorText(e, "That did not work")),
  })
  const submit = () => { const p = stepProblem(to, f, claim); if (p) { setErr(p); return } setErr(""); go.mutate() }
  const approvedNow = Number(f.approvedAmount), excessNow = Number(f.excessAmount || 0)
  return (
    <Dialog title={`Move to “${CLAIM_STATUS_LABEL[to] ?? to}”`} onClose={onClose} width={520}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind={to === "REJECTED" || to === "WITHDRAWN" ? "danger" : "primary"} disabled={go.isPending} onClick={submit}>{go.isPending ? "Saving…" : "Confirm"}</Btn></>}>
      {fields.map(k => k === "reason" || k === "note" ? (
        <div key={k}><label style={{ display: "block", fontSize: 12, fontWeight: 600, margin: "10px 0 4px" }}>{STEP_LABEL[k]}</label>
          <textarea rows={3} maxLength={1000} value={f[k]} onChange={e => set(k)(e.target.value)} style={{ ...inp, resize: "vertical" }} /></div>
      ) : <Input key={k} label={STEP_LABEL[k]} type={AMOUNT_FIELDS.includes(k) ? "number" : DATE_FIELDS.includes(k) ? "date" : "text"} min={AMOUNT_FIELDS.includes(k) ? "0" : undefined} value={f[k]} onChange={set(k)} />)}
      {(to === "APPROVED" || to === "PARTIALLY_APPROVED") && approvedNow > 0 && <div style={muted}>The insurer will pay {money(netSettlement(approvedNow, excessNow))} after the excess.</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
