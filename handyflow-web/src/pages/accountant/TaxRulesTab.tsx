// src/pages/accountant/TaxRulesTab.tsx
// Versions of the practice's tax rules and who approved them. A rule set is proposed, submitted, then approved by a
// different person who records the reviewing practitioner. Until one is approved the practice is "pending approval".
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { RULE_KEY_LABEL, ruleStateText } from "./taxRules.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", width: "100%", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "5px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12, marginRight: 6 }

function TaxInvoiceSwitch() {
  const qc = useQueryClient()
  const canConfig = usePermission("ACCOUNTANT_BILLING_CONFIG")
  const [registered, setRegistered] = useState<boolean | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState("")
  const { data: s } = useQuery<any>({ queryKey: ["acc-billing-settings"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/billing-settings")) })
  const save = useMutation({
    mutationFn: (enabled: boolean) => apiClient.put("/api/v1/accountant/billing-settings", { vatRegistered: registered ?? s.vatRegistered, enabled, confirmationNote: note || s.confirmationNote }),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: ["acc-billing-settings"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again."),
  })
  if (!s) return null
  const reg = registered ?? s.vatRegistered
  return (
    <div style={card}>
      <h3 style={{ marginTop: 0 }}>VAT tax invoices: {s.enabled && s.canIssue ? "on" : "off"}</h3>
      <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 6 }}>
        Fee notes keep working as they are. A tax invoice is a separate document, issued from a fee note, and only by a VAT-registered practice.
      </div>
      {s.problems.length > 0 && <ul style={{ fontSize: 12, margin: "0 0 8px 16px", padding: 0 }}>{s.problems.map((p: string) => <li key={p}>{p}</li>)}</ul>}
      {error && <div role="alert" style={{ color: "#b91c1c", fontSize: 12, marginBottom: 6 }}>{error}</div>}
      {canConfig && (
        <div style={{ display: "grid", gap: 6, maxWidth: 460 }}>
          <label style={{ fontSize: 13 }}><input type="checkbox" checked={reg} onChange={e => setRegistered(e.target.checked)} /> The practice is registered for VAT</label>
          <input style={inp} placeholder="Who confirmed this, and how (for example the VAT registration certificate)" defaultValue={s.confirmationNote ?? ""} onChange={e => setNote(e.target.value)} />
          <div>
            {!s.enabled && <button style={btn} disabled={save.isPending} onClick={() => save.mutate(true)}>Switch tax invoices on</button>}
            {s.enabled && <button style={btn} disabled={save.isPending} onClick={() => save.mutate(false)}>Switch tax invoices off</button>}
          </div>
        </div>
      )}
    </div>
  )
}

export default function TaxRulesTab() {
  const qc = useQueryClient()
  const canManage = usePermission("ACCOUNTANT_TAX_RULES_MANAGE")
  const canApprove = usePermission("ACCOUNTANT_TAX_RULES_APPROVE")
  const [error, setError] = useState("")
  const [form, setForm] = useState({ ruleKey: "DEADLINES", effectiveFrom: "", summary: "", content: "" })
  const [decide, setDecide] = useState<{ id: string; reviewerName: string; reviewerRegistration: string; approvedOn: string; legislativeReference: string; reason: string } | null>(null)

  const { data, isLoading, isError } = useQuery<any>({ queryKey: ["acc-tax-rules"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/tax-rules")) })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const done = () => { setError(""); setDecide(null); qc.invalidateQueries({ queryKey: ["acc-tax-rules"] }) }
  const propose = useMutation({ mutationFn: () => apiClient.post("/api/v1/accountant/tax-rules", form), onSuccess: () => { setForm({ ...form, summary: "", content: "" }); done() }, onError: fail })
  const submit = useMutation({ mutationFn: (id: string) => apiClient.post(`/api/v1/accountant/tax-rules/${id}/submit`), onSuccess: done, onError: fail })
  const approve = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accountant/tax-rules/${decide!.id}/approve`, { reviewerName: decide!.reviewerName, reviewerRegistration: decide!.reviewerRegistration, approvedOn: decide!.approvedOn, legislativeReference: decide!.legislativeReference }),
    onSuccess: done, onError: fail,
  })
  const reject = useMutation({ mutationFn: () => apiClient.post(`/api/v1/accountant/tax-rules/${decide!.id}/reject`, { reason: decide!.reason }), onSuccess: done, onError: fail })

  if (isLoading) return <div>Loading…</div>
  if (isError || !data) return <div role="alert">The tax rules could not be loaded. Try again in a moment.</div>

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Tax rules</h2>
      <div style={{ ...card, background: data.deadlinesState === "APPROVED" ? "var(--hf-surface)" : "#fffbeb" }}>
        <div style={{ fontSize: 13 }}><b>Deadline rules:</b> {ruleStateText(data.deadlinesState)}</div>
        <div style={{ fontSize: 13 }}><b>VAT invoice rules:</b> {ruleStateText(data.vatInvoiceState)}</div>
        <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginTop: 6 }}>
          Deadlines are still generated from the rules built into the system. Those have not been approved by a named tax practitioner. An approved set records who confirmed the rules and on what basis; it does not change how deadlines are worked out until the rules are loaded from it.
        </div>
      </div>
      <TaxInvoiceSwitch />
      {error && <div role="alert" style={{ color: "#b91c1c", fontSize: 13, marginBottom: 10 }}>{error}</div>}

      {canManage && (
        <div style={card}>
          <h3 style={{ marginTop: 0 }}>Propose a new version</h3>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 8, marginBottom: 8 }}>
            <select style={inp} value={form.ruleKey} onChange={e => setForm({ ...form, ruleKey: e.target.value })} aria-label="Which rules">
              {Object.entries(RULE_KEY_LABEL).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
            </select>
            <input style={inp} type="date" value={form.effectiveFrom} onChange={e => setForm({ ...form, effectiveFrom: e.target.value })} aria-label="Takes effect from" />
          </div>
          <input style={{ ...inp, marginBottom: 8 }} placeholder="What changed (short summary)" value={form.summary} onChange={e => setForm({ ...form, summary: e.target.value })} />
          <textarea style={{ ...inp, minHeight: 90, marginBottom: 8 }} placeholder="The rules (dates, periods, thresholds, wording)" value={form.content} onChange={e => setForm({ ...form, content: e.target.value })} />
          <button style={btn} disabled={propose.isPending} onClick={() => propose.mutate()}>Save draft</button>
        </div>
      )}

      {data.sets.length === 0 ? <div style={{ ...card, fontSize: 13, color: "var(--hf-text-secondary)" }}>No rule versions have been proposed yet.</div> : data.sets.map((s: any) => (
        <div key={s.id} style={card}>
          <div style={{ fontWeight: 600 }}>
            {RULE_KEY_LABEL[s.ruleKey] ?? s.ruleKey} · version {s.version} · {s.status}{s.inForce ? " · in force" : ""}
          </div>
          <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Takes effect {s.effectiveFrom}. {s.summary}</div>
          <pre style={{ fontSize: 12, whiteSpace: "pre-wrap", margin: "8px 0" }}>{s.content}</pre>
          {s.status === "APPROVED" && <div style={{ fontSize: 12 }}>Approved {s.approvedOn} on the advice of {s.reviewerName} ({s.reviewerRegistration}). Reference: {s.legislativeReference}</div>}
          {s.status === "REJECTED" && <div style={{ fontSize: 12 }}>Rejected: {s.rejectReason}</div>}
          {s.history?.length > 0 && <div style={{ fontSize: 11, color: "var(--hf-text-secondary)", marginTop: 4 }}>{s.history.map((h: any) => `${h.action} ${String(h.actedAt).slice(0, 10)}`).join(" → ")}</div>}
          <div style={{ marginTop: 8 }}>
            {s.status === "DRAFT" && canManage && <button style={btn} onClick={() => submit.mutate(s.id)}>Submit for approval</button>}
            {s.status === "SUBMITTED" && canApprove && !decide && <button style={btn} onClick={() => setDecide({ id: s.id, reviewerName: "", reviewerRegistration: "", approvedOn: "", legislativeReference: "", reason: "" })}>Approve or reject…</button>}
          </div>
          {decide?.id === s.id && (
            <div style={{ marginTop: 8, display: "grid", gap: 6 }}>
              <input style={inp} placeholder="Reviewing tax practitioner's name" value={decide.reviewerName} onChange={e => setDecide({ ...decide, reviewerName: e.target.value })} />
              <input style={inp} placeholder="Practitioner's professional body registration number" value={decide.reviewerRegistration} onChange={e => setDecide({ ...decide, reviewerRegistration: e.target.value })} />
              <input style={inp} type="date" aria-label="Date the practitioner approved" value={decide.approvedOn} onChange={e => setDecide({ ...decide, approvedOn: e.target.value })} />
              <input style={inp} placeholder="SARS or legislative reference" value={decide.legislativeReference} onChange={e => setDecide({ ...decide, legislativeReference: e.target.value })} />
              <input style={inp} placeholder="Reason, if rejecting" value={decide.reason} onChange={e => setDecide({ ...decide, reason: e.target.value })} />
              <div>
                <button style={btn} disabled={approve.isPending} onClick={() => approve.mutate()}>Approve</button>
                <button style={btn} disabled={reject.isPending} onClick={() => reject.mutate()}>Reject</button>
                <button style={btn} onClick={() => setDecide(null)}>Cancel</button>
              </div>
            </div>
          )}
        </div>
      ))}
    </div>
  )
}
