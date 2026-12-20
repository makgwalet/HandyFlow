// Contractors on a maintenance request: appoint, record the quote, approve within the owner's limit, finish, and recharge (PR-25).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { jobsApi, JOB_STATE, type Job } from "../../api/propertyJobs.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Field, Pill, inp } from "./ui"
import { contractorPortalApi } from "../../api/propertyContractorPortal.api"
import { money } from "./format"

export default function MaintenanceJobsPanel({ requestId }: { requestId: string }) {
  const qc = useQueryClient()
  const canManage = usePermission("PROPERTY_MANAGE") || usePermission("PROPERTY_ADMIN")
  const canFinance = usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const jobs = useQuery({ queryKey: ["maint-jobs", requestId], queryFn: () => jobsApi.jobs(requestId) })
  const claims = useQuery({ queryKey: ["maint-claims", requestId], queryFn: () => contractorPortalApi.claims(requestId) })
  const contractors = useQuery({ queryKey: ["contractors"], queryFn: () => jobsApi.contractors(true) })
  const [pick, setPick] = useState(""), [form, setForm] = useState<{ id: string; kind: "quote" | "done" } | null>(null)
  const [amt, setAmt] = useState(""), [vat, setVat] = useState(""), [ref, setRef] = useState(""), [newName, setNewName] = useState("")
  const refresh = () => { qc.invalidateQueries({ queryKey: ["maint-jobs", requestId] }); qc.invalidateQueries({ queryKey: ["property-maintenance"] }); setForm(null); setAmt(""); setVat(""); setRef("") }
  const fail = (m: string) => (e: unknown) => toast.error(errorMessage(e, m))
  const appoint = useMutation({ mutationFn: () => jobsApi.appoint(requestId, pick, ""), onSuccess: () => { toast.success("Contractor added."); setPick(""); refresh() }, onError: fail("That did not work.") })
  const addC = useMutation({ mutationFn: () => jobsApi.addContractor({ name: newName, trade: "", email: "", phone: "", vatNumber: "" }), onSuccess: () => { toast.success("Contractor saved."); setNewName(""); qc.invalidateQueries({ queryKey: ["contractors"] }) }, onError: fail("That did not work.") })
  const quote = useMutation({ mutationFn: (id: string) => jobsApi.quote(requestId, id, { amountExcl: Number(amt), vat: Number(vat || 0), note: "" }), onSuccess: () => { toast.success("Quote saved."); refresh() }, onError: fail("That was not saved.") })
  const approve = useMutation({ mutationFn: (id: string) => jobsApi.approve(requestId, id), onSuccess: () => { toast.success("Approved."); refresh() }, onError: fail("That was not approved.") })
  const cancel = useMutation({ mutationFn: (id: string) => jobsApi.cancel(requestId, id), onSuccess: refresh, onError: fail("That did not work.") })
  const done = useMutation({ mutationFn: (id: string) => jobsApi.complete(requestId, id, { amountExcl: Number(amt), vat: Number(vat || 0), invoiceRef: ref }), onSuccess: () => { toast.success("Job finished."); refresh() }, onError: fail("That was not saved.") })
  const recharge = useMutation({ mutationFn: (v: { id: string; to: "OWNER" | "TENANT" }) => jobsApi.recharge(requestId, v.id, v.to), onSuccess: () => { toast.success("Recharged."); refresh() }, onError: fail("That did not work.") })
  const sendLink = useMutation({ mutationFn: (id: string) => contractorPortalApi.sendLink(requestId, id), onSuccess: () => toast.success("Link sent to the contractor."), onError: fail("The link was not sent.") })
  const claimOf = (id: string) => (Array.isArray(claims.data) ? claims.data : []).find(c => c.jobId === id)
  const list: Job[] = jobs.data ?? []
  const total = (a: number | null, v: number | null) => money((a ?? 0) + (v ?? 0))
  const amountOk = Number.isFinite(Number(amt)) && Number(amt) > 0 && (vat === "" || Number.isFinite(Number(vat)))
  return (
    <div style={{ marginTop: 16 }}>
      <h4 style={{ margin: "0 0 8px" }}>Contractors</h4>
      {list.map(j => (
        <div key={j.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, marginBottom: 8, fontSize: 13 }}>
          <strong>{j.contractor}</strong> <Pill tone={j.status === "COMPLETED" ? "ok" : j.status === "CANCELLED" ? undefined : j.status === "APPROVED" ? "info" : "warn"}>{JOB_STATE[j.status]}</Pill>
          {j.quoteExcl != null && <div>Quote {total(j.quoteExcl, j.quoteVat)} with VAT{j.status === "QUOTED" && j.needsHigherApproval && <> · <Pill tone="warn">{j.ownerLimit == null ? "No owner limit set: an approver must approve" : `Above the owner's limit of ${money(j.ownerLimit)}: an approver must approve`}</Pill></>}</div>}
          {j.finalExcl != null && <div>Final bill {total(j.finalExcl, j.finalVat)}{j.invoiceRef ? ` · invoice ${j.invoiceRef}` : ""}{j.rechargeTo ? ` · recharged to the ${j.rechargeTo === "OWNER" ? "owner" : "tenant"}` : ""}</div>}
          {canManage && (j.status === "QUOTING" || j.status === "QUOTED") && <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
            <Btn kind="ghost" onClick={() => setForm({ id: j.id, kind: "quote" })}>{j.status === "QUOTING" ? "Enter quote" : "Change quote"}</Btn>
            {j.status === "QUOTED" && <Btn onClick={() => approve.mutate(j.id)} disabled={approve.isPending}>Approve</Btn>}
            <Btn kind="ghost" onClick={() => sendLink.mutate(j.id)} disabled={sendLink.isPending}>Email job link</Btn>
            <Btn kind="ghost" onClick={() => cancel.mutate(j.id)}>Cancel</Btn></div>}
          {j.status === "APPROVED" && claimOf(j.id) && <div style={{ marginTop: 6 }}><Pill tone="info">Contractor claims done</Pill> {money(claimOf(j.id)!.amountExcl + claimOf(j.id)!.vat)} · invoice {claimOf(j.id)!.invoiceRef}</div>}
          {canManage && j.status === "APPROVED" && <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
            {claimOf(j.id) && <Btn kind="ghost" onClick={() => { const c = claimOf(j.id)!; setAmt(String(c.amountExcl)); setVat(String(c.vat)); setRef(c.invoiceRef); setForm({ id: j.id, kind: "done" }) }}>Use contractor's claim</Btn>}
            <Btn onClick={() => setForm({ id: j.id, kind: "done" })}>Finish job</Btn>
            <Btn kind="ghost" onClick={() => sendLink.mutate(j.id)} disabled={sendLink.isPending}>Email job link</Btn></div>}
          {canFinance && j.status === "COMPLETED" && !j.rechargedAt && <div style={{ marginTop: 6, display: "flex", gap: 6 }}>
            <Btn kind="ghost" onClick={() => recharge.mutate({ id: j.id, to: "OWNER" })}>Recharge to owner</Btn><Btn kind="ghost" onClick={() => recharge.mutate({ id: j.id, to: "TENANT" })}>Recharge to tenant</Btn></div>}
          {form?.id === j.id && (
            <div style={{ marginTop: 8 }}>
              <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(150px, 1fr))", gap: 8 }}>
                <Field label={form.kind === "quote" ? "Quote before VAT" : "Final bill before VAT"}><input aria-label="Amount before VAT" style={inp} value={amt} onChange={e => setAmt(e.target.value)} /></Field>
                <Field label="VAT"><input aria-label="VAT" style={inp} value={vat} onChange={e => setVat(e.target.value)} /></Field>
                {form.kind === "done" && <Field label="Their invoice number"><input aria-label="Invoice number" style={inp} value={ref} onChange={e => setRef(e.target.value)} /></Field>}
              </div>
              <Btn disabled={!amountOk || quote.isPending || done.isPending} onClick={() => form.kind === "quote" ? quote.mutate(j.id) : done.mutate(j.id)}>Save</Btn>{" "}
              <Btn kind="ghost" onClick={() => setForm(null)}>Cancel</Btn>
            </div>
          )}
        </div>
      ))}
      {list.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No contractor yet. Add two or three to compare quotes.</p>}
      {canManage && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap" }}>
        <Field label="Add a contractor to this request"><select aria-label="Contractor" style={{ ...inp, minWidth: 200 }} value={pick} onChange={e => setPick(e.target.value)}>
          <option value="">Choose…</option>{(contractors.data ?? []).map(c => <option key={c.id} value={c.id}>{c.name}{c.trade ? ` (${c.trade})` : ""}</option>)}</select></Field>
        <Btn disabled={!pick || appoint.isPending} onClick={() => appoint.mutate()}>Add</Btn>
      </div>}
      {canManage && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginTop: 8 }}>
        <Field label="New contractor"><input aria-label="New contractor name" style={inp} value={newName} onChange={e => setNewName(e.target.value)} /></Field>
        <Btn kind="ghost" disabled={newName.trim().length < 2 || addC.isPending} onClick={() => addC.mutate()}>Save contractor</Btn>
      </div>}
      {!canManage && list.length === 0 && <Banner tone="info">Contractors are added by someone who manages maintenance.</Banner>}
    </div>
  )
}
