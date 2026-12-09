// src/pages/debtcollection/FeeRulesTab.tsx
// Fee rules: versioned, with limits, and unusable until a second person approves them.
// Drafting, approving and retiring are supervisor actions (DEBTCOLLECTION_ADMIN); managers can see the rules.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { card, inp, lbl, primaryBtn, ghostBtn } from "./ui"
import { METHOD_LABEL, STATUS_LABEL, EMPTY_RULE, ruleProblem, canApprove, canRetire, reasonProblem, amountText } from "./feerules.logic"

const BASE = "/api/v1/debtcollection/fee-rules"
const fmtD = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"

export default function FeeRulesTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const [adding, setAdding] = useState(false)
  const [form, setForm] = useState({ ...EMPTY_RULE })
  const [retiring, setRetiring] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [error, setError] = useState<string | null>(null)

  const rules = useQuery<any[]>({ queryKey: ["dc-fee-rules"], queryFn: async () => { const r = await apiClient.get(BASE); return r.data?.data ?? r.data ?? [] } })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["dc-fee-rules"] }); qc.invalidateQueries({ queryKey: ["dc-fee-rules-approved"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const set = (k: keyof typeof form) => (e: any) => setForm(f => ({ ...f, [k]: e.target.value }))

  const draft = useMutation({
    mutationFn: () => apiClient.post(BASE, {
      code: form.code.trim().toUpperCase(), description: form.description.trim(), calcMethod: form.calcMethod,
      fixedAmount: form.calcMethod === "FIXED" ? Number(form.fixedAmount) : null,
      percentOfOutstanding: form.calcMethod === "PERCENT_OF_OUTSTANDING" ? Number(form.percentOfOutstanding) : null,
      maxPerCase: form.maxPerCase === "" ? null : Number(form.maxPerCase),
      maxChargesPerMonth: form.maxChargesPerMonth === "" ? null : Number(form.maxChargesPerMonth),
      effectiveFrom: form.effectiveFrom, effectiveTo: form.effectiveTo || null, legalBasisNote: form.legalBasisNote.trim(),
    }),
    onSuccess: () => { done(); setAdding(false); setForm({ ...EMPTY_RULE }) }, onError: fail,
  })
  const approve = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/${id}/approve`), onSuccess: done, onError: fail })
  const retire = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/${id}/retire`, { reason: reason.trim() }),
    onSuccess: () => { done(); setRetiring(null); setReason("") }, onError: fail,
  })

  const problem = ruleProblem(form)
  const list = rules.data ?? []

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12 }}>
        <div style={{ fontSize: 13, color: "var(--hf-text-muted)", maxWidth: 560 }}>
          A fee can only be charged to a case under an approved rule. A new rule stays a draft until a different supervisor approves it, and an approved version replaces the one before it.
        </div>
        {canAdmin && <button style={primaryBtn(false)} onClick={() => setAdding(a => !a)}>{adding ? "Cancel" : "New fee rule"}</button>}
      </div>

      {error && <div role="alert" style={{ padding: "8px 12px", marginBottom: 10, borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      {adding && (
        <div style={{ ...card, marginBottom: 14 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 2fr 1fr", gap: 10, marginBottom: 10 }}>
            <div><label style={lbl} htmlFor="fr-code">Code</label><input id="fr-code" style={inp} value={form.code} onChange={set("code")} /></div>
            <div><label style={lbl} htmlFor="fr-desc">Description</label><input id="fr-desc" style={inp} value={form.description} onChange={set("description")} /></div>
            <div><label style={lbl} htmlFor="fr-method">How it is worked out</label>
              <select id="fr-method" style={inp} value={form.calcMethod} onChange={set("calcMethod")}>
                {Object.entries(METHOD_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select></div>
          </div>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(4, 1fr)", gap: 10, marginBottom: 10 }}>
            {form.calcMethod === "FIXED"
              ? <div><label style={lbl} htmlFor="fr-fixed">Amount (R)</label><input id="fr-fixed" type="number" style={inp} value={form.fixedAmount} onChange={set("fixedAmount")} /></div>
              : <div><label style={lbl} htmlFor="fr-pct">Percentage</label><input id="fr-pct" type="number" style={inp} value={form.percentOfOutstanding} onChange={set("percentOfOutstanding")} /></div>}
            <div><label style={lbl} htmlFor="fr-max">Most per case (R, optional)</label><input id="fr-max" type="number" style={inp} value={form.maxPerCase} onChange={set("maxPerCase")} /></div>
            <div><label style={lbl} htmlFor="fr-month">Most charges per month (optional)</label><input id="fr-month" type="number" style={inp} value={form.maxChargesPerMonth} onChange={set("maxChargesPerMonth")} /></div>
            <div><label style={lbl} htmlFor="fr-from">Takes effect</label><input id="fr-from" type="date" style={inp} value={form.effectiveFrom} onChange={set("effectiveFrom")} /></div>
          </div>
          <div style={{ marginBottom: 10 }}><label style={lbl} htmlFor="fr-to">Ends (optional)</label><input id="fr-to" type="date" style={{ ...inp, maxWidth: 220 }} value={form.effectiveTo} onChange={set("effectiveTo")} /></div>
          <div style={{ marginBottom: 10 }}><label style={lbl} htmlFor="fr-basis">Why this fee is lawful</label>
            <textarea id="fr-basis" rows={2} style={{ ...inp, resize: "vertical" }} placeholder="Which agreement clause or regulation allows it, and under which rules" value={form.legalBasisNote} onChange={set("legalBasisNote")} /></div>
          {problem && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>{problem}</div>}
          <button style={primaryBtn(!!problem || draft.isPending)} disabled={!!problem || draft.isPending} onClick={() => draft.mutate()}>Save as draft</button>
        </div>
      )}

      {rules.isLoading && <div style={{ color: "var(--hf-text-muted)" }}>Loading…</div>}
      {!rules.isLoading && list.length === 0 && <div style={{ ...card, textAlign: "center", color: "var(--hf-text-muted)" }}>No fee rules yet. No fee can be charged until one is approved.</div>}

      <div style={{ display: "grid", gap: 8 }}>
        {list.map(r => (
          <div key={r.id} style={card}>
            <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
              <div>
                <div style={{ fontWeight: 700 }}>{r.code} <span style={{ fontWeight: 400, color: "var(--hf-text-muted)" }}>version {r.ruleVersion}</span></div>
                <div style={{ fontSize: 13 }}>{r.description}: {amountText(r)}</div>
                <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 2 }}>
                  From {fmtD(r.effectiveFrom)}{r.effectiveTo ? ` to ${fmtD(r.effectiveTo)}` : ""}
                  {r.maxPerCase != null ? ` · at most R ${Number(r.maxPerCase).toFixed(2)} per case` : ""}
                  {r.maxChargesPerMonth != null ? ` · at most ${r.maxChargesPerMonth} a month` : ""}
                </div>
                <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginTop: 2 }}>Basis: {r.legalBasisNote}</div>
                {r.approvedByName && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Approved by {r.approvedByName} on {fmtD(r.approvedAt)}</div>}
                {r.retiredReason && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Retired: {r.retiredReason}</div>}
              </div>
              <div style={{ fontWeight: 700, textAlign: "right" }}>{STATUS_LABEL[r.status] ?? r.status}</div>
            </div>
            {canAdmin && (canApprove(r.status) || canRetire(r.status)) && retiring !== r.id && (
              <div style={{ display: "flex", gap: 8, marginTop: 10 }}>
                {canApprove(r.status) && <button style={ghostBtn} disabled={approve.isPending} onClick={() => approve.mutate(r.id)}>Approve</button>}
                {canRetire(r.status) && <button style={ghostBtn} onClick={() => { setRetiring(r.id); setReason("") }}>Retire</button>}
              </div>
            )}
            {retiring === r.id && (
              <div style={{ marginTop: 10 }}>
                <label style={lbl} htmlFor={`ret-${r.id}`}>Reason for retiring</label>
                <input id={`ret-${r.id}`} style={inp} value={reason} onChange={e => setReason(e.target.value)} />
                {reasonProblem(reason) && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 4 }}>{reasonProblem(reason)}</div>}
                <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
                  <button style={primaryBtn(!!reasonProblem(reason))} disabled={!!reasonProblem(reason) || retire.isPending} onClick={() => retire.mutate(r.id)}>Confirm retire</button>
                  <button style={ghostBtn} onClick={() => setRetiring(null)}>Back</button>
                </div>
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  )
}
